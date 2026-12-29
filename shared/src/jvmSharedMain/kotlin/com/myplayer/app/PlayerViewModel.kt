package com.myplayer.app
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

enum class TrackSortOption(val title: String) {
    RECENT("По недавним"),
    NAME("По имени"),
    ARTIST("По авторам"),
    ALBUM("По альбомам"),
    DURATION("По длительности")
}

enum class AlbumSortOption(val title: String) {
    NAME("По названию"),
    ARTIST("По исполнителю"),
    RECENT("По недавним"),
    TRACK_COUNT("По кол-ву треков"),
    DURATION("По длительности")
}

enum class RepeatMode { OFF, ALL, ONE }

enum class TrackSource { LOCAL, YANDEX_MUSIC, SOUNDCLOUD, YOUTUBE_MUSIC, SERVER }

@Immutable
data class AudioTrack(
    val id: Long, val title: String, val artist: String, val album: String,
    val durationMs: Long, val dateAdded: Long, val uri: Uri, val albumArtUri: Uri,
    val fileName: String, val filePath: String?, val folderName: String, val folderPath: String,
    val source: TrackSource = TrackSource.LOCAL,
    val remoteTrackId: String? = null
)

@Immutable
data class MusicFolder(val path: String, val name: String, val displayPath: String, val tracks: List<AudioTrack>)

@Immutable
data class MusicAlbum(
    val key: String,
    val name: String,
    val artistSummary: String,
    val coverUri: Uri,
    val tracks: List<AudioTrack>
)

@Immutable
data class UserPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<Long>,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val cloudTracks: List<CloudTrackSignature> = emptyList()
)

@Immutable
data class QueueEntry(val mediaItemIndex: Int, val track: AudioTrack)

@Immutable
data class ImmutableQueue(val items: List<QueueEntry> = emptyList())

@Immutable
data class PlaybackSyncState(
    val trackId: Long? = null,
    val anchorPositionMs: Long = 0L,
    val anchorRealtimeMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val seekNonce: Int = 0
)

object PlaylistStorage {
    private const val FILE_NAME = "user_playlists.json"
    private const val DELETED_FILE_NAME = "user_playlists_deleted.json"

    fun loadPlaylists(context: Context): List<UserPlaylist> {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val name = obj.optString("name").takeIf { it.isNotBlank() } ?: continue
                    val idsArr = obj.optJSONArray("trackIds")
                    val ids = buildList { if (idsArr != null) for (j in 0 until idsArr.length()) add(idsArr.optLong(j)) }
                    val createdAt = obj.optLong("createdAt", 0L)
                    val updatedAt = obj.optLong("updatedAt", createdAt).coerceAtLeast(createdAt)
                    val sigsArr = obj.optJSONArray("cloudTracks")
                    val sigs = buildList {
                        if (sigsArr != null) {
                            for (j in 0 until sigsArr.length()) {
                                CloudTrackSignature.fromJson(sigsArr.optJSONObject(j))?.let { add(it) }
                            }
                        }
                    }
                    add(UserPlaylist(id, name, ids, createdAt, updatedAt, sigs))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun savePlaylists(context: Context, playlists: List<UserPlaylist>) {
        runCatching {
            val arr = JSONArray()
            for (pl in playlists) {
                val ids = JSONArray().apply { pl.trackIds.forEach { put(it) } }
                val sigs = JSONArray().apply { pl.cloudTracks.forEach { put(it.toJson()) } }
                arr.put(JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    put("createdAt", pl.createdAt)
                    put("updatedAt", maxOf(pl.createdAt, pl.updatedAt))
                    put("trackIds", ids)
                    if (sigs.length() > 0) put("cloudTracks", sigs)
                })
            }
            File(context.filesDir, FILE_NAME).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    fun loadDeletedPlaylistTombstones(context: Context): Map<String, Long> {
        val file = File(context.filesDir, DELETED_FILE_NAME)
        if (!file.exists()) return emptyMap()
        return runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            val out = LinkedHashMap<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (k.isNotBlank() && v > 0L) out[k] = v
            }
            out
        }.getOrDefault(emptyMap())
    }

    fun saveDeletedPlaylistTombstones(context: Context, tombstones: Map<String, Long>) {
        runCatching {
            val obj = JSONObject()
            tombstones.entries
                .sortedByDescending { it.value }
                .take(200)
                .forEach { (k, v) -> if (k.isNotBlank() && v > 0L) obj.put(k, v) }
            File(context.filesDir, DELETED_FILE_NAME).writeText(obj.toString(), Charsets.UTF_8)
        }
    }

    fun recordPlaylistDeleted(context: Context, playlistId: String, deletedAtMs: Long = System.currentTimeMillis()) {
        if (playlistId.isBlank()) return
        val cur = loadDeletedPlaylistTombstones(context).toMutableMap()
        cur[playlistId] = deletedAtMs
        saveDeletedPlaylistTombstones(context, cur)
    }
}

data class PlayerUiState(
    val tracks: List<AudioTrack> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val searchQuery: String = "",
    val sortOption: TrackSortOption = TrackSortOption.RECENT,
    val sortAscending: Boolean = false,
    val albumSortOption: AlbumSortOption = AlbumSortOption.NAME,
    val albumSortAscending: Boolean = true,
    val hideAlbumSingles: Boolean = false,
    val currentTrack: AudioTrack? = null,
    val isPlaying: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isShuffleEnabled: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val appTheme: AppTheme = AppTheme.DARK,
    val amoledBlack: Boolean = false,
    val backgroundCoverEnabled: Boolean = false,
    val vividTheme: Boolean = false,
    val coverStyle: CoverStyle = CoverStyle.FULL_SQUARE,
    val controlsLayout: ControlsLayout = ControlsLayout.EXPRESSIVE,
    val coverSwipeDirection: CoverSwipeDirection = CoverSwipeDirection.HORIZONTAL,
    val albumViewStyle: AlbumViewStyle = AlbumViewStyle.GRID_2,
    val trackViewStyle: TrackViewStyle = TrackViewStyle.LIST,
    val gameTheme: GameTheme = GameTheme.NEON,
    val gameSecondaryTheme: AppTheme = AppTheme.TETO,
    val equalizerState: EqualizerState = EqualizerState(),
    val alarmConfig: AlarmConfig = AlarmConfig(),
    val audioQualityLabel: String? = null,
    val lyrics: LyricsData? = null,
    val isLyricsLoading: Boolean = false,
    val hasLyricsFolder: Boolean = false,
    val waveMode: WaveMode = WaveMode.MIX,
    val waveSettings: WaveSettings = WaveSettings(),
    val isWaveActive: Boolean = false,
    val isYandexWaveActive: Boolean = false,
    val waveListenedTracksCount: Int = 0,
    val waveTopArtist: String? = null,
    val statsPeriod: StatsPeriod = StatsPeriod.MONTH,
    val listeningStats: ListeningStatsSnapshot = ListeningStatsSnapshot.EMPTY,
    val tasteProfile: TasteProfileSnapshot = TasteProfileSnapshot.EMPTY,
    val currentTrackWaveLiked: Boolean = false,
    val currentTrackWaveDownvoted: Boolean = false,
    val likedLocalTrackIds: Set<Long> = emptySet(),
    val audioAnalyzedCount: Int = 0,
    val isAnalyzingAudio: Boolean = false,
    val playbackQueue: List<QueueEntry> = emptyList(),
    val currentQueuePosition: Int = -1,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerEndOfTrack: Boolean = false
) {
    private val tracksById: Map<Long, AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        tracks.associateBy { it.id }
    }

    val filteredTracks: List<AudioTrack> get() = applySearchAndSort(tracks)

    val folders: List<MusicFolder>
        get() = tracks.groupBy { it.folderPath }.map { (path, list) ->
            MusicFolder(
                path = path, name = list.first().folderName,
                displayPath = path.removePrefix("/storage/emulated/0/").removePrefix("/storage/emulated/0").trim('/').ifEmpty { "Внутренняя память" },
                tracks = sortTracks(list)
            )
        }.sortedBy { it.name.lowercase() }

    val albums: List<MusicAlbum>
        get() {
            val grouped = tracks.groupBy { normalizeAlbumName(it.album).lowercase(Locale.getDefault()) }.map { (key, list) ->
                val albumName = normalizeAlbumName(list.first().album)
                val distinctArtists = list.map { it.artist.trim() }.filter { it.isNotBlank() }.distinct()
                val artistSummary = when {
                    distinctArtists.isEmpty() -> "Неизвестный исполнитель"
                    distinctArtists.size == 1 -> distinctArtists[0]
                    distinctArtists.size == 2 -> "${distinctArtists[0]}, ${distinctArtists[1]}"
                    else -> "Разные исполнители"
                }
                val sorted = sortTracks(list)
                MusicAlbum(
                    key = key,
                    name = albumName,
                    artistSummary = artistSummary,
                    coverUri = sorted.first().albumArtUri,
                    tracks = sorted
                )
            }
            val filtered = if (hideAlbumSingles) grouped.filter { it.tracks.size > 1 } else grouped
            val locale = Locale.getDefault()
            return when (albumSortOption) {
                AlbumSortOption.NAME -> if (albumSortAscending) {
                    filtered.sortedWith(compareBy<MusicAlbum> { it.name == "Без альбома" }.thenBy { it.name.lowercase(locale) })
                } else {
                    filtered.sortedWith(compareBy<MusicAlbum> { it.name == "Без альбома" }.thenByDescending { it.name.lowercase(locale) })
                }
                AlbumSortOption.ARTIST -> if (albumSortAscending) {
                    filtered.sortedWith(compareBy<MusicAlbum> { it.name == "Без альбома" }.thenBy { it.artistSummary.lowercase(locale) }.thenBy { it.name.lowercase(locale) })
                } else {
                    filtered.sortedWith(compareBy<MusicAlbum> { it.name == "Без альбома" }.thenByDescending { it.artistSummary.lowercase(locale) }.thenBy { it.name.lowercase(locale) })
                }
                AlbumSortOption.RECENT -> if (albumSortAscending) {
                    filtered.sortedWith(compareBy<MusicAlbum> { album -> album.tracks.maxOfOrNull { it.dateAdded } ?: 0L }.thenBy { it.name.lowercase(locale) })
                } else {
                    filtered.sortedWith(compareByDescending<MusicAlbum> { album -> album.tracks.maxOfOrNull { it.dateAdded } ?: 0L }.thenBy { it.name.lowercase(locale) })
                }
                AlbumSortOption.TRACK_COUNT -> if (albumSortAscending) {
                    filtered.sortedWith(compareBy<MusicAlbum> { it.tracks.size }.thenBy { it.name.lowercase(locale) })
                } else {
                    filtered.sortedWith(compareByDescending<MusicAlbum> { it.tracks.size }.thenBy { it.name.lowercase(locale) })
                }
                AlbumSortOption.DURATION -> if (albumSortAscending) {
                    filtered.sortedWith(compareBy<MusicAlbum> { album -> album.tracks.sumOf { it.durationMs } }.thenBy { it.name.lowercase(locale) })
                } else {
                    filtered.sortedWith(compareByDescending<MusicAlbum> { album -> album.tracks.sumOf { it.durationMs } }.thenBy { it.name.lowercase(locale) })
                }
            }
        }

    val filteredPlaylists: List<UserPlaylist>
        get() {
            val q = searchQuery.trim()
            return if (q.isBlank()) playlists else playlists.filter { it.name.contains(q, true) }
        }

    fun tracksForFolder(folderPath: String): List<AudioTrack> = applySearchAndSort(tracks.filter { it.folderPath == folderPath })

    fun tracksForAlbum(albumKey: String): List<AudioTrack> = applySearchAndSort(
        tracks.filter { normalizeAlbumName(it.album).lowercase(Locale.getDefault()) == albumKey }
    )

    private fun normalizeAlbumName(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isBlank() || trimmed == "<unknown>") "Без альбома" else trimmed
    }

    fun tracksForPlaylist(playlist: UserPlaylist, applySearch: Boolean = true): List<AudioTrack> {
        val map = tracksById
        val resolved = playlist.trackIds.mapNotNull { map[it] }
        if (!applySearch || searchQuery.isBlank()) return resolved
        val q = searchQuery.trim()
        return resolved.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) }
    }

    fun previewCover(playlist: UserPlaylist): Uri? =
        playlist.trackIds.firstNotNullOfOrNull { tracksById[it]?.albumArtUri }

    fun trackCountForPlaylist(playlist: UserPlaylist): Int {
        val map = tracksById
        return playlist.trackIds.count { it in map }
    }

    private fun applySearchAndSort(source: List<AudioTrack>): List<AudioTrack> {
        val q = searchQuery.trim()
        val searched = if (q.isBlank()) source else source.filter {
            it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true)
        }
        return sortTracks(searched)
    }

    private fun sortTracks(source: List<AudioTrack>): List<AudioTrack> {
        if (source.size < 2) return source
        // Нормализуем каждое поле один раз. Направление меняется только у первого ключа.
        val keys = source.mapTo(ArrayList(source.size)) { track ->
            val primary = when (sortOption) {
                TrackSortOption.ARTIST -> track.artist.lowercase()
                TrackSortOption.ALBUM -> track.album.lowercase()
                TrackSortOption.NAME -> track.title.lowercase()
                else -> ""
            }
            TrackKey(
                track, primary,
                if (sortOption == TrackSortOption.ARTIST) track.album.lowercase() else "",
                if (sortOption == TrackSortOption.NAME) "" else track.title.lowercase()
            )
        }
        keys.sortWith { a, b ->
            val first = when (sortOption) {
                TrackSortOption.RECENT -> a.track.dateAdded.compareTo(b.track.dateAdded)
                TrackSortOption.DURATION -> a.track.durationMs.compareTo(b.track.durationMs)
                else -> a.primary.compareTo(b.primary)
            }
            if (first != 0) {
                if (sortAscending) first else -first
            } else {
                val album = a.album.compareTo(b.album)
                if (album != 0) album else a.title.compareTo(b.title)
            }
        }
        return keys.map { it.track }
    }

    private class TrackKey(val track: AudioTrack, val primary: String, val album: String, val title: String)
}

class PlayerViewModel : ViewModel() {
    // Контекст приложения: на Android это Application, на Desktop — глобальный контекст моста.
    // Объявлен первым: следующие поля читают его при инициализации.
    private val appContext: Context = AppPlatform.current.appContext()

    private val sortPrefs = appContext.getSharedPreferences("baka_backer_sort_prefs", Context.MODE_PRIVATE)
    private val playbackPrefs = appContext.getSharedPreferences("baka_backer_playback_prefs", Context.MODE_PRIVATE)

    private val initialSortOption = TrackSortOption.entries.firstOrNull {
        it.name == sortPrefs.getString("sort_option", TrackSortOption.RECENT.name)
    } ?: TrackSortOption.RECENT

    private val defaultAscForInitial = initialSortOption == TrackSortOption.NAME ||
            initialSortOption == TrackSortOption.ARTIST ||
            initialSortOption == TrackSortOption.ALBUM

    private val initialAlbumSortOption = AlbumSortOption.entries.firstOrNull {
        it.name == sortPrefs.getString("album_sort_option", AlbumSortOption.NAME.name)
    } ?: AlbumSortOption.NAME

    private val defaultAlbumAscForInitial = initialAlbumSortOption == AlbumSortOption.NAME ||
            initialAlbumSortOption == AlbumSortOption.ARTIST

    private val initialWaveSettings = WaveStatsStorage.loadSettings(appContext)

    private val _uiState = MutableStateFlow(
        PlayerUiState(
            sortOption = initialSortOption,
            sortAscending = sortPrefs.getBoolean("sort_asc", defaultAscForInitial),
            albumSortOption = initialAlbumSortOption,
            albumSortAscending = sortPrefs.getBoolean("album_sort_asc", defaultAlbumAscForInitial),
            hideAlbumSingles = sortPrefs.getBoolean("hide_album_singles", false),
            repeatMode = RepeatMode.entries.firstOrNull { it.name == playbackPrefs.getString("repeat_mode", RepeatMode.OFF.name) } ?: RepeatMode.OFF,
            isShuffleEnabled = playbackPrefs.getBoolean("shuffle_enabled", false),
            hasLyricsFolder = LyricsStorage.getLyricsFolderUri(appContext) != null,
            waveMode = initialWaveSettings.mode,
            waveSettings = initialWaveSettings
        )
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _playbackSync = MutableStateFlow(PlaybackSyncState(anchorRealtimeMs = SystemClock.elapsedRealtime()))
    val playbackSync: StateFlow<PlaybackSyncState> = _playbackSync.asStateFlow()

    private var transportConnection: PlaybackConnection? = null
    private var transport: PlayerTransport? = null
    private var pendingPlayback: Triple<List<AudioTrack>, Int, Boolean?>? = null
    private var currentPlaylist = ArrayList<AudioTrack>()
    private var lyricsJob: Job? = null
    private var audioInfoJob: Job? = null
    private var audioAnalysisJob: Job? = null
    private val profileStore = AudioProfileStore(appContext.filesDir)
    private val analysisLock = Mutex()
    private val profilesLoaded = kotlinx.coroutines.CompletableDeferred<Unit>()
    private var rescanRequested = false
    private var statsRefreshJob: Job? = null
    private var statsPersistJob: Job? = null
    private var pendingTrackCommitJob: Job? = null
    private var pendingCommitMediaIndex: Int? = null
    private var pendingCommitExpiresAtMs: Long = 0L
    private var lastOptimisticCommittedTrackId: Long? = null
    private var yandexWaveRefillJob: Job? = null
    private var localWaveRefillJob: Job? = null
    private var waveStartJob: Job? = null
    private var ignorePollUntilRealtimeMs: Long = 0L
    private var isDispatchingLocalSeek: Boolean = false
    private var pendingSeekTrackId: Long? = null
    private var pendingSeekOldPosMs: Long = 0L
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekStartedAtMs: Long = 0L
    private var pendingSeekUntilRealtimeMs: Long = 0L

    private val audioQualityCache = boundedPlayerCache<Long, String?>(512)
    private val queuePosByMediaIndex = HashMap<Int, Int>(256)
    private var playlistLookupById = HashMap<Long, AudioTrack>()
    private var libraryLookupById: Map<Long, AudioTrack> = emptyMap()

    // Трекинг вкусов, точной статистики и DSP-анализа для «Моей волны»
    private val waveStats = HashMap<Long, TrackTasteStats>()
    private val listeningEvents = ArrayList<ListeningEvent>(512)
    private val waveTransitions = HashMap<String, Int>(256)
    private val audioProfiles = HashMap<Long, TrackAudioProfile>(256)

    private var trackedTrack: AudioTrack? = null
    private var trackedDurationMs: Long = 0L
    private var trackedAccumulatedPlayMs: Long = 0L
    private var trackedPlaySegmentStartMs: Long = 0L
    private var trackedPlayCounted: Boolean = false
    private var trackedSkipCounted: Boolean = false
    private var trackedEventFlushed: Boolean = false
    private var lastCompletedTrack: AudioTrack? = null

    private fun clearPendingSeek() {
        pendingSeekTargetMs = null
        pendingSeekTrackId = null
        pendingSeekUntilRealtimeMs = 0L
    }

    private fun clearPendingTrackCommit() {
        pendingTrackCommitJob?.cancel()
        pendingTrackCommitJob = null
        pendingCommitMediaIndex = null
        pendingCommitExpiresAtMs = 0L
        lastOptimisticCommittedTrackId = null
    }

    private fun isAwaitingTrackCommit(c: PlayerTransport): Boolean {
        val targetIdx = pendingCommitMediaIndex ?: return false
        val now = SystemClock.elapsedRealtime()
        if (now >= pendingCommitExpiresAtMs) {
            pendingCommitMediaIndex = null
            pendingCommitExpiresAtMs = 0L
            return false
        }
        return pendingTrackCommitJob?.isActive == true || c.currentMediaItemIndex != targetIdx
    }

    private fun projectedPendingSeekPos(now: Long, isPlayingNow: Boolean): Long? {
        val target = pendingSeekTargetMs ?: return null
        val elapsed = if (isPlayingNow) (now - pendingSeekStartedAtMs).coerceAtLeast(0L) else 0L
        return (target + elapsed).coerceAtLeast(0L)
    }

    private fun isStaleDuringPendingSeek(trackId: Long?, reportedPosMs: Long, isPlayingNow: Boolean): Boolean {
        val target = pendingSeekTargetMs ?: return false
        val now = SystemClock.elapsedRealtime()
        if (now >= pendingSeekUntilRealtimeMs || trackId != pendingSeekTrackId) {
            clearPendingSeek()
            return false
        }
        val expected = projectedPendingSeekPos(now, isPlayingNow) ?: target
        val distToExpected = abs(reportedPosMs - expected)
        val distToOld = abs(reportedPosMs - pendingSeekOldPosMs)
        return distToExpected > 1_200L || (abs(target - pendingSeekOldPosMs) > 200L && distToOld + 150L < distToExpected)
    }

    private fun resolvePositionDuringPendingSeek(trackId: Long?, reportedPosMs: Long, isPlayingNow: Boolean): Long {
        if (!isStaleDuringPendingSeek(trackId, reportedPosMs, isPlayingNow)) return reportedPosMs
        return projectedPendingSeekPos(SystemClock.elapsedRealtime(), isPlayingNow) ?: reportedPosMs
    }

    /**
     * Во время перемотки или быстрого переключения трека ExoPlayer на долю секунды уходит в STATE_BUFFERING,
     * сбрасывая isPlaying в false при playWhenReady == true. Не отдаём этот микро-провал в UI,
     * чтобы не было «ложной паузы» кнопки и остановки часов прогресса.
     */
    private fun computeEffectiveIsPlaying(c: PlayerTransport): Boolean {
        if (c.isPlaying) return true
        return c.playWhenReady && c.playbackState == PlayerTransport.STATE_BUFFERING
    }

    private fun syncEffectivePlayingState(c: PlayerTransport) {
        val effectivePlaying = computeEffectiveIsPlaying(c)
        updatePlayTrackingState(c.isPlaying)
        if (_uiState.value.isPlaying != effectivePlaying) {
            _uiState.update { it.copy(isPlaying = effectivePlaying) }
        }
        if (isAwaitingTrackCommit(c)) return
        val track = _uiState.value.currentTrack
        val dur = c.duration.takeIf { it > 0 } ?: track?.durationMs ?: _playbackSync.value.durationMs
        val safePos = resolvePositionDuringPendingSeek(track?.id, c.currentPosition.coerceAtLeast(0L), effectivePlaying)
        emitPlaybackSync(track?.id, safePos, dur, effectivePlaying, force = true, isHardJump = false)
    }

    private val playerListener = object : PlayerTransport.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val c = transport ?: return
            syncEffectivePlayingState(c)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val c = transport ?: return
            syncEffectivePlayingState(c)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = fromPlayerRepeatMode(repeatMode)
            if (_uiState.value.repeatMode != mapped) {
                playbackPrefs.edit().putString("repeat_mode", mapped.name).apply()
                _uiState.update { it.copy(repeatMode = mapped) }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            if (_uiState.value.isShuffleEnabled != shuffleModeEnabled) {
                playbackPrefs.edit().putBoolean("shuffle_enabled", shuffleModeEnabled).apply()
                _uiState.update { it.copy(isShuffleEnabled = shuffleModeEnabled) }
            }
            transport?.let { rebuildPlaybackQueue(it) }
        }

        override fun onTimelineChanged(reason: Int) {
            val c = transport ?: return
            // При обновлении длительности источника (SOURCE_UPDATE) очередь не меняется — не пересобираем весь список
            if (reason == PlayerTransport.TIMELINE_CHANGE_REASON_SOURCE_UPDATE &&
                _uiState.value.playbackQueue.size == c.mediaItemCount &&
                c.mediaItemCount > 0
            ) {
                syncCurrentQueuePositionFast(c)
            } else {
                rebuildPlaybackQueue(c)
            }
        }

        override fun onMediaItemTransition(mediaItem: TransportItem?, reason: Int) {
            clearPendingSeek()
            val c = transport ?: return
            if (reason == PlayerTransport.MEDIA_ITEM_TRANSITION_REASON_AUTO && _uiState.value.sleepTimerEndOfTrack) {
                cancelSleepTimer()
                c.pause()
            }
            val targetIdx = pendingCommitMediaIndex
            if (targetIdx != null) {
                val now = SystemClock.elapsedRealtime()
                if (now < pendingCommitExpiresAtMs && (pendingTrackCommitJob?.isActive == true || c.currentMediaItemIndex != targetIdx)) {
                    // Игнорируем запоздалый переход от промежуточного трека во время быстрой серии свайпов
                    return
                }
                if (c.currentMediaItemIndex == targetIdx || now >= pendingCommitExpiresAtMs) {
                    pendingCommitMediaIndex = null
                    pendingCommitExpiresAtMs = 0L
                }
            }
            val track = resolveTrack(mediaItem, c.currentMediaItemIndex)
            val realDur = c.duration.takeIf { it > 0 } ?: track?.durationMs ?: 0L
            val effectivePlaying = computeEffectiveIsPlaying(c)
            val isRepeatSame = track != null && track.id == trackedTrack?.id
            if (isRepeatSame) {
                finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = true)
            } else {
                finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = false)
            }
            startTrackingNewTrack(track, realDur, c.isPlaying, forceReset = isRepeatSame)

            val prevTrackId = _uiState.value.currentTrack?.id
            val isSameTrack = track?.id == prevTrackId
            val wasOptimisticallyPreloaded = track != null && track.id == lastOptimisticCommittedTrackId
            if (wasOptimisticallyPreloaded) lastOptimisticCommittedTrackId = null
            val fastQueuePos = resolveQueuePositionFast(c)
            val cachedQuality = track?.let { if (audioQualityCache.containsKey(it.id)) audioQualityCache[it.id] else null }
            val trackSt = track?.let { waveStats[it.id] }
            val nowMs = System.currentTimeMillis()

            // Объединяем обновление трека, позиции в очереди, качества и сброс текста в 1 проход uiState
            _uiState.update { st ->
                st.copy(
                    currentTrack = track,
                    isPlaying = effectivePlaying,
                    currentQueuePosition = if (fastQueuePos >= 0) fastQueuePos else st.currentQueuePosition,
                    lyrics = if (isSameTrack) st.lyrics else null,
                    isLyricsLoading = if (isSameTrack) st.isLyricsLoading else false,
                    audioQualityLabel = if (isSameTrack) st.audioQualityLabel else cachedQuality,
                    currentTrackWaveLiked = trackSt?.liked == true,
                    currentTrackWaveDownvoted = trackSt?.isCurrentlyDownvoted(nowMs) == true
                )
            }

            emitPlaybackSync(track?.id, c.currentPosition.coerceAtLeast(0L), realDur, effectivePlaying, force = true, isHardJump = true)

            if (track != null && (!isSameTrack || !wasOptimisticallyPreloaded)) {
                loadLyricsForTrack(track, debounceMs = 240L)
                loadAudioQualityInfo(track, debounceMs = 240L)
            }
            if (_uiState.value.isYandexWaveActive && track?.source == TrackSource.YANDEX_MUSIC) {
                YandexMusicManager.sendWaveFeedback("trackStarted", track.remoteTrackId)
                maybeRefillYandexWave(c)
            } else {
                maybeRefillEndlessWave(c)
            }
            if (fastQueuePos < 0 || _uiState.value.playbackQueue.size != c.mediaItemCount) {
                rebuildPlaybackQueue(c)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val c = transport ?: return
            val effectivePlaying = computeEffectiveIsPlaying(c)
            updatePlayTrackingState(c.isPlaying)
            if (_uiState.value.isPlaying != effectivePlaying) {
                _uiState.update { it.copy(isPlaying = effectivePlaying) }
            }
            if (playbackState == PlayerTransport.STATE_ENDED) {
                finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = false)
            }
            if (playbackState == PlayerTransport.STATE_READY) {
                if (isAwaitingTrackCommit(c)) return
                val track = _uiState.value.currentTrack
                if (track?.source == TrackSource.YANDEX_MUSIC) {
                    val freshLabel = YandexMusicApi.getCachedQualityLabel(track.remoteTrackId)
                    if (freshLabel != null && _uiState.value.audioQualityLabel != freshLabel) {
                        audioQualityCache[track.id] = freshLabel
                        _uiState.update { it.copy(audioQualityLabel = freshLabel) }
                    }
                } else if (track?.source == TrackSource.SOUNDCLOUD) {
                    val freshLabel = SoundCloudApi.getCachedQualityLabel(track.remoteTrackId)
                    if (freshLabel != null && _uiState.value.audioQualityLabel != freshLabel) {
                        audioQualityCache[track.id] = freshLabel
                        _uiState.update { it.copy(audioQualityLabel = freshLabel) }
                    }
                } else if (track?.source == TrackSource.YOUTUBE_MUSIC) {
                    val freshLabel = YouTubeMusicApi.getCachedQualityLabel(track.remoteTrackId)
                    if (freshLabel != null && _uiState.value.audioQualityLabel != freshLabel) {
                        audioQualityCache[track.id] = freshLabel
                        _uiState.update { it.copy(audioQualityLabel = freshLabel) }
                    }
                }
                val realDur = c.duration.takeIf { it > 0 } ?: track?.durationMs ?: 0L
                if (track?.id == trackedTrack?.id && realDur > 0L) trackedDurationMs = realDur
                val rawPos = c.currentPosition.coerceAtLeast(0L)
                if (isStaleDuringPendingSeek(track?.id, rawPos, effectivePlaying)) return
                emitPlaybackSync(track?.id, rawPos, realDur, effectivePlaying, force = true, isHardJump = false)
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: PlayerTransport.PositionInfo,
            newPosition: PlayerTransport.PositionInfo,
            reason: Int
        ) {
            if (isDispatchingLocalSeek) return
            val c = transport ?: return
            if (isAwaitingTrackCommit(c)) return
            val track = _uiState.value.currentTrack
            val dur = c.duration.takeIf { it > 0 } ?: track?.durationMs ?: 0L
            val effectivePlaying = computeEffectiveIsPlaying(c)
            val reportedPos = newPosition.positionMs.coerceAtLeast(0L)
            val target = pendingSeekTargetMs
            if (reason == PlayerTransport.DISCONTINUITY_REASON_SEEK &&
                target != null &&
                track?.id == pendingSeekTrackId &&
                abs(reportedPos - target) <= 1_500L
            ) {
                // Бесшовная дека завершила предбуферизацию и встала на целевую позицию — снимаем блокировку
                clearPendingSeek()
                ignorePollUntilRealtimeMs = 0L
            }
            val safePos = resolvePositionDuringPendingSeek(track?.id, reportedPos, effectivePlaying)
            emitPlaybackSync(track?.id, safePos, dur, effectivePlaying, force = true, isHardJump = true)
        }
    }

    init {
        EqualizerManager.ensureInitialized(appContext)
        GachaManager.ensureInitialized(appContext)
        _uiState.update { it.copy(alarmConfig = AlarmStorage.load(appContext)) }

        viewModelScope.launch {
            ThemeStorage.getAppearanceFlow(appContext).collectLatest { app ->
                _uiState.update {
                    it.copy(
                        appTheme = app.appTheme,
                        amoledBlack = app.amoledBlack,
                    backgroundCoverEnabled = app.backgroundCoverEnabled,
                        vividTheme = app.vividTheme,
                        coverStyle = app.coverStyle,
                        controlsLayout = app.controlsLayout,
                        coverSwipeDirection = app.coverSwipeDirection,
                        albumViewStyle = app.albumViewStyle,
                        trackViewStyle = app.trackViewStyle,
                        gameTheme = app.gameTheme,
                        gameSecondaryTheme = app.gameSecondaryTheme
                    )
                }
                AppPlatform.current.onAppearanceChanged(appContext, app)
            }
        }

        viewModelScope.launch {
            EqualizerManager.state.collectLatest { eq ->
                _uiState.update { it.copy(equalizerState = eq) }
            }
        }

        viewModelScope.launch {
            while (true) {
                delay(500L)
                val c = transport
                if (c != null) {
                    val effectivePlaying = computeEffectiveIsPlaying(c)
                    updatePlayTrackingState(c.isPlaying)
                    if (c.isPlaying && !trackedEventFlushed) {
                        checkAndRecordSuccessfulListen()
                        if (currentAccumulatedListenMs() >= (if (checkpointMs == 0L) 3000L else checkpointMs + 15_000L)) checkpointListening()
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (now >= ignorePollUntilRealtimeMs && c.mediaItemCount > 0 && !isAwaitingTrackCommit(c)) {
                        val track = _uiState.value.currentTrack
                        val dur = c.duration.takeIf { it > 0 } ?: track?.durationMs ?: 0L
                        val rawPos = c.currentPosition.coerceAtLeast(0L)
                        if (!isStaleDuringPendingSeek(track?.id, rawPos, effectivePlaying)) {
                            emitPlaybackSync(track?.id, rawPos, dur, effectivePlaying, force = false, isHardJump = false)
                        }
                    }
                }
            }
        }

        loadPlaylists()
        GlobalLeaderboardManager.ensureLoaded(appContext)
        loadWaveStats()
        viewModelScope.launch { syncListeningHistory() }
        connectToPlaybackService()

        // Подключаем живые колбэки облачной синхронизации плейлистов и лайков
        AccountCloudSyncManager.localTracksProvider = { _uiState.value.tracks }
        AccountCloudSyncManager.localLikedTrackIdsProvider = {
            waveStats.entries.mapNotNullTo(HashSet()) { (k, v) -> if (v.liked) k else null }
        }
        AccountCloudSyncManager.onCloudPlaylistsAndLikesApplied = { cloudPlaylists, likedSigs ->
            applyCloudPlaylistsAndLikes(cloudPlaylists, likedSigs)
        }
    }

    // ==================== Локальная «Моя волна», точная статистика и DSP-анализ ====================

    private var activeListenKey = ListeningHistory.key()
    private var activeOwner = ""
    private var checkpointMs = 0L

    private fun checkpointListening() {
        val track = trackedTrack ?: return
        if (trackedEventFlushed || !profilesLoaded.isCompleted) return
        val ms = currentAccumulatedListenMs()
        if (ms < 3000 || ms <= checkpointMs) return
        checkpointMs = ms
        val duration = (trackedDurationMs.takeIf { it > 0 } ?: track.durationMs).coerceAtLeast(0)
        val event = ListeningEvent(track.id, System.currentTimeMillis(), ms, duration,
            trackedPlayCounted || (duration > 0 && ms >= duration * 0.75), false,
            track.artist, track.album, track.title, activeListenKey, activeOwner)
        recordHistory(event)
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
    }

    private fun recordHistory(event: ListeningEvent) {
        listeningEvents.removeAll { it.key == event.key }
        listeningEvents.add(event)
        if (listeningEvents.size > ListeningHistory.LIMIT &&
            listeningEvents.count { it.owner == event.owner } > ListeningHistory.LIMIT) {
            listeningEvents.removeAt(listeningEvents.indexOfFirst { it.owner == event.owner })
        }
    }

    private suspend fun syncListeningHistory() {
        profilesLoaded.await()
        var owner = ListeningHistory.owner(appContext)
        fun savedCursor() = listeningEvents.filter { it.owner == owner }.maxOfOrNull { it.pageCursor } ?: 0L
        var cursor = savedCursor()
        var next = 0L
        var lastRequest = -1
        while (true) {
            val current = ListeningHistory.owner(appContext)
            if (owner != current) {
                checkpointListening()
                owner = current
                startTrackingNewTrack(trackedTrack, trackedDurationMs, transport?.isPlaying == true, forceReset = true)
                cursor = savedCursor()
                next = 0
                refreshWaveAndStatsUi(immediate = true)
            }
            val request = ListeningHistory.request.value
            if (ListeningHistory.enabled(appContext, owner) &&
                (request != lastRequest || SystemClock.elapsedRealtime() >= next)) {
                lastRequest = request
                val auth = GlobalLeaderboardManager.authState
                val address = OnlineServerConfig.getServerAddress(appContext)
                if (!auth.isLoggedIn || owner != "$address/${auth.userId}") continue
                val reset = ListeningHistory.cutoff(appContext, owner)
                if (listeningEvents.any { it.owner.isEmpty() }) {
                    listeningEvents.replaceAll { if (it.owner.isEmpty()) it.copy(owner = owner) else it }
                    if (activeOwner.isEmpty()) activeOwner = owner
                    persistWaveStatsAsync(immediate = true)
                }
                val batch = listeningEvents.asSequence().filter {
                    it.owner == owner && !it.synced && (trackedEventFlushed || it.key != activeListenKey) &&
                        it.timestampMs > reset && it.timestampMs <= System.currentTimeMillis() &&
                        it.listenedMs in 3000L..604_800_000L && it.durationMs in 0L..604_800_000L
                }.take(200).map { e ->
                    if (e.title.isBlank()) e.copy(title = libraryLookupById[e.trackId]?.title.orEmpty()) else e
                }.toList()
                ListeningHistory.status.value = owner to "Обновление…"
                var more = false
                val result = try {
                    val page = withContext(Dispatchers.IO) {
                        ListeningHistory.exchange(address, auth, owner, cursor, reset, batch)
                    }
                    if (owner != ListeningHistory.owner(appContext) || auth.token != GlobalLeaderboardManager.authState.token ||
                        !ListeningHistory.enabled(appContext, owner) || reset != ListeningHistory.cutoff(appContext, owner)) continue
                    if (page == null) "Нужно обновить сервер" else {
                        if (page.reset > reset) ListeningHistory.reset(appContext, owner, page.reset)
                        if (batch.isNotEmpty() || page.events.isNotEmpty() || page.reset > reset) {
                            val merged = ListeningHistory.merge(listeningEvents, page.events,
                                batch.mapTo(hashSetOf()) { it.key }, owner, page.reset)
                            listeningEvents.clear()
                            listeningEvents.addAll(merged)
                            // Store the page boundary in the same file as its events. A lost
                            // checkpoint causes a harmless replay, never a skipped page.
                            page.events.lastOrNull()?.let { last ->
                                val i = listeningEvents.indexOfLast { it.owner == owner && it.key == last.key }
                                if (i >= 0) listeningEvents[i] = listeningEvents[i].copy(pageCursor = page.cursor)
                            }
                            persistWaveStatsAsync()
                            refreshWaveAndStatsUi()
                        }
                        cursor = page.cursor
                        more = page.more || batch.size == 200
                        if (more) "Обновление…" else "Синхронизировано · обновить"
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    "Не удалось обновить · повторить"
                }
                ListeningHistory.status.value = owner to result
                next = SystemClock.elapsedRealtime() + 120_000L
                if (more) {
                    next = 0
                    delay(200)
                    continue
                }
            }
            delay(2000)
        }
    }

    private fun loadWaveStats() {
        viewModelScope.launch {
            val (loadedStats, loadedEvents, loadedTransitions, loadedProfiles) = withContext(Dispatchers.IO) {
                val app: Context = appContext
                Quadruple(
                    WaveStatsStorage.loadStats(app),
                    WaveStatsStorage.loadEvents(app),
                    WaveStatsStorage.loadTransitions(app),
                    profileStore.load()
                )
            }
            waveStats.clear()
            waveStats.putAll(loadedStats)
            listeningEvents.addAll(0, loadedEvents)
            waveTransitions.clear()
            waveTransitions.putAll(loadedTransitions)
            audioProfiles.clear()
            audioProfiles.putAll(loadedProfiles)
            profilesLoaded.complete(Unit)
            refreshWaveAndStatsUi()
            if (_uiState.value.tracks.isNotEmpty()) {
                startBackgroundAudioAnalysis(_uiState.value.tracks)
            }
        }
    }

    private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun persistWaveStatsAsync(immediate: Boolean = false) {
        statsPersistJob?.cancel()
        statsPersistJob = viewModelScope.launch {
            profilesLoaded.await()
            if (!immediate) delay(1_500L)
            val statsSnap = HashMap(waveStats)
            val eventsSnap = ArrayList(listeningEvents)
            val transSnap = HashMap(waveTransitions)
            withContext(Dispatchers.IO) {
                val app: Context = appContext
                WaveStatsStorage.saveStats(app, statsSnap)
                WaveStatsStorage.saveEvents(app, eventsSnap)
                WaveStatsStorage.saveTransitions(app, transSnap)
            }
        }
    }

    private fun refreshWaveAndStatsUi(immediate: Boolean = false) {
        // Лайк / дизлайк текущего трека обновляем мгновенно (O(1)), а тяжёлые агрегаты уводим в Dispatchers.Default
        val nowInstantMs = System.currentTimeMillis()
        val curIdInstant = _uiState.value.currentTrack?.id
        val curStInstant = curIdInstant?.let { waveStats[it] }
        val likedNow = curStInstant?.liked == true
        val downvotedNow = curStInstant?.isCurrentlyDownvoted(nowInstantMs) == true
        val instantLikedIds = waveStats.entries.mapNotNullTo(HashSet()) { (k, v) -> if (v.liked) k else null }
        if (_uiState.value.currentTrackWaveLiked != likedNow ||
            _uiState.value.currentTrackWaveDownvoted != downvotedNow ||
            _uiState.value.likedLocalTrackIds != instantLikedIds
        ) {
            _uiState.update {
                it.copy(
                    currentTrackWaveLiked = likedNow,
                    currentTrackWaveDownvoted = downvotedNow,
                    likedLocalTrackIds = instantLikedIds
                )
            }
        }

        statsRefreshJob?.cancel()
        statsRefreshJob = viewModelScope.launch {
            if (!immediate) delay(550L)
            val tracks = _uiState.value.tracks
            val period = _uiState.value.statsPeriod
            val nowMs = System.currentTimeMillis()
            val statsSnap = HashMap(waveStats)
            val owner = ListeningHistory.owner(appContext)
            val eventsSnap = listeningEvents.filter { it.owner.isEmpty() || it.owner == owner }
            val profilesSnap = HashMap(audioProfiles)

            val computed = withContext(Dispatchers.Default) {
                val listenedCount = statsSnap.values.count { it.playCount > 0 }
                val topArtist = LocalWaveGenerator.computeTopArtist(tracks, statsSnap)
                val statsSnapshot = ListeningStatsAggregator.computeStats(
                    period = period,
                    events = eventsSnap,
                    tracks = tracks,
                    audioProfiles = profilesSnap,
                    nowMs = nowMs
                )
                val tasteSnapshot = ListeningStatsAggregator.computeTasteProfile(
                    tracks = tracks,
                    stats = statsSnap,
                    audioProfiles = profilesSnap,
                    nowMs = nowMs
                )
                val analyzedCount = tracks.count { t -> profilesSnap[t.id]?.let { it.energy >= 0f } == true }
                Quadruple(listenedCount to analyzedCount, topArtist, statsSnapshot, tasteSnapshot)
            }

            val curId = _uiState.value.currentTrack?.id
            val curSt = curId?.let { waveStats[it] }
            _uiState.update {
                it.copy(
                    waveListenedTracksCount = computed.first.first,
                    waveTopArtist = computed.second,
                    listeningStats = computed.third,
                    tasteProfile = computed.fourth,
                    currentTrackWaveLiked = curSt?.liked == true,
                    currentTrackWaveDownvoted = curSt?.isCurrentlyDownvoted(nowMs) == true,
                    audioAnalyzedCount = if (it.isAnalyzingAudio) it.audioAnalyzedCount else computed.first.second
                )
            }
        }
    }

    private fun startBackgroundAudioAnalysis(tracks: List<AudioTrack>, forceRescan: Boolean = false) {
        rescanRequested = rescanRequested || forceRescan
        // Оба источника загружаются параллельно при старте. Нельзя затереть профили с диска.
        if (!profilesLoaded.isCompleted) return
        audioAnalysisJob?.cancel()
        audioAnalysisJob = viewModelScope.launch {
            analysisLock.withLock {
                if (rescanRequested) {
                    withContext(Dispatchers.IO) { profileStore.clear() }
                    audioProfiles.clear()
                    rescanRequested = false
                }
                val now = System.currentTimeMillis()
                val snapshot = HashMap(audioProfiles)
                val (pending, analyzedBefore) = withContext(Dispatchers.Default) {
                    tracks.filter { snapshot[it.id]?.needsAnalysis(it.dateAdded, now) != false } to
                        tracks.count { snapshot[it.id]?.let { p -> p.dateAdded == it.dateAdded && p.energy >= 0f } == true }
                }
                var count = analyzedBefore
                _uiState.update { it.copy(isAnalyzingAudio = pending.isNotEmpty(), audioAnalyzedCount = count) }
                if (pending.isEmpty()) return@withLock

                val batch = ArrayList<TrackAudioProfile>(8)
                try {
                    for (track in pending) {
                        ensureActive()
                        AppPlatform.current.awaitAnalysisSlot()
                        val profile = withContext(Dispatchers.IO) {
                            LocalAudioAnalyzer.analyzeTrack(appContext, track)
                        }
                        // Только Main изменяет карту. После удаления трек может ещё декодироваться.
                        if (libraryLookupById[track.id]?.dateAdded != track.dateAdded) continue
                        audioProfiles[track.id] = profile
                        if (profile.energy >= 0f) count++
                        batch.add(profile)
                        if (batch.size % 8 == 0) {
                            // При нехватке места не накапливаем вторую копию всей медиатеки.
                            if (withContext(Dispatchers.IO) { profileStore.append(batch) } || batch.size >= 64) batch.clear()
                            _uiState.update { it.copy(audioAnalyzedCount = count) }
                        }
                        delay(if (_uiState.value.isPlaying) 100L else 35L)
                    }
                    val complete = HashMap(audioProfiles)
                    if (withContext(Dispatchers.IO) { profileStore.compact(complete) }) batch.clear()
                } finally {
                    if (batch.isNotEmpty()) {
                        withContext(NonCancellable + Dispatchers.IO) { profileStore.append(batch) }
                    }
                    _uiState.update { it.copy(isAnalyzingAudio = false, audioAnalyzedCount = count) }
                }
                refreshWaveAndStatsUi()
            }
        }
    }

    fun rescanAudioProfiles() {
        startBackgroundAudioAnalysis(_uiState.value.tracks, forceRescan = true)
    }

    private fun startTrackingNewTrack(
        track: AudioTrack?,
        durationMs: Long,
        isPlayingNow: Boolean,
        forceReset: Boolean = false
    ) {
        if (track == null) {
            trackedTrack = null
            trackedAccumulatedPlayMs = 0L
            trackedPlaySegmentStartMs = 0L
            trackedPlayCounted = false
            trackedSkipCounted = false
            trackedEventFlushed = false
            return
        }
        if (!forceReset && trackedTrack?.id == track.id) return
        activeListenKey = ListeningHistory.key()
        activeOwner = ListeningHistory.owner(appContext)
        checkpointMs = 0L
        trackedTrack = track
        trackedDurationMs = durationMs.takeIf { it > 0L } ?: track.durationMs
        trackedAccumulatedPlayMs = 0L
        trackedPlaySegmentStartMs = if (isPlayingNow) SystemClock.elapsedRealtime() else 0L
        trackedPlayCounted = false
        trackedSkipCounted = false
        trackedEventFlushed = false
    }

    private fun updatePlayTrackingState(isPlayingNow: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (isPlayingNow) {
            if (trackedPlaySegmentStartMs == 0L) trackedPlaySegmentStartMs = now
        } else if (trackedPlaySegmentStartMs > 0L) {
            trackedAccumulatedPlayMs += (now - trackedPlaySegmentStartMs).coerceAtLeast(0L)
            trackedPlaySegmentStartMs = 0L
            checkpointListening()
        }
    }

    private fun currentAccumulatedListenMs(): Long {
        val live = if (trackedPlaySegmentStartMs > 0L) {
            (SystemClock.elapsedRealtime() - trackedPlaySegmentStartMs).coerceAtLeast(0L)
        } else 0L
        return trackedAccumulatedPlayMs + live
    }

    private fun checkAndRecordSuccessfulListen() {
        val track = trackedTrack ?: return
        if (trackedPlayCounted) return
        val dur = trackedDurationMs.takeIf { it > 0L } ?: track.durationMs
        val thresholdMs = if (dur > 0L) {
            minOf(25_000L, (dur * 0.42).toLong().coerceAtLeast(8_000L))
        } else 20_000L

        if (currentAccumulatedListenMs() >= thresholdMs) {
            trackedPlayCounted = true
            val nowMs = System.currentTimeMillis()
            val slot = ListeningStatsAggregator.currentTimeSlot(nowMs)
            val old = waveStats[track.id] ?: TrackTasteStats()
            val nextSlots = old.timeSlotPlays.toMutableList().apply {
                if (size < 6) repeat(6 - size) { add(0) }
                this[slot] = this[slot] + 1
            }
            waveStats[track.id] = old.copy(
                playCount = old.playCount + 1,
                lastPlayedAt = nowMs,
                timeSlotPlays = nextSlots
            )
            // Фиксируем переход в графе вкусов от предыдущего дослушанного трека
            lastCompletedTrack?.let { prev ->
                if (prev.id != track.id) {
                    val tk = LocalWaveGenerator.transitionKey(prev.id, track.id)
                    waveTransitions[tk] = (waveTransitions[tk] ?: 0) + 1
                    val pArt = prev.artist.trim().lowercase(Locale.getDefault())
                    val cArt = track.artist.trim().lowercase(Locale.getDefault())
                    if (pArt.isNotBlank() && cArt.isNotBlank() && !pArt.contains("неизвестный") && !cArt.contains("неизвестный")) {
                        val ak = LocalWaveGenerator.artistTransitionKey(pArt, cArt)
                        waveTransitions[ak] = (waveTransitions[ak] ?: 0) + 1
                    }
                }
            }
            lastCompletedTrack = track
            GachaManager.recordTrackListened(appContext, track.id)
            refreshWaveAndStatsUi()
            persistWaveStatsAsync()
        }
    }

    private fun finalizeCurrentTrackTracking(wasManualSkip: Boolean, wasRepeated: Boolean) {
        val track = trackedTrack ?: return
        if (trackedEventFlushed) return
        updatePlayTrackingState(false)
        val listenedMs = trackedAccumulatedPlayMs.coerceAtLeast(0L)
        if (_uiState.value.isYandexWaveActive && track.source == TrackSource.YANDEX_MUSIC && track.remoteTrackId != null) {
            val sec = (listenedMs / 1000f).coerceAtLeast(0.5f)
            val feedbackType = if (wasManualSkip && listenedMs < (trackedDurationMs * 0.75f)) "skip" else "trackFinished"
            YandexMusicManager.sendWaveFeedback(feedbackType, track.remoteTrackId, sec)
        }
        if (listenedMs < 3_000L) return

        trackedEventFlushed = true
        val dur = (trackedDurationMs.takeIf { it > 0L } ?: track.durationMs).coerceAtLeast(1L)
        val completion = (listenedMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        val isFullListen = (trackedDurationMs > 0L || track.durationMs > 0L) && completion >= 0.75f
        val isEarlySkip = wasManualSkip && !trackedPlayCounted && listenedMs in 1_200L..18_000L && completion < 0.28f
        val nowMs = System.currentTimeMillis()
        val old = waveStats[track.id] ?: TrackTasteStats()

        waveStats[track.id] = old.copy(
            fullListenCount = old.fullListenCount + if (isFullListen) 1 else 0,
            skipCount = old.skipCount + if (isEarlySkip && !trackedSkipCounted) 1 else 0,
            repeatCount = old.repeatCount + if (wasRepeated) 1 else 0,
            totalListenedMs = old.totalListenedMs + listenedMs,
            completionSum = old.completionSum + completion,
            completionSamples = old.completionSamples + 1,
            lastPlayedAt = nowMs
        )
        if (isEarlySkip) trackedSkipCounted = true
        ListeningHistory.request.value++

        recordHistory(
            ListeningEvent(
                key = activeListenKey, owner = activeOwner, title = track.title,
                trackId = track.id,
                timestampMs = nowMs,
                listenedMs = listenedMs,
                durationMs = if (trackedDurationMs > 0 || track.durationMs > 0) dur else 0L,
                completed = trackedPlayCounted || isFullListen,
                skipped = isEarlySkip,
                artist = track.artist,
                album = track.album
            )
        )
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
    }

    private fun recordEarlySkipIfNeeded() {
        finalizeCurrentTrackTracking(wasManualSkip = true, wasRepeated = false)
    }

    fun startMyWave(mode: WaveMode = _uiState.value.waveSettings.mode) {
        val allTracks = _uiState.value.tracks
        if (allTracks.isEmpty()) return

        val updatedSettings = _uiState.value.waveSettings.copy(mode = mode)
        WaveStatsStorage.saveSettings(appContext, updatedSettings)
        startLocalWave(updatedSettings, _uiState.value.currentTrack)
    }

    private fun startLocalWave(
        settings: WaveSettings,
        anchor: AudioTrack?,
        keepUserSettings: Boolean = false,
        onMessage: ((String) -> Unit)? = null
    ) {
        waveStartJob?.cancel()
        val state = _uiState.value
        val stats = HashMap(waveStats)
        val profiles = HashMap(audioProfiles)
        val transitions = HashMap(waveTransitions)
        waveStartJob = viewModelScope.launch {
            val queue = withContext(Dispatchers.Default) {
                LocalWaveGenerator.buildQueue(
                    tracks = state.tracks,
                    playlists = state.playlists,
                    stats = stats,
                    audioProfiles = profiles,
                    transitions = transitions,
                    settings = settings,
                    anchorTrack = anchor,
                    excludeFirstIds = anchor?.let { setOf(it.id) }.orEmpty(),
                    maxSize = 50
                )
            }
            if (_uiState.value.tracks !== state.tracks) return@launch
            if (queue.isEmpty()) {
                onMessage?.invoke("Недостаточно треков для волны")
                return@launch
            }
            waveStartJob = null
            _uiState.update {
                it.copy(waveMode = settings.mode, waveSettings = if (keepUserSettings) it.waveSettings else settings,
                    isWaveActive = true, isYandexWaveActive = false)
            }
            val controller = transport
            if (controller != null) {
                startPlayback(controller, queue, 0, forceShuffle = false, keepWaveActive = true)
            } else {
                pendingPlayback = Triple(queue, 0, false)
            }
            onMessage?.invoke("Волна по треку «${anchor?.title}»")
        }
    }

    fun updateWaveSettings(newSettings: WaveSettings, restartImmediately: Boolean = true) {
        WaveStatsStorage.saveSettings(appContext, newSettings)
        _uiState.update { it.copy(waveMode = newSettings.mode, waveSettings = newSettings) }
        if (restartImmediately) {
            startMyWave(newSettings.mode)
        }
    }

    fun toggleMyWave() {
        if (_uiState.value.isWaveActive && _uiState.value.currentTrack != null) {
            togglePlayPause()
        } else {
            startMyWave(_uiState.value.waveSettings.mode)
        }
    }

    fun selectWaveMode(mode: WaveMode, startImmediately: Boolean = true) {
        val updated = _uiState.value.waveSettings.copy(mode = mode)
        WaveStatsStorage.saveSettings(appContext, updated)
        _uiState.update { it.copy(waveMode = mode, waveSettings = updated) }
        if (startImmediately || _uiState.value.isWaveActive) {
            startMyWave(mode)
        }
    }

    fun toggleCurrentTrackWaveLike() {
        val track = _uiState.value.currentTrack ?: return
        toggleTrackWaveLike(track)
    }

    fun toggleTrackWaveLike(track: AudioTrack): Boolean {
        val old = waveStats[track.id] ?: TrackTasteStats()
        val nextLiked = !old.liked
        waveStats[track.id] = old.copy(
            liked = nextLiked,
            downvotedAt = if (nextLiked) 0L else old.downvotedAt
        )
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
        AccountCloudSyncManager.markDirtyAndScheduleSync(appContext)
        return nextLiked
    }

    fun downvoteTrackAndSkip(track: AudioTrack) {
        val old = waveStats[track.id] ?: TrackTasteStats()
        val nowMs = System.currentTimeMillis()
        waveStats[track.id] = old.copy(
            liked = false,
            downvotedAt = nowMs,
            skipCount = old.skipCount + 1
        )
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
        AccountCloudSyncManager.markDirtyAndScheduleSync(appContext)
        skipNext()
    }

    fun startWaveByTrack(track: AudioTrack, onMessage: (String) -> Unit = {}) {
        waveStartJob?.cancel()
        when (track.source) {
            TrackSource.SERVER -> onMessage("Волна по треку пока недоступна для публикаций")
            TrackSource.LOCAL -> {
                val allTracks = _uiState.value.tracks
                if (allTracks.isEmpty()) return
                val updatedSettings = _uiState.value.waveSettings.copy(mode = WaveMode.MIX)
                startLocalWave(updatedSettings, track, keepUserSettings = true, onMessage = onMessage)
            }
            TrackSource.YANDEX_MUSIC -> {
                val remoteId = track.remoteTrackId ?: return
                viewModelScope.launch {
                    val tracks = YandexMusicManager.fetchWaveByTrack(remoteId)
                    if (tracks.isNotEmpty()) {
                        playYandexTracks(tracks, 0, isYandexWave = true)
                        tracks.firstOrNull()?.remoteTrackId?.let { firstId ->
                            YandexMusicManager.sendWaveFeedback("trackStarted", firstId)
                        }
                        onMessage("Моя волна ЯМ по «${track.title}»")
                    } else {
                        onMessage("Не удалось запустить волну по треку")
                    }
                }
            }
            TrackSource.SOUNDCLOUD -> {
                val remoteId = track.remoteTrackId ?: return
                viewModelScope.launch {
                    val related = SoundCloudManager.fetchRelatedTracks(remoteId)
                    if (related.isNotEmpty()) {
                        playSoundCloudTracks(related, 0)
                        onMessage("Похожие треки на «${track.title}»")
                    } else {
                        onMessage("Не удалось найти похожие треки SoundCloud")
                    }
                }
            }
            TrackSource.YOUTUBE_MUSIC -> {
                val videoId = track.remoteTrackId ?: return
                viewModelScope.launch {
                    val radio = YouTubeMusicManager.fetchRadioTracks(videoId)
                    if (radio.isNotEmpty()) {
                        playYouTubeMusicTracks(radio, 0)
                        onMessage("Радио YouTube Music по «${track.title}»")
                    } else {
                        onMessage("Не удалось запустить радио YouTube Music")
                    }
                }
            }
        }
    }

    fun removeLikedTrack(trackId: Long) {
        val old = waveStats[trackId] ?: return
        waveStats[trackId] = old.copy(liked = false)
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
    }

    fun downvoteCurrentTrackInWave(): Boolean {
        val track = _uiState.value.currentTrack ?: return false
        val old = waveStats[track.id] ?: TrackTasteStats()
        val nowMs = System.currentTimeMillis()
        waveStats[track.id] = old.copy(
            liked = false,
            downvotedAt = nowMs,
            skipCount = old.skipCount + 1
        )
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
        if (_uiState.value.isWaveActive) {
            skipNext()
        }
        return true
    }

    fun restoreDownvotedTrack(trackId: Long) {
        val old = waveStats[trackId] ?: return
        waveStats[trackId] = old.copy(downvotedAt = 0L)
        refreshWaveAndStatsUi()
        persistWaveStatsAsync()
    }

    fun selectStatsPeriod(period: StatsPeriod) {
        if (_uiState.value.statsPeriod == period) return
        _uiState.update { it.copy(statsPeriod = period) }
        refreshWaveAndStatsUi(immediate = true)
    }

    fun playAlbumByKey(albumKey: String) {
        val albumTracks = _uiState.value.tracksForAlbum(albumKey)
        albumTracks.firstOrNull()?.let { first -> playTrack(first, albumTracks) }
    }

    fun resetWaveStats() {
        waveStats.clear()
        val owner = ListeningHistory.owner(appContext)
        statsPersistJob?.cancel()
        listeningEvents.removeAll { it.owner.isEmpty() || it.owner == owner }
        if (ListeningHistory.enabled(appContext, owner)) ListeningHistory.reset(appContext, owner, System.currentTimeMillis())
        startTrackingNewTrack(trackedTrack, trackedDurationMs, transport?.isPlaying == true, forceReset = true)
        waveTransitions.clear()
        lastCompletedTrack = null
        persistWaveStatsAsync(immediate = true)
        refreshWaveAndStatsUi(immediate = true)
    }

    fun playSoundCloudTracks(tracks: List<AudioTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _uiState.update { it.copy(isWaveActive = false, isYandexWaveActive = false) }
        val c = transport
        if (c != null) {
            startPlayback(c, tracks, safeIdx, forceShuffle = null, keepWaveActive = false, keepYandexWaveActive = false)
        } else {
            pendingPlayback = Triple(tracks, safeIdx, null)
        }
    }

    fun playYouTubeMusicTracks(tracks: List<AudioTrack>, startIndex: Int) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _uiState.update { it.copy(isWaveActive = false, isYandexWaveActive = false) }
        val c = transport
        if (c != null) {
            startPlayback(c, tracks, safeIdx, forceShuffle = null, keepWaveActive = false, keepYandexWaveActive = false)
        } else {
            pendingPlayback = Triple(tracks, safeIdx, null)
        }
    }

    fun playYandexTracks(tracks: List<AudioTrack>, startIndex: Int, isYandexWave: Boolean = false) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        _uiState.update { it.copy(isWaveActive = false, isYandexWaveActive = isYandexWave) }
        val c = transport
        if (c != null) {
            startPlayback(c, tracks, safeIdx, forceShuffle = if (isYandexWave) false else null, keepWaveActive = false, keepYandexWaveActive = isYandexWave)
        } else {
            pendingPlayback = Triple(tracks, safeIdx, if (isYandexWave) false else null)
        }
    }

    fun toggleYandexMyWave() {
        if (_uiState.value.isYandexWaveActive && _uiState.value.currentTrack?.source == TrackSource.YANDEX_MUSIC) {
            togglePlayPause()
            return
        }
        viewModelScope.launch {
            val tracks = YandexMusicManager.fetchWaveBatch(
                queueTrackId = null,
                isFirstStart = true,
                stationId = "user:onyourwave"
            )
            if (tracks.isNotEmpty()) {
                playYandexTracks(tracks, 0, isYandexWave = true)
                tracks.firstOrNull()?.remoteTrackId?.let { firstId ->
                    YandexMusicManager.sendWaveFeedback("trackStarted", firstId)
                }
            }
        }
    }

    private fun maybeRefillYandexWave(controller: PlayerTransport, currentIndexOverride: Int? = null) {
        if (!_uiState.value.isYandexWaveActive) return
        val curIdx = currentIndexOverride ?: controller.currentMediaItemIndex.coerceAtLeast(0)
        val remaining = controller.mediaItemCount - 1 - curIdx
        // Rotor отдаёт по 5 треков за запрос — догружаем заранее, как только впереди <= 5 треков
        if (remaining > 5) return
        if (yandexWaveRefillJob?.isActive == true) return

        val anchorRemoteId = currentPlaylist.getOrNull(curIdx)?.remoteTrackId
            ?: currentPlaylist.lastOrNull()?.remoteTrackId
        val stationId = YandexMusicManager.activeRotorStationId
        yandexWaveRefillJob = viewModelScope.launch {
            var nextBatch = YandexMusicManager.fetchWaveBatch(
                queueTrackId = anchorRemoteId,
                isFirstStart = false,
                stationId = stationId
            )
            if (nextBatch.isEmpty()) return@launch
            val c = transport ?: return@launch
            if (!_uiState.value.isYandexWaveActive) return@launch

            val existingIds = currentPlaylist.takeLast(35).mapNotNullTo(HashSet()) { it.remoteTrackId }
            var filtered = nextBatch.filter { it.remoteTrackId == null || it.remoteTrackId !in existingIds }

            // Если Rotor вернул ту же пятёрку — отправляем feedback по последнему треку и запрашиваем новую пачку
            if (filtered.isEmpty()) {
                val tailId = currentPlaylist.lastOrNull()?.remoteTrackId
                if (!tailId.isNullOrBlank()) {
                    YandexMusicManager.sendWaveFeedback("trackFinished", tailId, 180f)
                    delay(250L)
                    nextBatch = YandexMusicManager.fetchWaveBatch(
                        queueTrackId = tailId,
                        isFirstStart = false,
                        stationId = stationId
                    )
                    filtered = nextBatch.filter { it.remoteTrackId == null || it.remoteTrackId !in existingIds }
                }
            }

            if (filtered.isEmpty()) return@launch
            if (!_uiState.value.isYandexWaveActive) return@launch
            appendWaveTracks(c, filtered)
        }
    }

    private fun maybeRefillEndlessWave(controller: PlayerTransport) {
        if (!_uiState.value.isWaveActive) return
        val remaining = controller.mediaItemCount - 1 - controller.currentMediaItemIndex
        if (remaining > 3) return

        val allTracks = _uiState.value.tracks
        if (allTracks.size < 2) return

        if (localWaveRefillJob?.isActive == true) return
        val recentIds = currentPlaylist.takeLast(12).mapTo(HashSet()) { it.id }
        val state = _uiState.value
        val stats = HashMap(waveStats)
        val profiles = HashMap(audioProfiles)
        val transitions = HashMap(waveTransitions)
        val playlist = currentPlaylist
        localWaveRefillJob = viewModelScope.launch {
            val nextBatch = withContext(Dispatchers.Default) {
                LocalWaveGenerator.buildQueue(
                    tracks = allTracks,
                    playlists = state.playlists,
                    stats = stats,
                    audioProfiles = profiles,
                    transitions = transitions,
                    settings = state.waveSettings,
                    anchorTrack = state.currentTrack,
                    excludeFirstIds = recentIds,
                    maxSize = 30
                )
            }
            if (nextBatch.isEmpty() || !_uiState.value.isWaveActive ||
                currentPlaylist !== playlist || transport !== controller) return@launch
            appendWaveTracks(controller, nextBatch)
        }
    }

    private fun appendWaveTracks(controller: PlayerTransport, batch: List<AudioTrack>) {
        if (controller.mediaItemCount != currentPlaylist.size) return
        currentPlaylist.addAll(batch)
        batch.associateByTo(playlistLookupById) { it.id }
        controller.addMediaItems(batch.map { it.toTransportItem() })
        if (controller.mediaItemCount == currentPlaylist.size && !isAwaitingTrackCommit(controller)) {
            controller.trimWaveHistory { currentPlaylist[it].toTransportItem() }
        }
        rebuildPlaybackQueue(controller)
    }

    private fun AudioTrack.toTransportItem(): TransportItem =
        TransportItem(
            mediaId = id.toString(),
            uri = uri,
            title = title,
            artist = artist,
            albumTitle = album,
            artworkUri = albumArtUri
        )

    // ==================== Синхронизация и остальные функции ====================

    private fun emitPlaybackSync(
        trackId: Long?, posMs: Long, durationMs: Long, isPlaying: Boolean, force: Boolean, isHardJump: Boolean
    ) {
        val now = SystemClock.elapsedRealtime()
        val prev = _playbackSync.value
        val projectedPrev = if (prev.isPlaying) prev.anchorPositionMs + (now - prev.anchorRealtimeMs).coerceAtLeast(0L) else prev.anchorPositionMs
        val shouldEmit = force || prev.trackId != trackId || prev.isPlaying != isPlaying || prev.durationMs != durationMs || abs(posMs - projectedPrev) > 50L
        if (shouldEmit) {
            _playbackSync.value = PlaybackSyncState(
                trackId = trackId,
                anchorPositionMs = posMs.coerceAtLeast(0L),
                anchorRealtimeMs = now,
                durationMs = durationMs.coerceAtLeast(0L),
                isPlaying = isPlaying,
                seekNonce = if (isHardJump) prev.seekNonce + 1 else prev.seekNonce
            )
        }
    }

    // Эквалайзер (64-bit Studio DSP)
    fun setEqualizerEnabled(enabled: Boolean) = EqualizerManager.setEnabled(appContext, enabled)
    fun setEqualizerBypassPreview(bypass: Boolean) = EqualizerManager.setBypassPreview(appContext, bypass)
    fun selectEqualizerPreset(preset: EqPreset) = EqualizerManager.selectPreset(appContext, preset)
    fun setEqualizerBandLevel(bandIndex: Int, levelMb: Int) = EqualizerManager.setBandLevel(appContext, bandIndex, levelMb)
    fun setEqualizerPreampMb(preampMb: Int) = EqualizerManager.setPreampMb(appContext, preampMb)
    fun setEqualizerAutoHeadroom(enabled: Boolean) = EqualizerManager.setAutoHeadroom(appContext, enabled)
    fun setBassBoostStrength(strength: Int) = EqualizerManager.setBassBoost(appContext, strength)
    fun setEqualizerStereoWidth(strength: Int) = EqualizerManager.setStereoWidth(appContext, strength)
    fun setEqualizerClarity(strength: Int) = EqualizerManager.setClarity(appContext, strength)
    fun setEqualizerBalance(balancePercent: Int) = EqualizerManager.setBalancePercent(appContext, balancePercent)
    fun resetEqualizer() = EqualizerManager.reset(appContext)

    // Будильник
    fun saveAlarmConfig(config: AlarmConfig) {
        val app: Context = appContext
        AlarmStorage.save(app, config)
        _uiState.update { it.copy(alarmConfig = config) }
        if (config.enabled) AlarmScheduler.schedule(app, config) else AlarmScheduler.cancel(app)
    }

    fun testAlarmNow(config: AlarmConfig) {
        val app: Context = appContext
        AlarmStorage.save(app, config)
        _uiState.update { it.copy(alarmConfig = config) }
        AlarmScheduler.triggerTestNow(app)
    }

    fun onTracksDeleted(deletedIds: Set<Long>) {
        if (deletedIds.isEmpty()) return
        deletedIds.forEach {
            waveStats.remove(it)
            audioProfiles.remove(it)
            audioQualityCache.remove(it)
        }
        // Прослушанное остаётся в статистике и после удаления локального файла.
        persistWaveStatsAsync()

        currentPlaylist = currentPlaylist.filterNotTo(ArrayList()) { it.id in deletedIds }
        deletedIds.forEach { playlistLookupById.remove(it) }
        val remainingTracks = _uiState.value.tracks.filterNot { it.id in deletedIds }
        libraryLookupById = remainingTracks.associateBy { it.id }

        val updatedPlaylists = _uiState.value.playlists.map { pl ->
            pl.copy(trackIds = pl.trackIds.filterNot { it in deletedIds })
        }
        val wasCurrentDeleted = _uiState.value.currentTrack?.id in deletedIds

        _uiState.update { st ->
            st.copy(
                tracks = remainingTracks,
                playlists = updatedPlaylists,
                currentTrack = if (wasCurrentDeleted) null else st.currentTrack,
                isPlaying = if (wasCurrentDeleted) false else st.isPlaying,
                lyrics = if (wasCurrentDeleted) null else st.lyrics
            )
        }
        refreshWaveAndStatsUi()
        viewModelScope.launch(Dispatchers.IO) { PlaylistStorage.savePlaylists(appContext, updatedPlaylists) }

        transport?.let { c ->
            for (i in c.mediaItemCount - 1 downTo 0) {
                val id = c.getMediaItemAt(i).mediaId.toLongOrNull()
                if (id != null && id in deletedIds) c.removeMediaItem(i)
            }
            if (c.mediaItemCount == 0) {
                clearPendingSeek()
                queuePosByMediaIndex.clear()
                c.stop()
                _uiState.update { it.copy(isWaveActive = false, playbackQueue = emptyList(), currentQueuePosition = -1) }
                emitPlaybackSync(null, 0L, 0L, false, force = true, isHardJump = true)
            } else if (wasCurrentDeleted) {
                syncUiWithActiveController(c)
            } else {
                rebuildPlaybackQueue(c)
            }
        }
    }

    // Плейлисты
    private fun loadPlaylists() {
        viewModelScope.launch {
            val before = _uiState.value.playlists
            val loaded = withContext(Dispatchers.IO) { PlaylistStorage.loadPlaylists(appContext) }
            while (before === _uiState.value.playlists) {
                val currentTracks = _uiState.value.tracks
                val reconciled = withContext(Dispatchers.Default) { reconcilePlaylists(loaded, currentTracks) }
                if (_uiState.value.tracks !== currentTracks) continue
                if (before === _uiState.value.playlists) _uiState.update { it.copy(playlists = reconciled) }
                break
            }
        }
    }

    private fun reconcilePlaylists(playlists: List<UserPlaylist>, tracks: List<AudioTrack>): List<UserPlaylist> {
        if (tracks.isEmpty() || playlists.isEmpty()) return playlists
        val entries = tracks.map { LocalTrackIndexEntry(it.id, it.title, it.artist, it.album, it.fileName, it.durationMs) }
        val byId = entries.associateBy { it.id }
        val index = LibraryMatchIndex(entries)
        return playlists.map { pl -> AccountCloudSyncLogic.reconcilePlaylistWithLibrary(pl, entries, byId, index) }
    }

    private fun applyCloudPlaylistsAndLikes(cloudPlaylists: List<UserPlaylist>, likedSigs: List<CloudTrackSignature>) {
        val tracks = _uiState.value.tracks
        val reconciled = if (tracks.isNotEmpty()) reconcilePlaylists(cloudPlaylists, tracks) else cloudPlaylists
        _uiState.update { it.copy(playlists = reconciled) }
        viewModelScope.launch(Dispatchers.IO) { PlaylistStorage.savePlaylists(appContext, reconciled) }

        if (likedSigs.isNotEmpty() && tracks.isNotEmpty()) {
            applyCloudLikedSignatures(likedSigs, tracks)
        }
    }

    private fun applyCloudLikedSignatures(likedSigs: List<CloudTrackSignature>, tracks: List<AudioTrack>) {
        if (likedSigs.isEmpty() || tracks.isEmpty()) return
        viewModelScope.launch {
            profilesLoaded.await()
            val ids = withContext(Dispatchers.Default) {
                val entries = tracks.map { LocalTrackIndexEntry(it.id, it.title, it.artist, it.album, it.fileName, it.durationMs) }
                val byId = entries.associateBy { it.id }
                val index = LibraryMatchIndex(entries)
                likedSigs.mapNotNull { AccountCloudSyncLogic.matchTrackId(it, entries, byId, index) }
            }
            var changed = false
            for (id in ids) {
                if (id !in libraryLookupById) continue
                val old = waveStats[id] ?: TrackTasteStats()
                if (!old.liked) {
                    waveStats[id] = old.copy(liked = true, downvotedAt = 0L)
                    changed = true
                }
            }
            if (changed) {
                refreshWaveAndStatsUi(immediate = true)
                persistWaveStatsAsync()
            }
        }
    }

    private fun enrichPlaylistForSave(pl: UserPlaylist): UserPlaylist {
        val map = libraryLookupById
        val sigs = ArrayList<CloudTrackSignature>()
        val seenKeys = HashSet<String>()
        for (tid in pl.trackIds) {
            val tr = map[tid]
            val sig = if (tr != null) CloudTrackSignature.fromTrack(tr) else pl.cloudTracks.firstOrNull { it.id == tid }
            if (sig != null && seenKeys.add(AccountCloudSyncLogic.signatureKey(sig))) {
                sigs.add(sig)
            }
        }
        // Сохраняем облачные сигнатуры треков, которых пока нет на этом устройстве
        for (sig in pl.cloudTracks) {
            if (sig.id == 0L || sig.id !in map) {
                if (seenKeys.add(AccountCloudSyncLogic.signatureKey(sig))) {
                    sigs.add(sig)
                }
            }
        }
        return pl.copy(updatedAt = System.currentTimeMillis(), cloudTracks = sigs)
    }

    private fun persistPlaylists(updated: List<UserPlaylist>, notifyCloud: Boolean = true) {
        _uiState.update { it.copy(playlists = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            val app: Context = appContext
            PlaylistStorage.savePlaylists(app, updated)
            if (notifyCloud) {
                AccountCloudSyncManager.markDirtyAndScheduleSync(app)
            }
        }
    }

    fun createPlaylist(name: String, initialTrackIds: List<Long> = emptyList()) {
        val clean = name.trim().ifEmpty { return }
        val now = System.currentTimeMillis()
        val created = enrichPlaylistForSave(UserPlaylist(UUID.randomUUID().toString(), clean, initialTrackIds.distinct(), now, now))
        persistPlaylists(listOf(created) + _uiState.value.playlists)
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val clean = newName.trim().ifEmpty { return }
        persistPlaylists(_uiState.value.playlists.map {
            if (it.id == playlistId) enrichPlaylistForSave(it.copy(name = clean)) else it
        })
    }

    fun deletePlaylist(playlistId: String) {
        val app: Context = appContext
        viewModelScope.launch(Dispatchers.IO) {
            PlaylistStorage.recordPlaylistDeleted(app, playlistId)
        }
        persistPlaylists(_uiState.value.playlists.filterNot { it.id == playlistId })
    }

    fun toggleTrackInPlaylist(playlistId: String, trackId: Long) {
        persistPlaylists(_uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                val removing = trackId in pl.trackIds
                val nextIds = if (removing) pl.trackIds.filterNot { it == trackId } else pl.trackIds + trackId
                val nextCloud = if (removing) pl.cloudTracks.filterNot { it.id == trackId } else pl.cloudTracks
                enrichPlaylistForSave(pl.copy(trackIds = nextIds, cloudTracks = nextCloud))
            } else pl
        })
    }

    fun addTracksToPlaylist(playlistId: String, trackIds: List<Long>) {
        if (trackIds.isEmpty()) return
        persistPlaylists(_uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) enrichPlaylistForSave(pl.copy(trackIds = (pl.trackIds + trackIds).distinct())) else pl
        })
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: Long) {
        persistPlaylists(_uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                enrichPlaylistForSave(
                    pl.copy(
                        trackIds = pl.trackIds.filterNot { it == trackId },
                        cloudTracks = pl.cloudTracks.filterNot { it.id == trackId }
                    )
                )
            } else pl
        })
    }

    fun setPlaylistTracks(playlistId: String, trackIds: List<Long>) {
        persistPlaylists(_uiState.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                val keptSet = trackIds.toHashSet()
                val keptCloud = pl.cloudTracks.filter { it.id in keptSet || it.id !in libraryLookupById }
                enrichPlaylistForSave(pl.copy(trackIds = trackIds.distinct(), cloudTracks = keptCloud))
            } else pl
        })
    }

    // Подключение к транспорту плеера (на Android — PlayerTransport к PlaybackService)
    private fun connectToPlaybackService() {
        transportConnection = AppPlatform.current.connectPlaybackTransport(appContext) { connected ->
            val c = connected ?: return@connectPlaybackTransport
            if (transport != null) return@connectPlaybackTransport
            transport = c
            c.addListener(playerListener)
            if (c.mediaItemCount == 0) {
                c.repeatMode = toPlayerRepeatMode(_uiState.value.repeatMode)
                c.shuffleModeEnabled = _uiState.value.isShuffleEnabled
            } else syncUiWithActiveController(c)
            pendingPlayback?.let { (pl, idx, shuf) ->
                pendingPlayback = null
                startPlayback(c, pl, idx, shuf, keepWaveActive = _uiState.value.isWaveActive)
            }
        }
    }

    private fun syncUiWithActiveController(c: PlayerTransport) {
        clearPendingSeek()
        val track = resolveTrack(c.currentMediaItem, c.currentMediaItemIndex)
        val dur = c.duration.takeIf { it > 0 } ?: track?.durationMs ?: 0L
        val prevId = _uiState.value.currentTrack?.id
        val effectivePlaying = computeEffectiveIsPlaying(c)
        startTrackingNewTrack(track, dur, c.isPlaying)
        val cachedQuality = track?.let { if (audioQualityCache.containsKey(it.id)) audioQualityCache[it.id] else _uiState.value.audioQualityLabel }
        _uiState.update {
            it.copy(
                currentTrack = track ?: it.currentTrack, isPlaying = effectivePlaying,
                repeatMode = fromPlayerRepeatMode(c.repeatMode), isShuffleEnabled = c.shuffleModeEnabled,
                audioQualityLabel = if (track != null && track.id != prevId) cachedQuality else it.audioQualityLabel
            )
        }
        emitPlaybackSync((track ?: _uiState.value.currentTrack)?.id, c.currentPosition.coerceAtLeast(0L), dur, effectivePlaying, force = true, isHardJump = true)
        if (track != null && track.id != prevId) {
            loadLyricsForTrack(track, debounceMs = 0L)
            loadAudioQualityInfo(track, debounceMs = 0L)
        }
        rebuildPlaybackQueue(c)
    }

    private fun resolveQueuePositionFast(c: PlayerTransport): Int {
        val idx = c.currentMediaItemIndex
        val queue = _uiState.value.playbackQueue
        if (queue.getOrNull(idx)?.mediaItemIndex == idx) return idx
        val mapped = queuePosByMediaIndex[idx]
        if (mapped != null && mapped in _uiState.value.playbackQueue.indices &&
            _uiState.value.playbackQueue[mapped].mediaItemIndex == idx
        ) {
            return mapped
        }
        return -1
    }

    private fun syncCurrentQueuePositionFast(c: PlayerTransport) {
        if (isAwaitingTrackCommit(c)) return
        val pos = resolveQueuePositionFast(c)
        if (pos >= 0 && _uiState.value.currentQueuePosition != pos) {
            _uiState.update { it.copy(currentQueuePosition = pos) }
        }
    }

    private fun rebuildPlaybackQueue(c: PlayerTransport) {
        val count = c.mediaItemCount
        if (count <= 0) {
            queuePosByMediaIndex.clear()
            if (_uiState.value.playbackQueue.isNotEmpty() || _uiState.value.currentQueuePosition != -1) {
                _uiState.update { it.copy(playbackQueue = emptyList(), currentQueuePosition = -1) }
            }
            return
        }

        // При обычном порядке индекс ровно совпадает с позицией. При дозагрузке
        // оставляем уже созданные QueueEntry и не строим хеш-таблицу для каждого трека.
        if (!c.shuffleModeEnabled && currentPlaylist.size == count) {
            queuePosByMediaIndex.clear()
            val old = _uiState.value.playbackQueue
            val pos = c.currentMediaItemIndex.takeIf { it in 0 until count } ?: -1
            var shared = 0
            while (shared < minOf(count, old.size) && old[shared].mediaItemIndex == shared &&
                old[shared].track === currentPlaylist[shared]) shared++
            val entries = if (shared == count && old.size == count) old else List(count) { i ->
                if (i < shared) old[i] else QueueEntry(i, currentPlaylist[i])
            }
            _uiState.update { it.copy(playbackQueue = entries, currentQueuePosition = pos) }
            return
        }
        // Порядок воспроизведения (с учётом перемешивания) сообщает транспорт
        val orderedIndices = ArrayList<Int>(c.getPlaybackOrder().filter { it in 0 until count })
        if (orderedIndices.size != count) {
            orderedIndices.clear()
            for (i in 0 until count) orderedIndices.add(i)
        }

        val currentIdx = c.currentMediaItemIndex
        var activePos = -1
        val entries = ArrayList<QueueEntry>(orderedIndices.size)
        queuePosByMediaIndex.clear()

        val canUseDirectPlaylist = currentPlaylist.size == count
        for (idx in orderedIndices) {
            val resolved = if (canUseDirectPlaylist) {
                currentPlaylist[idx]
            } else {
                val id = c.getMediaItemAt(idx).mediaId.toLongOrNull()
                (if (id != null) playlistLookupById[id] ?: libraryLookupById[id] else null)
                    ?: currentPlaylist.getOrNull(idx)
            }
            if (resolved != null) {
                val pos = entries.size
                queuePosByMediaIndex[idx] = pos
                if (idx == currentIdx) activePos = pos
                entries.add(QueueEntry(idx, resolved))
            }
        }

        _uiState.update { it.copy(playbackQueue = entries, currentQueuePosition = activePos) }
    }

    fun playQueueItem(mediaItemIndex: Int) {
        waveStartJob?.cancel()
        val c = transport ?: return
        if (mediaItemIndex !in 0 until c.mediaItemCount) return
        clearPendingTrackCommit()
        clearPendingSeek()
        c.seekTo(mediaItemIndex, 0L)
        c.play()
    }

    /**
     * Мгновенно переключает UI (обложку, название, позицию в очереди, прогресс 0:00),
     * а команду в ExoPlayer склеивает в ~100 мс окно — при серии быстрых свайпов или кликов
     * декодер открывает только финальный трек, как в Oto Music.
     */
    private fun commitOptimisticQueueSwitch(
        targetQueuePos: Int,
        targetMediaIdx: Int,
        preservePlayState: Boolean,
        coalesceDelayMs: Long = 100L
    ) {
        waveStartJob?.cancel()
        val c = transport ?: return
        if (targetMediaIdx !in 0 until c.mediaItemCount) return
        val queue = _uiState.value.playbackQueue
        val targetTrack = queue.getOrNull(targetQueuePos)?.track
            ?: resolveTrack(null, targetMediaIdx)
            ?: return

        clearPendingSeek()
        recordEarlySkipIfNeeded()

        val effectivePlaying = if (preservePlayState) computeEffectiveIsPlaying(c) else true
        val cachedQuality = if (audioQualityCache.containsKey(targetTrack.id)) audioQualityCache[targetTrack.id] else null
        val trackSt = waveStats[targetTrack.id]
        val nowMs = System.currentTimeMillis()
        val isSameTrack = _uiState.value.currentTrack?.id == targetTrack.id

        lastOptimisticCommittedTrackId = targetTrack.id
        pendingCommitMediaIndex = targetMediaIdx
        pendingCommitExpiresAtMs = SystemClock.elapsedRealtime() + 1_100L
        ignorePollUntilRealtimeMs = SystemClock.elapsedRealtime() + 350L

        _uiState.update { st ->
            st.copy(
                currentTrack = targetTrack,
                isPlaying = effectivePlaying,
                currentQueuePosition = if (targetQueuePos in queue.indices) targetQueuePos else st.currentQueuePosition,
                lyrics = if (isSameTrack) st.lyrics else null,
                isLyricsLoading = false,
                audioQualityLabel = if (isSameTrack) st.audioQualityLabel else cachedQuality,
                currentTrackWaveLiked = trackSt?.liked == true,
                currentTrackWaveDownvoted = trackSt?.isCurrentlyDownvoted(nowMs) == true
            )
        }

        emitPlaybackSync(
            trackId = targetTrack.id,
            posMs = 0L,
            durationMs = targetTrack.durationMs,
            isPlaying = effectivePlaying,
            force = true,
            isHardJump = true
        )

        loadLyricsForTrack(targetTrack, debounceMs = 260L)
        loadAudioQualityInfo(targetTrack, debounceMs = 260L)
        if (_uiState.value.isYandexWaveActive && targetTrack.source == TrackSource.YANDEX_MUSIC) {
            maybeRefillYandexWave(c, currentIndexOverride = targetMediaIdx)
        }

        pendingTrackCommitJob?.cancel()
        pendingTrackCommitJob = viewModelScope.launch {
            if (coalesceDelayMs > 0L) delay(coalesceDelayMs)
            val controller = transport ?: return@launch
            if (targetMediaIdx !in 0 until controller.mediaItemCount) return@launch
            pendingCommitExpiresAtMs = SystemClock.elapsedRealtime() + 800L
            if (controller.currentMediaItemIndex != targetMediaIdx) {
                controller.seekTo(targetMediaIdx, 0L)
            } else {
                controller.seekTo(0L)
            }
            if (!preservePlayState && !controller.playWhenReady) {
                controller.play()
            }
        }
    }

    fun selectQueueItemPreservingPlayState(mediaItemIndex: Int) {
        val c = transport ?: return
        if (mediaItemIndex !in 0 until c.mediaItemCount) return
        val queue = _uiState.value.playbackQueue
        val targetQueuePos = if (queue.getOrNull(mediaItemIndex)?.mediaItemIndex == mediaItemIndex) mediaItemIndex
        else queuePosByMediaIndex[mediaItemIndex]
            ?.takeIf { it in queue.indices && queue[it].mediaItemIndex == mediaItemIndex }
            ?: queue.indexOfFirst { it.mediaItemIndex == mediaItemIndex }
        if (pendingCommitMediaIndex == mediaItemIndex) return
        if (pendingCommitMediaIndex == null && c.currentMediaItemIndex == mediaItemIndex) return
        commitOptimisticQueueSwitch(
            targetQueuePos = targetQueuePos,
            targetMediaIdx = mediaItemIndex,
            preservePlayState = true,
            coalesceDelayMs = 95L
        )
    }

    private fun resolveTrack(mediaItem: TransportItem?, index: Int): AudioTrack? {
        mediaItem?.mediaId?.toLongOrNull()?.let { id ->
            playlistLookupById[id]?.let { return it }
            libraryLookupById[id]?.let { return it }
        }
        return currentPlaylist.getOrNull(index)
    }

    private suspend fun prepareLibrary(loaded: List<AudioTrack>): List<UserPlaylist> {
        val lookup = withContext(Dispatchers.Default) { loaded.associateBy { it.id } }
        // Плейлисты могут измениться из облака или редактора во время сверки.
        while (true) {
            val playlists = _uiState.value.playlists
            val reconciled = withContext(Dispatchers.Default) { reconcilePlaylists(playlists, loaded) }
            if (playlists === _uiState.value.playlists) {
                libraryLookupById = lookup
                return reconciled
            }
        }
    }

    private var queuedLibraryReload: Job? = null

    /** Изменение папки во время первого скана не теряется и не блокирует команды клавиатуры. */
    fun onLibraryChanged() {
        if (queuedLibraryReload?.isActive == true) return
        queuedLibraryReload = viewModelScope.launch {
            uiState.first { !it.isLoading && !it.isRefreshing }
            loadLocalMusic()
        }
    }

    fun loadLocalMusic() {
        if (_uiState.value.isLoading || _uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val loaded = withContext(Dispatchers.IO) { AppPlatform.current.queryLocalAudioTracks(appContext) }
            val reconciledPlaylists = prepareLibrary(loaded)
            val playlistsChanged = reconciledPlaylists != _uiState.value.playlists
            _uiState.update { it.copy(tracks = loaded, playlists = reconciledPlaylists, isLoading = false, isRefreshing = false) }
            if (playlistsChanged) {
                viewModelScope.launch(Dispatchers.IO) { PlaylistStorage.savePlaylists(appContext, reconciledPlaylists) }
            }
            val pendingLikes = withContext(Dispatchers.IO) { AccountCloudSyncManager.loadPendingLikedSignatures(appContext) }
            if (pendingLikes.isNotEmpty()) {
                applyCloudLikedSignatures(pendingLikes, loaded)
            }
            refreshWaveAndStatsUi()
            startBackgroundAudioAnalysis(_uiState.value.tracks)
            transport?.let { if (it.mediaItemCount > 0) syncUiWithActiveController(it) }
        }
    }

    fun refreshLocalMusic(onCompleted: ((Int) -> Unit)? = null) {
        if (_uiState.value.isLoading || _uiState.value.isRefreshing) return
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            _uiState.update { it.copy(isRefreshing = true) }
            val loaded = withContext(Dispatchers.IO) { AppPlatform.current.refreshLocalAudioTracks(appContext) }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            if (elapsed < 420L) {
                delay(420L - elapsed)
            }
            val reconciledPlaylists = prepareLibrary(loaded)
            _uiState.update { it.copy(tracks = loaded, playlists = reconciledPlaylists, isRefreshing = false) }
            val pendingLikes = withContext(Dispatchers.IO) { AccountCloudSyncManager.loadPendingLikedSignatures(appContext) }
            if (pendingLikes.isNotEmpty()) {
                applyCloudLikedSignatures(pendingLikes, loaded)
            }
            refreshWaveAndStatsUi()
            startBackgroundAudioAnalysis(_uiState.value.tracks)
            transport?.let { if (it.mediaItemCount > 0) syncUiWithActiveController(it) }
            onCompleted?.invoke(loaded.size)
        }
    }


    private fun loadAudioQualityInfo(track: AudioTrack, debounceMs: Long = 160L) {
        audioInfoJob?.cancel()
        if (track.source == TrackSource.YANDEX_MUSIC) {
            val ymLabel = YandexMusicApi.getCachedQualityLabel(track.remoteTrackId) ?: "Яндекс Музыка • MP3"
            audioQualityCache[track.id] = ymLabel
            if (_uiState.value.audioQualityLabel != ymLabel) {
                _uiState.update { it.copy(audioQualityLabel = ymLabel) }
            }
            return
        }
        if (track.source == TrackSource.SOUNDCLOUD) {
            val scLabel = SoundCloudApi.getCachedQualityLabel(track.remoteTrackId) ?: "SoundCloud • MP3"
            audioQualityCache[track.id] = scLabel
            if (_uiState.value.audioQualityLabel != scLabel) {
                _uiState.update { it.copy(audioQualityLabel = scLabel) }
            }
            return
        }
        if (track.source == TrackSource.YOUTUBE_MUSIC) {
            val ytLabel = YouTubeMusicApi.getCachedQualityLabel(track.remoteTrackId) ?: "YouTube Music • AAC"
            audioQualityCache[track.id] = ytLabel
            if (_uiState.value.audioQualityLabel != ytLabel) {
                _uiState.update { it.copy(audioQualityLabel = ytLabel) }
            }
            return
        }
        if (audioQualityCache.containsKey(track.id)) {
            val cached = audioQualityCache[track.id]
            if (_uiState.value.audioQualityLabel != cached) {
                _uiState.update { it.copy(audioQualityLabel = cached) }
            }
            return
        }
        audioInfoJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            val info = withContext(Dispatchers.IO) { AppPlatform.current.probeAudioQualityLabel(appContext, track) }
            audioQualityCache[track.id] = info
            if (_uiState.value.currentTrack?.id == track.id) {
                _uiState.update { it.copy(audioQualityLabel = info) }
            }
        }
    }


    fun selectSortOption(option: TrackSortOption) {
        val cur = _uiState.value
        val defaultAsc = option == TrackSortOption.NAME ||
                option == TrackSortOption.ARTIST ||
                option == TrackSortOption.ALBUM
        val asc = if (cur.sortOption == option) !cur.sortAscending else defaultAsc
        sortPrefs.edit().putString("sort_option", option.name).putBoolean("sort_asc", asc).apply()
        _uiState.update { it.copy(sortOption = option, sortAscending = asc) }
    }

    fun selectAlbumSortOption(option: AlbumSortOption) {
        val cur = _uiState.value
        val defaultAsc = option == AlbumSortOption.NAME || option == AlbumSortOption.ARTIST
        val asc = if (cur.albumSortOption == option) !cur.albumSortAscending else defaultAsc
        sortPrefs.edit().putString("album_sort_option", option.name).putBoolean("album_sort_asc", asc).apply()
        _uiState.update { it.copy(albumSortOption = option, albumSortAscending = asc) }
    }

    fun toggleHideAlbumSingles() {
        val next = !_uiState.value.hideAlbumSingles
        sortPrefs.edit().putBoolean("hide_album_singles", next).apply()
        _uiState.update { it.copy(hideAlbumSingles = next) }
    }

    fun playTrack(track: AudioTrack, queue: List<AudioTrack>? = null) {
        val list = queue?.takeIf { it.isNotEmpty() } ?: _uiState.value.filteredTracks.ifEmpty { _uiState.value.tracks }
        val idx = list.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _uiState.update { it.copy(isWaveActive = false) }
        transport?.let { startPlayback(it, list, idx, null, keepWaveActive = false) } ?: run { pendingPlayback = Triple(list, idx, null) }
    }

    fun playRandomMusic(queue: List<AudioTrack>? = null) {
        val list = queue?.takeIf { it.isNotEmpty() } ?: _uiState.value.filteredTracks.ifEmpty { _uiState.value.tracks }
        if (list.isEmpty()) return
        val curId = _uiState.value.currentTrack?.id
        val idx = list.indices.filter { list[it].id != curId }.ifEmpty { list.indices.toList() }.random()
        _uiState.update { it.copy(isWaveActive = false) }
        transport?.let { startPlayback(it, list, idx, true, keepWaveActive = false) } ?: run { pendingPlayback = Triple(list, idx, true) }
    }

    private fun startPlayback(
        c: PlayerTransport,
        playlist: List<AudioTrack>,
        startIndex: Int,
        forceShuffle: Boolean?,
        keepWaveActive: Boolean,
        keepYandexWaveActive: Boolean = false
    ) {
        clearPendingSeek()
        finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = false)
        val safeIdx = startIndex.coerceIn(0, playlist.lastIndex)
        val track = playlist[safeIdx]
        clearPendingTrackCommit()
        yandexWaveRefillJob?.cancel()
        localWaveRefillJob?.cancel()
        waveStartJob?.cancel()
        currentPlaylist = ArrayList(playlist)
        playlistLookupById = playlist.associateByTo(HashMap()) { it.id }
        if (forceShuffle != null) {
            c.shuffleModeEnabled = forceShuffle
            playbackPrefs.edit().putBoolean("shuffle_enabled", forceShuffle).apply()
        }
        val effectiveRepeat = if ((keepWaveActive || keepYandexWaveActive) && _uiState.value.repeatMode == RepeatMode.ALL) {
            PlayerTransport.REPEAT_MODE_OFF
        } else {
            toPlayerRepeatMode(_uiState.value.repeatMode)
        }
        c.repeatMode = effectiveRepeat
        c.setMediaItems(playlist.map { it.toTransportItem() }, safeIdx, 0L)
        c.prepare(); c.play()
        ignorePollUntilRealtimeMs = SystemClock.elapsedRealtime() + 350L
        startTrackingNewTrack(track, track.durationMs, c.isPlaying, forceReset = true)
        val cachedQuality = if (audioQualityCache.containsKey(track.id)) audioQualityCache[track.id] else null
        val trackSt = waveStats[track.id]
        val nowMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                currentTrack = track,
                isPlaying = true,
                isShuffleEnabled = forceShuffle ?: c.shuffleModeEnabled,
                isWaveActive = keepWaveActive,
                isYandexWaveActive = keepYandexWaveActive,
                lyrics = null,
                isLyricsLoading = false,
                audioQualityLabel = cachedQuality,
                currentTrackWaveLiked = trackSt?.liked == true,
                currentTrackWaveDownvoted = trackSt?.isCurrentlyDownvoted(nowMs) == true
            )
        }
        emitPlaybackSync(track.id, 0L, track.durationMs, true, force = true, isHardJump = true)
        loadLyricsForTrack(track, debounceMs = 120L)
        loadAudioQualityInfo(track, debounceMs = 120L)
        rebuildPlaybackQueue(c)
        if (keepYandexWaveActive) {
            maybeRefillYandexWave(c, currentIndexOverride = safeIdx)
        }
    }

    fun cycleRepeatMode() {
        val next = when (_uiState.value.repeatMode) { RepeatMode.OFF -> RepeatMode.ALL; RepeatMode.ALL -> RepeatMode.ONE; RepeatMode.ONE -> RepeatMode.OFF }
        playbackPrefs.edit().putString("repeat_mode", next.name).apply()
        transport?.repeatMode = toPlayerRepeatMode(next)
        _uiState.update { it.copy(repeatMode = next) }
    }

    fun toggleShuffle() {
        val next = !_uiState.value.isShuffleEnabled
        playbackPrefs.edit().putBoolean("shuffle_enabled", next).apply()
        transport?.shuffleModeEnabled = next
        _uiState.update { it.copy(isShuffleEnabled = next) }
    }

    private fun toPlayerRepeatMode(m: RepeatMode) = when (m) { RepeatMode.OFF -> PlayerTransport.REPEAT_MODE_OFF; RepeatMode.ALL -> PlayerTransport.REPEAT_MODE_ALL; RepeatMode.ONE -> PlayerTransport.REPEAT_MODE_ONE }
    private fun fromPlayerRepeatMode(m: Int) = when (m) { PlayerTransport.REPEAT_MODE_ALL -> RepeatMode.ALL; PlayerTransport.REPEAT_MODE_ONE -> RepeatMode.ONE; else -> RepeatMode.OFF }

    private fun loadLyricsForTrack(track: AudioTrack, debounceMs: Long = 160L) {
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            if (_uiState.value.currentTrack?.id != track.id) return@launch
            _uiState.update { it.copy(isLyricsLoading = true) }
            val loaded = withContext(Dispatchers.IO) {
                val localCustom = LyricsStorage.loadLyricsForTrack(appContext, track)
                if (localCustom != null) {
                    localCustom
                } else if (track.source == TrackSource.YANDEX_MUSIC && !track.remoteTrackId.isNullOrBlank()) {
                    YandexMusicManager.fetchLyricsLrc(track.remoteTrackId)
                } else if (track.source == TrackSource.YOUTUBE_MUSIC && !track.remoteTrackId.isNullOrBlank()) {
                    YouTubeMusicManager.fetchLyrics(track.remoteTrackId)
                } else {
                    null
                }
            }
            if (_uiState.value.currentTrack?.id == track.id) {
                _uiState.update { it.copy(lyrics = loaded, isLyricsLoading = false) }
            }
        }
    }

    /** Перемотка на [deltaMs] относительно текущей позиции (клавиши ←/→). */
    fun seekBy(deltaMs: Long) {
        val c = transport ?: return
        seekTo((c.currentPosition + deltaMs).coerceAtLeast(0L))
    }

    fun importLyricsFile(uri: Uri) {
        val track = _uiState.value.currentTrack ?: return
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) { LyricsStorage.readTextFromUri(appContext, uri) }
            if (!content.isNullOrBlank()) {
                withContext(Dispatchers.IO) { LyricsStorage.saveCustomLyrics(appContext, track.id, content) }
                _uiState.update { it.copy(lyrics = LrcParser.parse(content, "Импортированный .lrc")) }
            }
        }
    }

    /** Адреса извне (перетаскивание, команда системы «открыть адрес»): файлы и папки — с метаданными, играются как очередь. */
    fun playExternalUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _uiState.update { it.copy(isWaveActive = false) }
        val tracks = AppPlatform.current.externalTracks(appContext, uris)
        if (tracks.isEmpty()) return
        transport?.let { startPlayback(it, tracks, 0, null, keepWaveActive = false) }
            ?: run { pendingPlayback = Triple(tracks, 0, null) }
    }

    /** .lrc-файлы, перетащенные на окно: текст подставляется к текущему треку. */
    fun importLyricsFiles(uris: List<Uri>) {
        if (_uiState.value.currentTrack == null) return
        uris.filter { it.toString().substringAfterLast('/').endsWith(".lrc", ignoreCase = true) }
            .forEach { importLyricsFile(it) }
    }

    fun setLyricsFolder(treeUri: Uri) {
        val app: Context = appContext
        runCatching { app.contentResolver.takePersistableUriPermission(treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        LyricsStorage.saveLyricsFolderUri(app, treeUri)
        _uiState.update { it.copy(hasLyricsFolder = true) }
        _uiState.value.currentTrack?.let { loadLyricsForTrack(it, debounceMs = 0L) }
    }

    fun saveManualLyrics(rawText: String) {
        val track = _uiState.value.currentTrack ?: return
        viewModelScope.launch {
            if (rawText.isBlank()) {
                withContext(Dispatchers.IO) { LyricsStorage.deleteCustomLyrics(appContext, track.id) }
                loadLyricsForTrack(track, debounceMs = 0L)
            } else {
                withContext(Dispatchers.IO) { LyricsStorage.saveCustomLyrics(appContext, track.id, rawText) }
                _uiState.update { it.copy(lyrics = LrcParser.parse(rawText, "Сохранённый текст")) }
            }
        }
    }

    fun togglePlayPause() {
        waveStartJob?.cancel()
        val c = transport ?: return
        if (c.mediaItemCount == 0) {
            val state = _uiState.value
            val resumeQueue = state.playbackQueue.map { it.track }.ifEmpty { currentPlaylist }.takeIf { it.isNotEmpty() }
            val resumeTrack = state.currentTrack
                ?: resumeQueue?.firstOrNull()
                ?: state.filteredTracks.firstOrNull()
            resumeTrack?.let { playTrack(it, resumeQueue) }
            return
        }
        if (c.isPlaying) c.pause() else c.play()
    }

    fun skipNext() {
        val c = transport ?: return
        val queue = _uiState.value.playbackQueue
        val curPos = _uiState.value.currentQueuePosition
        if (queue.size > 1 && curPos in queue.indices) {
            if (curPos + 1 < queue.size) {
                val nextPos = curPos + 1
                commitOptimisticQueueSwitch(
                    targetQueuePos = nextPos,
                    targetMediaIdx = queue[nextPos].mediaItemIndex,
                    preservePlayState = true,
                    coalesceDelayMs = 100L
                )
                return
            } else if (_uiState.value.isYandexWaveActive || _uiState.value.isWaveActive) {
                val job = if (_uiState.value.isYandexWaveActive) {
                    maybeRefillYandexWave(c, currentIndexOverride = curPos)
                    yandexWaveRefillJob
                } else {
                    maybeRefillEndlessWave(c)
                    localWaveRefillJob
                }
                if (job != null && job.isActive) {
                    viewModelScope.launch {
                        job.join()
                        if (job.isCancelled || _uiState.value.currentQueuePosition != curPos) return@launch
                        val updatedQueue = _uiState.value.playbackQueue
                        if (curPos + 1 < updatedQueue.size) {
                            commitOptimisticQueueSwitch(
                                targetQueuePos = curPos + 1,
                                targetMediaIdx = updatedQueue[curPos + 1].mediaItemIndex,
                                preservePlayState = true,
                                coalesceDelayMs = 40L
                            )
                        }
                    }
                    return
                }
            }
            val nextPos = 0
            commitOptimisticQueueSwitch(
                targetQueuePos = nextPos,
                targetMediaIdx = queue[nextPos].mediaItemIndex,
                preservePlayState = true,
                coalesceDelayMs = 100L
            )
            return
        }
        clearPendingTrackCommit()
        clearPendingSeek()
        recordEarlySkipIfNeeded()
        if (c.hasNextMediaItem()) c.seekToNextMediaItem() else if (c.mediaItemCount > 0) c.seekTo(0, 0L)
    }

    fun skipPrevious() {
        val c = transport ?: return
        val inBurst = pendingTrackCommitJob?.isActive == true
        if (!inBurst && c.currentPosition > 3000L) {
            val dur = trackedDurationMs.takeIf { it > 0L } ?: _uiState.value.currentTrack?.durationMs ?: 0L
            if (dur > 0L && currentAccumulatedListenMs() >= (dur * 0.25).toLong()) {
                finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = true)
                startTrackingNewTrack(_uiState.value.currentTrack, dur, c.isPlaying, forceReset = true)
            }
            seekTo(0L)
        } else {
            val queue = _uiState.value.playbackQueue
            val curPos = _uiState.value.currentQueuePosition
            if (queue.size > 1 && curPos in queue.indices) {
                val prevPos = if (curPos > 0) curPos - 1 else queue.lastIndex
                commitOptimisticQueueSwitch(
                    targetQueuePos = prevPos,
                    targetMediaIdx = queue[prevPos].mediaItemIndex,
                    preservePlayState = true,
                    coalesceDelayMs = 100L
                )
                return
            }
            clearPendingTrackCommit()
            clearPendingSeek()
            finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = false)
            if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
            else if (c.mediaItemCount > 0) c.seekTo(c.mediaItemCount - 1, 0L)
        }
    }

    fun skipPreviousImmediate() {
        val c = transport ?: return
        val queue = _uiState.value.playbackQueue
        val curPos = _uiState.value.currentQueuePosition
        if (queue.size > 1 && curPos in queue.indices) {
            val prevPos = if (curPos > 0) curPos - 1 else queue.lastIndex
            commitOptimisticQueueSwitch(
                targetQueuePos = prevPos,
                targetMediaIdx = queue[prevPos].mediaItemIndex,
                preservePlayState = true,
                coalesceDelayMs = 100L
            )
            return
        }
        clearPendingTrackCommit()
        clearPendingSeek()
        if (c.hasPreviousMediaItem()) c.seekToPreviousMediaItem()
        else if (c.mediaItemCount > 0) c.seekTo(c.mediaItemCount - 1, 0L)
    }

    fun seekTo(positionMs: Long) {
        val cur = _playbackSync.value
        val trackId = cur.trackId ?: _uiState.value.currentTrack?.id
        val duration = cur.durationMs.takeIf { it > 0L } ?: _uiState.value.currentTrack?.durationMs ?: 0L
        val safePos = positionMs.coerceIn(0L, duration.takeIf { it > 0L } ?: Long.MAX_VALUE)
        val now = SystemClock.elapsedRealtime()
        val projectedOld = if (cur.isPlaying) {
            cur.anchorPositionMs + (now - cur.anchorRealtimeMs).coerceAtLeast(0L)
        } else cur.anchorPositionMs

        pendingSeekTrackId = trackId
        pendingSeekOldPosMs = projectedOld.coerceAtLeast(0L)
        pendingSeekTargetMs = safePos
        pendingSeekStartedAtMs = now
        pendingSeekUntilRealtimeMs = now + 1_800L
        ignorePollUntilRealtimeMs = now + 650L

        emitPlaybackSync(
            trackId = trackId,
            posMs = safePos,
            durationMs = duration,
            isPlaying = _uiState.value.isPlaying,
            force = true,
            isHardJump = true
        )

        val pendingIdx = pendingCommitMediaIndex
        if (pendingIdx != null && pendingTrackCommitJob?.isActive == true) {
            pendingTrackCommitJob?.cancel()
            pendingTrackCommitJob = null
            pendingCommitExpiresAtMs = now + 800L
        }

        isDispatchingLocalSeek = true
        try {
            val c = transport
            if (c != null && pendingIdx != null && pendingIdx in 0 until c.mediaItemCount && c.currentMediaItemIndex != pendingIdx) {
                c.seekTo(pendingIdx, safePos)
            } else {
                c?.seekTo(safePos)
            }
        } finally {
            isDispatchingLocalSeek = false
        }
    }

    private var sleepTimerJob: Job? = null

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        if (minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = null, sleepTimerEndOfTrack = false) }
            return
        }
        val totalMs = minutes * 60_000L
        val endAt = SystemClock.elapsedRealtime() + totalMs
        _uiState.update { it.copy(sleepTimerRemainingMs = totalMs, sleepTimerEndOfTrack = false) }
        sleepTimerJob = viewModelScope.launch {
            while (true) {
                val rem = endAt - SystemClock.elapsedRealtime()
                if (rem <= 0L) {
                    _uiState.update { it.copy(sleepTimerRemainingMs = null, sleepTimerEndOfTrack = false) }
                    transport?.pause()
                    break
                }
                _uiState.update { it.copy(sleepTimerRemainingMs = rem) }
                delay(1000L)
            }
        }
    }

    fun setSleepTimerEndOfTrack() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _uiState.update { it.copy(sleepTimerRemainingMs = null, sleepTimerEndOfTrack = true) }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _uiState.update { it.copy(sleepTimerRemainingMs = null, sleepTimerEndOfTrack = false) }
    }

    fun onSearchQueryChange(query: String) = _uiState.update { it.copy(searchQuery = query) }
    fun selectTheme(theme: AppTheme) { viewModelScope.launch { ThemeStorage.saveTheme(appContext, theme) } }
    fun setVividTheme(enabled: Boolean) { viewModelScope.launch { ThemeStorage.saveVividTheme(appContext, enabled) } }
    fun setAmoledBlack(enabled: Boolean) { viewModelScope.launch { ThemeStorage.saveAmoledBlack(appContext, enabled) } }
    fun setBackgroundCoverEnabled(enabled: Boolean) { viewModelScope.launch { ThemeStorage.saveBackgroundCoverEnabled(appContext, enabled) } }
    fun selectCoverStyle(style: CoverStyle) { viewModelScope.launch { ThemeStorage.saveCoverStyle(appContext, style) } }
    fun selectControlsLayout(layout: ControlsLayout) { viewModelScope.launch { ThemeStorage.saveControlsLayout(appContext, layout) } }
    fun selectCoverSwipeDirection(direction: CoverSwipeDirection) { viewModelScope.launch { ThemeStorage.saveCoverSwipeDirection(appContext, direction) } }
    fun selectAlbumViewStyle(style: AlbumViewStyle) { viewModelScope.launch { ThemeStorage.saveAlbumViewStyle(appContext, style) } }
    fun selectTrackViewStyle(style: TrackViewStyle) { viewModelScope.launch { ThemeStorage.saveTrackViewStyle(appContext, style) } }
    fun selectGameTheme(theme: GameTheme) { viewModelScope.launch { ThemeStorage.saveGameTheme(appContext, theme) } }
    fun selectGameSecondaryTheme(theme: AppTheme) { viewModelScope.launch { ThemeStorage.saveGameSecondaryTheme(appContext, theme) } }

    override fun onCleared() {
        finalizeCurrentTrackTracking(wasManualSkip = false, wasRepeated = false)
        val hasPendingPersist = profilesLoaded.isCompleted && (trackedEventFlushed || statsPersistJob?.isActive == true)
        statsPersistJob?.cancel()
        statsRefreshJob?.cancel()
        pendingTrackCommitJob?.cancel()
        sleepTimerJob?.cancel()
        if (hasPendingPersist) {
            val app: Context = appContext
            val statsSnap = HashMap(waveStats)
            val eventsSnap = ArrayList(listeningEvents)
            val transSnap = HashMap(waveTransitions)
            Thread {
                runCatching {
                    WaveStatsStorage.saveStats(app, statsSnap)
                    WaveStatsStorage.saveEvents(app, eventsSnap)
                    WaveStatsStorage.saveTransitions(app, transSnap)
                }
            }.start()
        }
        AccountCloudSyncManager.localTracksProvider = null
        AccountCloudSyncManager.localLikedTrackIdsProvider = null
        AccountCloudSyncManager.onCloudPlaylistsAndLikesApplied = null
        audioAnalysisJob?.cancel()
        super.onCleared()
        transport?.removeListener(playerListener)
        transport?.restoreWaveHistory()
        runCatching { transportConnection?.close() }
        transport = null; transportConnection = null
    }
}