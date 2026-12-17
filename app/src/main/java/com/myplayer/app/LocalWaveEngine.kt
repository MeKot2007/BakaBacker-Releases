package com.myplayer.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlinx.coroutines.isActive
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ==================== Настройки и режимы «Моей волны» ====================

enum class WaveMode(val title: String, val shortHint: String, val description: String) {
    MIX(
        title = "Для тебя",
        shortHint = "Подстраивается под твой вкус",
        description = "Умный баланс любимых песен, близких артистов, жанров, времени суток и переходов"
    ),
    FAVORITES(
        title = "Любимое",
        shortHint = "Хиты, которые ты дослушиваешь",
        description = "Упор на лайки, плейлисты и треки с высоким процентом дослушивания"
    ),
    DISCOVERY(
        title = "Забытое",
        shortHint = "Давно не звучавшие треки",
        description = "Вытаскивает из медиатеки песни, которые давно не звучали или ещё не слушались"
    ),
    RECENT(
        title = "Новинки",
        shortHint = "Недавно добавленная музыка",
        description = "Приоритет самым свежим трекам, недавно появившимся на устройстве"
    ),
    SIMILAR(
        title = "Как текущий",
        shortHint = "В духе играющей песни",
        description = "Подбирает похожие по исполнителю, жанру, энергии, темпу (BPM) и альбому"
    )
}

enum class WaveCharacter(val title: String) {
    FAMILIAR("Знакомое"),
    BALANCED("Баланс"),
    DISCOVERY("Открытия")
}

enum class WaveEnergyFilter(val title: String) {
    ANY("Любая"),
    CALM("Спокойнее"),
    MEDIUM("Умеренно"),
    ENERGETIC("Бодрее")
}

enum class WaveRepeatGuard(val title: String) {
    SOFT("Мягкий"),
    NORMAL("Обычный"),
    STRICT("Строгий")
}

data class WaveSettings(
    val mode: WaveMode = WaveMode.MIX,
    val character: WaveCharacter = WaveCharacter.BALANCED,
    val energyFilter: WaveEnergyFilter = WaveEnergyFilter.ANY,
    val repeatGuard: WaveRepeatGuard = WaveRepeatGuard.NORMAL,
    val excludedFolders: Set<String> = emptySet(),
    val onlyPlaylistIds: Set<String> = emptySet()
) {
    val hasCustomFilters: Boolean
        get() = character != WaveCharacter.BALANCED ||
                energyFilter != WaveEnergyFilter.ANY ||
                repeatGuard != WaveRepeatGuard.NORMAL ||
                excludedFolders.isNotEmpty() ||
                onlyPlaylistIds.isNotEmpty()
}

// ==================== Модели поведения, DSP-анализа и статистики ====================

const val DOWNVOTE_RECOVERY_DAYS = 14.0
private const val DOWNVOTE_RECOVERY_MS = (DOWNVOTE_RECOVERY_DAYS * 86_400_000.0).toLong()

data class TrackTasteStats(
    val playCount: Int = 0,
    val fullListenCount: Int = 0,
    val skipCount: Int = 0,
    val repeatCount: Int = 0,
    val totalListenedMs: Long = 0L,
    val completionSum: Float = 0f,
    val completionSamples: Int = 0,
    val lastPlayedAt: Long = 0L,
    val liked: Boolean = false,
    val downvotedAt: Long = 0L,
    val timeSlotPlays: List<Int> = List(6) { 0 }
) {
    val avgCompletion: Float
        get() = if (completionSamples > 0) (completionSum / completionSamples).coerceIn(0f, 1f) else 0f

    fun isCurrentlyDownvoted(nowMs: Long = System.currentTimeMillis()): Boolean =
        downvotedAt > 0L && (nowMs - downvotedAt) < DOWNVOTE_RECOVERY_MS

    /**
     * Плавное восстановление веса пониженного трека за 14 дней:
     * сразу после нажатия «Реже» = 0.06, через 7 дней ≈ 0.41, через 14 дней = 1.0.
     */
    fun downvoteWeightFactor(nowMs: Long = System.currentTimeMillis()): Double {
        if (downvotedAt <= 0L) return 1.0
        val elapsedMs = (nowMs - downvotedAt).coerceAtLeast(0L)
        if (elapsedMs >= DOWNVOTE_RECOVERY_MS) return 1.0
        val progress = elapsedMs.toDouble() / DOWNVOTE_RECOVERY_MS.toDouble()
        return (0.06 + 0.94 * progress.pow(1.35)).coerceIn(0.06, 1.0)
    }

    fun downvoteRecoveryPercent(nowMs: Long = System.currentTimeMillis()): Int {
        if (downvotedAt <= 0L) return 100
        val elapsedMs = (nowMs - downvotedAt).coerceAtLeast(0L)
        return ((elapsedMs.toDouble() / DOWNVOTE_RECOVERY_MS.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    }
}

data class TrackAudioProfile(
    val trackId: Long,
    val dateAdded: Long,
    val genre: String? = null,
    val year: Int = 0,
    val energy: Float = -1f, // 0..1 после DSP-анализа, -1 если ещё не анализировался
    val bpm: Int = 0
)

data class ListeningEvent(
    val trackId: Long,
    val timestampMs: Long,
    val listenedMs: Long,
    val durationMs: Long,
    val completed: Boolean,
    val skipped: Boolean,
    val artist: String,
    val album: String
)

enum class StatsPeriod(val title: String, val subtitle: String) {
    WEEK("Неделя", "За 7 дней"),
    MONTH("Месяц", "В этом месяце"),
    ALL_TIME("Всё время", "За всё время")
}

data class TopTrackStat(
    val track: AudioTrack,
    val plays: Int,
    val listenedMs: Long
)

data class TopAlbumStat(
    val albumKey: String,
    val name: String,
    val coverUri: Uri,
    val plays: Int,
    val listenedMs: Long
)

data class GenreStat(
    val genre: String,
    val plays: Int,
    val ratioToMax: Float
)

data class TopArtistStat(
    val name: String,
    val plays: Int,
    val coverUri: Uri?
)

data class ListeningStatsSnapshot(
    val period: StatsPeriod = StatsPeriod.MONTH,
    val totalListenedMs: Long = 0L,
    val uniqueTracks: Int = 0,
    val uniqueArtists: Int = 0,
    val uniqueAlbums: Int = 0,
    val streakDays: Int = 0,
    val topArtist: TopArtistStat? = null,
    val sessionsCount: Int = 0,
    val avgSessionMs: Long = 0L,
    val longestSessionMs: Long = 0L,
    val heatmap: List<List<Float>> = List(7) { List(6) { 0f } },
    val topTracks: List<TopTrackStat> = emptyList(),
    val topAlbums: List<TopAlbumStat> = emptyList(),
    val topGenres: List<GenreStat> = emptyList()
) {
    val hasData: Boolean
        get() = totalListenedMs > 0L || topTracks.isNotEmpty()

    companion object {
        val EMPTY = ListeningStatsSnapshot()
    }
}

data class DownvotedTrackInfo(
    val track: AudioTrack,
    val recoveryPercent: Int,
    val daysRemaining: Int
)

data class TasteProfileSnapshot(
    val studiedTracksCount: Int = 0,
    val totalPlays: Int = 0,
    val avgCompletionPercent: Int = 0,
    val favoriteTimeSlotLabel: String? = null,
    val topArtists: List<TopArtistStat> = emptyList(),
    val topGenres: List<GenreStat> = emptyList(),
    val likedTracks: List<AudioTrack> = emptyList(),
    val downvotedTracks: List<DownvotedTrackInfo> = emptyList()
) {
    companion object {
        val EMPTY = TasteProfileSnapshot()
    }
}

// ==================== Хранилище (настройки, поведение, события, переходы, DSP-профили) ====================

object WaveStatsStorage {
    private const val PREFS_NAME = "baka_backer_wave_prefs"
    private const val KEY_WAVE_MODE = "wave_mode"
    private const val KEY_WAVE_CHARACTER = "wave_character"
    private const val KEY_WAVE_ENERGY = "wave_energy"
    private const val KEY_WAVE_REPEAT_GUARD = "wave_repeat_guard"
    private const val KEY_EXCLUDED_FOLDERS = "wave_excluded_folders"
    private const val KEY_ONLY_PLAYLISTS = "wave_only_playlists"

    private const val STATS_FILE = "wave_taste_stats.json"
    private const val EVENTS_FILE = "wave_listening_events.json"
    private const val PROFILES_FILE = "wave_audio_profiles.json"
    private const val TRANSITIONS_FILE = "wave_transitions.json"
    private const val MAX_STORED_EVENTS = 8000
    private const val MAX_STORED_TRANSITIONS = 1200

    fun loadSettings(context: Context): WaveSettings {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = WaveMode.entries.firstOrNull { it.name == prefs.getString(KEY_WAVE_MODE, null) } ?: WaveMode.MIX
        val character = WaveCharacter.entries.firstOrNull { it.name == prefs.getString(KEY_WAVE_CHARACTER, null) } ?: WaveCharacter.BALANCED
        val energy = WaveEnergyFilter.entries.firstOrNull { it.name == prefs.getString(KEY_WAVE_ENERGY, null) } ?: WaveEnergyFilter.ANY
        val repeatGuard = WaveRepeatGuard.entries.firstOrNull { it.name == prefs.getString(KEY_WAVE_REPEAT_GUARD, null) } ?: WaveRepeatGuard.NORMAL
        val excludedFolders = prefs.getStringSet(KEY_EXCLUDED_FOLDERS, emptySet())?.toSet() ?: emptySet()
        val onlyPlaylists = prefs.getStringSet(KEY_ONLY_PLAYLISTS, emptySet())?.toSet() ?: emptySet()
        return WaveSettings(
            mode = mode,
            character = character,
            energyFilter = energy,
            repeatGuard = repeatGuard,
            excludedFolders = excludedFolders,
            onlyPlaylistIds = onlyPlaylists
        )
    }

    fun saveSettings(context: Context, settings: WaveSettings) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_WAVE_MODE, settings.mode.name)
            .putString(KEY_WAVE_CHARACTER, settings.character.name)
            .putString(KEY_WAVE_ENERGY, settings.energyFilter.name)
            .putString(KEY_WAVE_REPEAT_GUARD, settings.repeatGuard.name)
            .putStringSet(KEY_EXCLUDED_FOLDERS, settings.excludedFolders)
            .putStringSet(KEY_ONLY_PLAYLISTS, settings.onlyPlaylistIds)
            .apply()
    }

    fun loadStats(context: Context): MutableMap<Long, TrackTasteStats> {
        val file = File(context.applicationContext.filesDir, STATS_FILE)
        val result = HashMap<Long, TrackTasteStats>()
        if (!file.exists()) return result

        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toLongOrNull() ?: continue
                val obj = root.optJSONObject(key) ?: continue
                val slotsArr = obj.optJSONArray("sl")
                val slots = List(6) { idx -> slotsArr?.optInt(idx, 0)?.coerceAtLeast(0) ?: 0 }
                result[id] = TrackTasteStats(
                    playCount = obj.optInt("p", 0).coerceAtLeast(0),
                    fullListenCount = obj.optInt("f", 0).coerceAtLeast(0),
                    skipCount = obj.optInt("s", 0).coerceAtLeast(0),
                    repeatCount = obj.optInt("r", 0).coerceAtLeast(0),
                    totalListenedMs = obj.optLong("ms", 0L).coerceAtLeast(0L),
                    completionSum = obj.optDouble("cs", 0.0).toFloat().coerceAtLeast(0f),
                    completionSamples = obj.optInt("cc", 0).coerceAtLeast(0),
                    lastPlayedAt = obj.optLong("t", 0L).coerceAtLeast(0L),
                    liked = obj.optBoolean("lk", false),
                    downvotedAt = obj.optLong("dv", 0L).coerceAtLeast(0L),
                    timeSlotPlays = slots
                )
            }
        }
        return result
    }

    fun saveStats(context: Context, stats: Map<Long, TrackTasteStats>) {
        runCatching {
            val root = JSONObject()
            for ((id, st) in stats) {
                if (st.playCount == 0 && st.skipCount == 0 && st.totalListenedMs == 0L && !st.liked && st.downvotedAt == 0L) continue
                root.put(
                    id.toString(),
                    JSONObject().apply {
                        put("p", st.playCount)
                        put("f", st.fullListenCount)
                        put("s", st.skipCount)
                        put("r", st.repeatCount)
                        put("ms", st.totalListenedMs)
                        put("cs", st.completionSum.toDouble())
                        put("cc", st.completionSamples)
                        put("t", st.lastPlayedAt)
                        put("lk", st.liked)
                        put("dv", st.downvotedAt)
                        put("sl", JSONArray().apply { st.timeSlotPlays.forEach { put(it) } })
                    }
                )
            }
            File(context.applicationContext.filesDir, STATS_FILE)
                .writeText(root.toString(), Charsets.UTF_8)
        }
    }

    fun loadEvents(context: Context): MutableList<ListeningEvent> {
        val file = File(context.applicationContext.filesDir, EVENTS_FILE)
        val out = ArrayList<ListeningEvent>(256)
        if (!file.exists()) return out
        runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val trackId = o.optLong("id", -1L)
                val ts = o.optLong("ts", 0L)
                val ms = o.optLong("ms", 0L)
                if (trackId < 0L || ts <= 0L || ms <= 0L) continue
                out.add(
                    ListeningEvent(
                        trackId = trackId,
                        timestampMs = ts,
                        listenedMs = ms,
                        durationMs = o.optLong("dur", 0L),
                        completed = o.optBoolean("c", false),
                        skipped = o.optBoolean("sk", false),
                        artist = o.optString("ar", ""),
                        album = o.optString("al", "")
                    )
                )
            }
        }
        return out
    }

    fun saveEvents(context: Context, events: List<ListeningEvent>) {
        runCatching {
            val trimmed = if (events.size > MAX_STORED_EVENTS) events.takeLast(MAX_STORED_EVENTS) else events
            val arr = JSONArray()
            for (ev in trimmed) {
                arr.put(
                    JSONObject().apply {
                        put("id", ev.trackId)
                        put("ts", ev.timestampMs)
                        put("ms", ev.listenedMs)
                        put("dur", ev.durationMs)
                        put("c", ev.completed)
                        put("sk", ev.skipped)
                        put("ar", ev.artist)
                        put("al", ev.album)
                    }
                )
            }
            File(context.applicationContext.filesDir, EVENTS_FILE)
                .writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    fun loadTransitions(context: Context): MutableMap<String, Int> {
        val file = File(context.applicationContext.filesDir, TRANSITIONS_FILE)
        val out = HashMap<String, Int>(256)
        if (!file.exists()) return out
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = root.optInt(k, 0)
                if (v > 0) out[k] = v
            }
        }
        return out
    }

    fun saveTransitions(context: Context, transitions: Map<String, Int>) {
        runCatching {
            val trimmed = if (transitions.size > MAX_STORED_TRANSITIONS) {
                transitions.entries.sortedByDescending { it.value }.take(MAX_STORED_TRANSITIONS)
            } else {
                transitions.entries.toList()
            }
            val root = JSONObject()
            for ((k, v) in trimmed) {
                if (v > 0) root.put(k, v)
            }
            File(context.applicationContext.filesDir, TRANSITIONS_FILE)
                .writeText(root.toString(), Charsets.UTF_8)
        }
    }

    fun loadAudioProfiles(context: Context): MutableMap<Long, TrackAudioProfile> {
        val file = File(context.applicationContext.filesDir, PROFILES_FILE)
        val out = HashMap<Long, TrackAudioProfile>(256)
        if (!file.exists()) return out
        runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val id = k.toLongOrNull() ?: continue
                val o = root.optJSONObject(k) ?: continue
                out[id] = TrackAudioProfile(
                    trackId = id,
                    dateAdded = o.optLong("da", 0L),
                    genre = o.optString("g", "").takeIf { it.isNotBlank() },
                    year = o.optInt("y", 0),
                    energy = o.optDouble("e", -1.0).toFloat(),
                    bpm = o.optInt("b", 0)
                )
            }
        }
        return out
    }

    fun saveAudioProfiles(context: Context, profiles: Map<Long, TrackAudioProfile>) {
        runCatching {
            val root = JSONObject()
            for ((id, p) in profiles) {
                root.put(
                    id.toString(),
                    JSONObject().apply {
                        put("da", p.dateAdded)
                        if (!p.genre.isNullOrBlank()) put("g", p.genre)
                        put("y", p.year)
                        put("e", p.energy.toDouble())
                        put("b", p.bpm)
                    }
                )
            }
            File(context.applicationContext.filesDir, PROFILES_FILE)
                .writeText(root.toString(), Charsets.UTF_8)
        }
    }

    fun clearAllBehaviorStats(context: Context) {
        val dir = context.applicationContext.filesDir
        runCatching { File(dir, STATS_FILE).delete() }
        runCatching { File(dir, EVENTS_FILE).delete() }
        runCatching { File(dir, TRANSITIONS_FILE).delete() }
    }

    fun clearAudioProfiles(context: Context) {
        runCatching { File(context.applicationContext.filesDir, PROFILES_FILE).delete() }
    }
}

// ==================== Уровень 2 + 3: Локальный анализатор тегов и DSP (Energy + BPM) ====================

object LocalAudioAnalyzer {

    private val ID3V1_GENRES = arrayOf(
        "Blues", "Classic Rock", "Country", "Dance", "Disco", "Funk", "Grunge", "Hip-Hop",
        "Jazz", "Metal", "New Age", "Oldies", "Other", "Pop", "R&B", "Rap", "Reggae", "Rock",
        "Techno", "Industrial", "Alternative", "Ska", "Death Metal", "Pranks", "Soundtrack",
        "Euro-Techno", "Ambient", "Trip-Hop", "Vocal", "Jazz+Funk", "Fusion", "Trance",
        "Classical", "Instrumental", "Acid", "House", "Game", "Sound Clip", "Gospel", "Noise",
        "Alt. Rock", "Bass", "Soul", "Punk", "Space", "Meditative", "Instrumental Pop",
        "Instrumental Rock", "Ethnic", "Gothic", "Darkwave", "Techno-Industrial", "Electronic",
        "Pop-Folk", "Eurodance", "Dream", "Southern Rock", "Comedy", "Cult", "Gangsta",
        "Top 40", "Christian Rap", "Pop/Funk", "Jungle", "Native American", "Cabaret",
        "New Wave", "Psychedelic", "Rave", "Showtunes", "Trailer", "Lo-Fi", "Tribal",
        "Acid Punk", "Acid Jazz", "Polka", "Retro", "Musical", "Rock & Roll", "Hard Rock"
    )

    fun normalizeGenre(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        // Числовые ID3v1 теги вида "(17)" или "17"
        val numericMatch = Regex("^\\(?([0-9]{1,3})\\)?$").matchEntire(trimmed)
        if (numericMatch != null) {
            val idx = numericMatch.groupValues[1].toIntOrNull()
            if (idx != null && idx in ID3V1_GENRES.indices) return ID3V1_GENRES[idx]
            return null
        }
        val clean = trimmed
            .replace(Regex("^\\([0-9]{1,3}\\)\\s*"), "")
            .split(';', '/', ',').firstOrNull()?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("unknown", true) || clean == "<unknown>" || clean == "Other") {
            return null
        }
        return clean.take(28)
    }

    fun analyzeTrack(context: Context, track: AudioTrack): TrackAudioProfile {
        var genre: String? = null
        var year = 0

        // Уровень 2: быстрое извлечение тегов жанра и года
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, track.uri)
            genre = normalizeGenre(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE))
            val rawYear = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
            year = rawYear?.let { Regex("(19|20)\\d{2}").find(it)?.value?.toIntOrNull() } ?: 0
        } catch (_: Exception) {
        } finally {
            runCatching { retriever.release() }
        }

        // Уровень 3: DSP-анализ энергии и темпа (BPM) по 5-секундному фрагменту из середины трека
        val (energy, bpm) = analyzeDspEnergyAndBpm(context, track)

        return TrackAudioProfile(
            trackId = track.id,
            dateAdded = track.dateAdded,
            genre = genre,
            year = year,
            energy = energy,
            bpm = bpm
        )
    }

    private fun analyzeDspEnergyAndBpm(context: Context, track: AudioTrack): Pair<Float, Int> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, track.uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = f
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return -1f to 0

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return -1f to 0
            extractor.selectTrack(audioTrackIndex)

            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 192000)
            } else 44100
            var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else 2

            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else track.durationMs * 1000L

            if (durationUs > 16_000_000L) {
                extractor.seekTo((durationUs * 0.35).toLong(), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            }

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            // Окна по ~23 мс для огибающей энергии и автокорреляции BPM (~5.5 сек анализа)
            val hopSamplesTarget = (sampleRate * 0.023f).toInt().coerceAtLeast(256)
            val maxWindows = 240
            val windowRms = FloatArray(maxWindows)
            var windowCount = 0
            var accSq = 0.0
            var accFrames = 0

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            val startedAtMs = android.os.SystemClock.elapsedRealtime()
            var loops = 0

            while (windowCount < maxWindows && loops < 450) {
                loops++
                if (android.os.SystemClock.elapsedRealtime() - startedAtMs > 650L) break

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 8_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceIn(8000, 192000)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            val stride = channels.coerceAtLeast(1)
                            var i = 0
                            while (i + stride <= totalShorts && windowCount < maxWindows) {
                                var mono = 0f
                                for (ch in 0 until stride) {
                                    mono += shortBuf.get(i + ch) / 32768f
                                }
                                mono /= stride
                                accSq += (mono * mono).toDouble()
                                accFrames++
                                if (accFrames >= hopSamplesTarget) {
                                    windowRms[windowCount++] = sqrt(accSq / accFrames.toDouble()).toFloat()
                                    accSq = 0.0
                                    accFrames = 0
                                }
                                i += stride
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }

            if (windowCount < 16) return -1f to 0

            // 1) Вычисление энергии (RMS в dBFS + динамика)
            var rmsSum = 0.0
            var onsetSum = 0.0
            val onsets = FloatArray(windowCount)
            for (i in 0 until windowCount) {
                rmsSum += windowRms[i]
                if (i > 0) {
                    val diff = (windowRms[i] - windowRms[i - 1]).coerceAtLeast(0f)
                    onsets[i] = diff
                    onsetSum += diff
                }
            }
            val meanRms = (rmsSum / windowCount).coerceAtLeast(1e-5)
            val rmsDb = (20.0 * log10(meanRms)).toFloat()
            val loudnessNorm = ((rmsDb + 32f) / 24f).coerceIn(0f, 1f)
            val punchNorm = ((onsetSum / windowCount).toFloat() / 0.045f).coerceIn(0f, 1f)
            val energy = (loudnessNorm * 0.72f + punchNorm * 0.28f).coerceIn(0f, 1f)

            // 2) Оценка BPM через автокорреляцию огибающей транзиентов (70..175 BPM)
            val windowSec = hopSamplesTarget.toFloat() / sampleRate.toFloat()
            val minLag = (60f / (175f * windowSec)).roundToInt().coerceAtLeast(6)
            val maxLag = (60f / (70f * windowSec)).roundToInt().coerceAtMost(windowCount / 2)
            var bestLag = 0
            var bestCorr = 0.0
            if (maxLag > minLag) {
                for (lag in minLag..maxLag) {
                    var corr = 0.0
                    var count = 0
                    for (i in lag until windowCount) {
                        corr += onsets[i] * onsets[i - lag]
                        count++
                    }
                    if (count > 0) {
                        val normCorr = corr / count
                        // Лёгкий приоритет типичного диапазона 95..145 BPM, чтобы не уезжать на половину темпа
                        val candBpm = 60f / (lag * windowSec)
                        val prior = if (candBpm in 92f..150f) 1.12 else 1.0
                        val score = normCorr * prior
                        if (score > bestCorr) {
                            bestCorr = score
                            bestLag = lag
                        }
                    }
                }
            }
            val bpm = if (bestLag > 0 && bestCorr > 1e-6) {
                (60f / (bestLag * windowSec)).roundToInt().coerceIn(65, 185)
            } else 0

            return energy to bpm
        } catch (_: Exception) {
            return -1f to 0
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }
}

// ==================== Точный агрегатор статистики прослушиваний и профиля вкусов ====================

object ListeningStatsAggregator {
    private const val SESSION_GAP_MS = 25L * 60L * 1000L // 25 мин разрыва = новый сеанс

    fun currentTimeSlot(nowMs: Long = System.currentTimeMillis()): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return (cal.get(Calendar.HOUR_OF_DAY) / 4).coerceIn(0, 5)
    }

    fun timeSlotLabel(slot: Int): String = when (slot.coerceIn(0, 5)) {
        0 -> "Ночь (00–04)"
        1 -> "Рассвет (04–08)"
        2 -> "Утро (08–12)"
        3 -> "День (12–16)"
        4 -> "Вечер (16–20)"
        else -> "Ночь (20–24)"
    }

    fun computeStats(
        period: StatsPeriod,
        events: List<ListeningEvent>,
        tracks: List<AudioTrack>,
        audioProfiles: Map<Long, TrackAudioProfile>,
        nowMs: Long = System.currentTimeMillis()
    ): ListeningStatsSnapshot {
        val cutoffMs = when (period) {
            StatsPeriod.WEEK -> nowMs - 7L * 86_400_000L
            StatsPeriod.MONTH -> nowMs - 30L * 86_400_000L
            StatsPeriod.ALL_TIME -> 0L
        }
        val filtered = events.filter { it.timestampMs >= cutoffMs && it.listenedMs >= 3_000L }
        if (filtered.isEmpty()) {
            return ListeningStatsSnapshot(
                period = period,
                streakDays = computeStreakDays(events, nowMs)
            )
        }

        val tracksById = tracks.associateBy { it.id }

        var totalListenedMs = 0L
        val uniqueTrackIds = HashSet<Long>()
        val uniqueArtists = HashSet<String>()
        val uniqueAlbums = HashSet<String>()

        data class TrackAcc(var plays: Int = 0, var ms: Long = 0L)
        data class ArtistAcc(val displayName: String, var plays: Int = 0, var ms: Long = 0L, var topTrackId: Long = -1L, var topTrackMs: Long = 0L)
        data class AlbumAcc(val displayName: String, var plays: Int = 0, var ms: Long = 0L, var coverUri: Uri? = null)

        val trackMap = HashMap<Long, TrackAcc>()
        val artistMap = HashMap<String, ArtistAcc>()
        val albumMap = HashMap<String, AlbumAcc>()
        val genreCounts = HashMap<String, Int>()
        val rawHeatmap = Array(7) { LongArray(6) }

        val cal = Calendar.getInstance()

        for (ev in filtered) {
            totalListenedMs += ev.listenedMs
            uniqueTrackIds.add(ev.trackId)

            val track = tracksById[ev.trackId]
            val artistRaw = (track?.artist ?: ev.artist).trim()
            val albumRaw = normalizeAlbum(track?.album ?: ev.album)
            val isCountedPlay = ev.completed || ev.listenedMs >= 20_000L || (ev.durationMs > 0L && ev.listenedMs >= ev.durationMs * 0.42)

            val tAcc = trackMap.getOrPut(ev.trackId) { TrackAcc() }
            tAcc.ms += ev.listenedMs
            if (isCountedPlay) tAcc.plays++

            if (artistRaw.isNotBlank() && !artistRaw.contains("неизвестный", true)) {
                val aKey = artistRaw.lowercase(Locale.getDefault())
                uniqueArtists.add(aKey)
                val aAcc = artistMap.getOrPut(aKey) { ArtistAcc(artistRaw) }
                aAcc.ms += ev.listenedMs
                if (isCountedPlay) aAcc.plays++
                if (tAcc.ms >= aAcc.topTrackMs) {
                    aAcc.topTrackMs = tAcc.ms
                    aAcc.topTrackId = ev.trackId
                }
            }

            if (albumRaw != "Без альбома") {
                val alKey = albumRaw.lowercase(Locale.getDefault())
                uniqueAlbums.add(alKey)
                val alAcc = albumMap.getOrPut(alKey) { AlbumAcc(albumRaw) }
                alAcc.ms += ev.listenedMs
                if (isCountedPlay) alAcc.plays++
                if (alAcc.coverUri == null && track != null) alAcc.coverUri = track.albumArtUri
            }

            val genre = audioProfiles[ev.trackId]?.genre
            if (!genre.isNullOrBlank() && isCountedPlay) {
                genreCounts[genre] = (genreCounts[genre] ?: 0) + 1
            }

            // Тепловая карта: Пн=0 .. Вс=6, 6 четырёхчасовых слотов
            cal.timeInMillis = ev.timestampMs
            val dowCal = cal.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
            val row = if (dowCal == Calendar.SUNDAY) 6 else (dowCal - Calendar.MONDAY).coerceIn(0, 5)
            val col = (cal.get(Calendar.HOUR_OF_DAY) / 4).coerceIn(0, 5)
            rawHeatmap[row][col] += ev.listenedMs
        }

        // Расчёт точных сеансов
        val sortedEvents = filtered.sortedBy { it.timestampMs }
        var sessionsCount = 0
        var totalSessionDuration = 0L
        var longestSessionMs = 0L
        var curSessionStart = -1L
        var curSessionEnd = -1L
        var curSessionActiveMs = 0L

        fun closeCurrentSession() {
            if (curSessionStart >= 0L && curSessionActiveMs > 0L) {
                sessionsCount++
                val span = maxOf(curSessionActiveMs, curSessionEnd - curSessionStart)
                // Ограничиваем «висячую» паузу внутри одного сеанса разумным пределом
                val effective = minOf(span, curSessionActiveMs + SESSION_GAP_MS)
                totalSessionDuration += effective
                if (effective > longestSessionMs) longestSessionMs = effective
            }
        }

        for (ev in sortedEvents) {
            val evEnd = ev.timestampMs + ev.listenedMs
            if (curSessionStart < 0L) {
                curSessionStart = ev.timestampMs
                curSessionEnd = evEnd
                curSessionActiveMs = ev.listenedMs
            } else if (ev.timestampMs - curSessionEnd <= SESSION_GAP_MS) {
                if (evEnd > curSessionEnd) curSessionEnd = evEnd
                curSessionActiveMs += ev.listenedMs
            } else {
                closeCurrentSession()
                curSessionStart = ev.timestampMs
                curSessionEnd = evEnd
                curSessionActiveMs = ev.listenedMs
            }
        }
        closeCurrentSession()

        val avgSessionMs = if (sessionsCount > 0) totalSessionDuration / sessionsCount else 0L

        // Нормализация тепловой карты 7x6
        var maxHeat = 1L
        for (r in 0..6) for (c in 0..5) if (rawHeatmap[r][c] > maxHeat) maxHeat = rawHeatmap[r][c]
        val heatmap = List(7) { r ->
            List(6) { c ->
                val v = rawHeatmap[r][c]
                if (v <= 0L) 0f else (v.toFloat() / maxHeat.toFloat()).coerceIn(0.18f, 1f)
            }
        }

        val topArtist = artistMap.values
            .sortedWith(compareByDescending<ArtistAcc> { it.plays }.thenByDescending { it.ms })
            .firstOrNull()
            ?.let { acc ->
                TopArtistStat(
                    name = acc.displayName,
                    plays = acc.plays.coerceAtLeast(1),
                    coverUri = tracksById[acc.topTrackId]?.albumArtUri
                )
            }

        val topTracks = trackMap.entries
            .mapNotNull { (id, acc) ->
                val t = tracksById[id] ?: return@mapNotNull null
                if (acc.plays <= 0 && acc.ms < 15_000L) return@mapNotNull null
                TopTrackStat(t, acc.plays.coerceAtLeast(1), acc.ms)
            }
            .sortedWith(compareByDescending<TopTrackStat> { it.plays }.thenByDescending { it.listenedMs })
            .take(5)

        val topAlbums = albumMap.entries
            .mapNotNull { (key, acc) ->
                val cover = acc.coverUri ?: return@mapNotNull null
                if (acc.plays <= 0 && acc.ms < 15_000L) return@mapNotNull null
                TopAlbumStat(key, acc.displayName, cover, acc.plays.coerceAtLeast(1), acc.ms)
            }
            .sortedWith(compareByDescending<TopAlbumStat> { it.plays }.thenByDescending { it.listenedMs })
            .take(8)

        val sortedGenres = genreCounts.entries.sortedByDescending { it.value }.take(8)
        val maxGenre = sortedGenres.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
        val topGenres = sortedGenres.map { (g, c) ->
            GenreStat(g, c, (c.toFloat() / maxGenre.toFloat()).coerceIn(0.12f, 1f))
        }

        return ListeningStatsSnapshot(
            period = period,
            totalListenedMs = totalListenedMs,
            uniqueTracks = uniqueTrackIds.size,
            uniqueArtists = uniqueArtists.size,
            uniqueAlbums = uniqueAlbums.size,
            streakDays = computeStreakDays(events, nowMs),
            topArtist = topArtist,
            sessionsCount = sessionsCount,
            avgSessionMs = avgSessionMs,
            longestSessionMs = longestSessionMs,
            heatmap = heatmap,
            topTracks = topTracks,
            topAlbums = topAlbums,
            topGenres = topGenres
        )
    }

    fun computeTasteProfile(
        tracks: List<AudioTrack>,
        stats: Map<Long, TrackTasteStats>,
        audioProfiles: Map<Long, TrackAudioProfile>,
        nowMs: Long = System.currentTimeMillis()
    ): TasteProfileSnapshot {
        if (tracks.isEmpty()) return TasteProfileSnapshot.EMPTY
        val tracksById = tracks.associateBy { it.id }

        var studied = 0
        var totalPlays = 0
        var compSum = 0f
        var compSamples = 0
        val slotTotals = IntArray(6)
        val artistScores = HashMap<String, Triple<String, Int, Uri?>>()
        val genreCounts = HashMap<String, Int>()
        val likedList = ArrayList<AudioTrack>()
        val downvotedList = ArrayList<DownvotedTrackInfo>()

        for ((id, st) in stats) {
            val track = tracksById[id]
            if (st.playCount > 0) {
                studied++
                totalPlays += st.playCount
            }
            compSum += st.completionSum
            compSamples += st.completionSamples
            for (s in 0..5) {
                slotTotals[s] += st.timeSlotPlays.getOrElse(s) { 0 }
            }
            if (track != null) {
                if (st.liked) likedList.add(track)
                if (st.isCurrentlyDownvoted(nowMs)) {
                    val elapsedMs = (nowMs - st.downvotedAt).coerceAtLeast(0L)
                    val remDays = kotlin.math.ceil((DOWNVOTE_RECOVERY_MS - elapsedMs) / 86_400_000.0).toInt().coerceAtLeast(1)
                    downvotedList.add(
                        DownvotedTrackInfo(
                            track = track,
                            recoveryPercent = st.downvoteRecoveryPercent(nowMs),
                            daysRemaining = remDays
                        )
                    )
                }
                if (st.playCount > 0) {
                    val normArt = track.artist.trim().lowercase(Locale.getDefault())
                    if (normArt.isNotBlank() && !normArt.contains("неизвестный")) {
                        val prev = artistScores[normArt]
                        artistScores[normArt] = Triple(
                            prev?.first ?: track.artist,
                            (prev?.second ?: 0) + st.playCount,
                            prev?.third ?: track.albumArtUri
                        )
                    }
                    audioProfiles[id]?.genre?.let { g ->
                        genreCounts[g] = (genreCounts[g] ?: 0) + st.playCount
                    }
                }
            }
        }

        val bestSlotIdx = slotTotals.indices.maxByOrNull { slotTotals[it] }
            ?.takeIf { slotTotals[it] > 0 }
        val topArtists = artistScores.values
            .sortedByDescending { it.second }
            .take(5)
            .map { TopArtistStat(it.first, it.second, it.third) }
        val sortedGenres = genreCounts.entries.sortedByDescending { it.value }.take(5)
        val maxG = sortedGenres.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
        val topGenres = sortedGenres.map { GenreStat(it.key, it.value, it.value.toFloat() / maxG.toFloat()) }

        return TasteProfileSnapshot(
            studiedTracksCount = studied,
            totalPlays = totalPlays,
            avgCompletionPercent = if (compSamples > 0) ((compSum / compSamples) * 100f).roundToInt().coerceIn(0, 100) else 0,
            favoriteTimeSlotLabel = bestSlotIdx?.let(::timeSlotLabel),
            topArtists = topArtists,
            topGenres = topGenres,
            likedTracks = likedList,
            downvotedTracks = downvotedList.sortedBy { it.recoveryPercent }
        )
    }

    private fun computeStreakDays(events: List<ListeningEvent>, nowMs: Long): Int {
        if (events.isEmpty()) return 0
        val dayMsMap = HashMap<Long, Long>()
        val cal = Calendar.getInstance()
        for (ev in events) {
            val dayKey = toEpochDay(cal, ev.timestampMs)
            dayMsMap[dayKey] = (dayMsMap[dayKey] ?: 0L) + ev.listenedMs
        }
        val activeDays = dayMsMap.filterValues { it >= 10_000L }.keys
        if (activeDays.isEmpty()) return 0

        val today = toEpochDay(cal, nowMs)
        var cursor = when {
            today in activeDays -> today
            (today - 1L) in activeDays -> today - 1L
            else -> return 0
        }
        var streak = 0
        while (cursor in activeDays) {
            streak++
            cursor--
        }
        return streak
    }

    private fun toEpochDay(cal: Calendar, tsMs: Long): Long {
        cal.timeInMillis = tsMs
        cal.set(Calendar.HOUR_OF_DAY, 12)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis / 86_400_000L
    }

    private fun normalizeAlbum(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isBlank() || trimmed == "<unknown>") "Без альбома" else trimmed
    }
}

// ==================== Продвинутый генератор потока «Моя волна» (Уровни 1 + 2 + 3) ====================

object LocalWaveGenerator {

    fun transitionKey(fromTrackId: Long, toTrackId: Long): String = "t:${fromTrackId}->${toTrackId}"
    fun artistTransitionKey(fromArtistNorm: String, toArtistNorm: String): String = "a:${fromArtistNorm}->${toArtistNorm}"

    fun computeTopArtist(
        tracks: List<AudioTrack>,
        stats: Map<Long, TrackTasteStats>
    ): String? {
        if (tracks.isEmpty() || stats.isEmpty()) return null
        val scores = HashMap<String, Pair<String, Double>>()
        for (t in tracks) {
            val st = stats[t.id] ?: continue
            if (st.playCount <= 0 && !st.liked) continue
            val norm = t.artist.trim().lowercase(Locale.getDefault())
            if (norm.isEmpty() || norm.contains("неизвестный")) continue
            val delta = st.playCount * 1.5 + st.fullListenCount * 0.7 + (if (st.liked) 2.5 else 0.0) - st.skipCount * 0.5
            val prev = scores[norm]
            scores[norm] = (prev?.first ?: t.artist) to ((prev?.second ?: 0.0) + delta)
        }
        return scores.values.filter { it.second > 0.5 }.maxByOrNull { it.second }?.first
    }

    fun buildQueue(
        tracks: List<AudioTrack>,
        playlists: List<UserPlaylist>,
        stats: Map<Long, TrackTasteStats>,
        audioProfiles: Map<Long, TrackAudioProfile>,
        transitions: Map<String, Int>,
        settings: WaveSettings,
        anchorTrack: AudioTrack?,
        excludeFirstIds: Set<Long> = emptySet(),
        maxSize: Int = 50,
        nowMs: Long = System.currentTimeMillis()
    ): List<AudioTrack> {
        if (tracks.isEmpty()) return emptyList()
        if (tracks.size == 1) return tracks

        // 1) Применяем фильтры источников (папки / плейлисты) с безопасным фолбэком
        val allowedPlaylistTrackIds = if (settings.onlyPlaylistIds.isNotEmpty()) {
            playlists.filter { it.id in settings.onlyPlaylistIds }
                .flatMapTo(HashSet()) { it.trackIds }
        } else null

        val sourceTracks = tracks.filter { t ->
            val folderOk = t.folderPath !in settings.excludedFolders
            val plOk = allowedPlaylistTrackIds == null || t.id in allowedPlaylistTrackIds
            folderOk && plOk
        }.ifEmpty { tracks }

        if (sourceTracks.size == 1) return sourceTracks

        val playlistTrackIds = HashSet<Long>(256)
        for (pl in playlists) playlistTrackIds.addAll(pl.trackIds)

        // 2) Профили симпатии к артистам и жанрам
        val artistAffinity = HashMap<String, Double>(128)
        val genreAffinity = HashMap<String, Double>(32)

        for (t in tracks) {
            val st = stats[t.id]
            val inPl = if (t.id in playlistTrackIds) 1.3 else 0.0
            val trackSignal = if (st != null) {
                val dvPenalty = if (st.isCurrentlyDownvoted(nowMs)) -1.4 * (1.0 - st.downvoteWeightFactor(nowMs)) else 0.0
                st.playCount * 1.15 +
                        st.fullListenCount * 0.85 +
                        st.repeatCount * 0.9 +
                        (if (st.liked) 3.2 else 0.0) +
                        (if (st.completionSamples >= 2) (st.avgCompletion - 0.5) * 1.4 else 0.0) -
                        st.skipCount * 0.75 +
                        dvPenalty
            } else 0.0
            val total = inPl + trackSignal
            if (total != 0.0) {
                val aKey = t.artist.trim().lowercase(Locale.getDefault())
                if (aKey.isNotBlank() && !aKey.contains("неизвестный")) {
                    artistAffinity[aKey] = (artistAffinity[aKey] ?: 0.0) + total
                }
                audioProfiles[t.id]?.genre?.let { g ->
                    genreAffinity[g] = (genreAffinity[g] ?: 0.0) + total * 0.6
                }
            }
        }

        var minDate = Long.MAX_VALUE
        var maxDate = Long.MIN_VALUE
        for (t in sourceTracks) {
            if (t.dateAdded < minDate) minDate = t.dateAdded
            if (t.dateAdded > maxDate) maxDate = t.dateAdded
        }
        val dateSpan = (maxDate - minDate).coerceAtLeast(1L).toDouble()

        val rng = Random(System.nanoTime())
        val currentSlot = ListeningStatsAggregator.currentTimeSlot(nowMs)
        val anchorArtist = anchorTrack?.artist?.trim()?.lowercase(Locale.getDefault())
        val anchorAlbum = anchorTrack?.album?.trim()?.lowercase(Locale.getDefault())
        val anchorFolder = anchorTrack?.folderPath
        val anchorDuration = anchorTrack?.durationMs ?: 0L
        val anchorProfile = anchorTrack?.let { audioProfiles[it.id] }

        val scored = sourceTracks.map { track ->
            val st = stats[track.id]
            val profile = audioProfiles[track.id]
            val plays = st?.playCount ?: 0
            val fullPlays = st?.fullListenCount ?: 0
            val skips = st?.skipCount ?: 0
            val repeats = st?.repeatCount ?: 0
            val lastAt = st?.lastPlayedAt ?: 0L
            val inPlaylist = track.id in playlistTrackIds
            val artistKey = track.artist.trim().lowercase(Locale.getDefault())
            val artScore = (artistAffinity[artistKey] ?: 0.0).coerceIn(-3.0, 14.0)
            val genScore = profile?.genre?.let { (genreAffinity[it] ?: 0.0).coerceIn(-2.0, 10.0) } ?: 0.0
            val recencyNorm = ((track.dateAdded - minDate).toDouble() / dateSpan).coerceIn(0.0, 1.0)

            val hoursSinceLast = if (lastAt > 0L) {
                ((nowMs - lastAt).coerceAtLeast(0L) / 3_600_000.0)
            } else 9999.0

            // Анти-повтор с учётом жёсткости
            val cooldownFactor = when (settings.repeatGuard) {
                WaveRepeatGuard.SOFT -> when {
                    hoursSinceLast < 0.15 -> 0.10
                    hoursSinceLast < 1.0 -> 0.45
                    hoursSinceLast < 4.0 -> 0.80
                    else -> 1.0
                }
                WaveRepeatGuard.NORMAL -> when {
                    hoursSinceLast < 0.25 -> 0.05
                    hoursSinceLast < 2.0 -> 0.18
                    hoursSinceLast < 10.0 -> 0.50
                    hoursSinceLast < 24.0 -> 0.82
                    else -> 1.0
                }
                WaveRepeatGuard.STRICT -> when {
                    hoursSinceLast < 1.0 -> 0.02
                    hoursSinceLast < 12.0 -> 0.08
                    hoursSinceLast < 36.0 -> 0.25
                    hoursSinceLast < 72.0 -> 0.58
                    else -> 1.0
                }
            }

            // Процент дослушивания + скипы + повторы
            val completionBoost = if (st != null && st.completionSamples >= 1) {
                0.70 + st.avgCompletion.toDouble() * 0.65 // от 0.70 до 1.35
            } else 1.0
            val skipFactor = (1.0 / (1.0 + skips * 0.52)).coerceAtLeast(0.14)
            val repeatBoost = 1.0 + minOf(repeats, 6) * 0.10

            // Временной слот суток (утро/день/вечер/ночь)
            val slotCount = st?.timeSlotPlays?.getOrElse(currentSlot) { 0 } ?: 0
            val slotBoost = 1.0 + minOf(slotCount, 5) * 0.07

            // Граф переходов (связь с текущим треком / артистом)
            val transitionBoost = if (anchorTrack != null && track.id != anchorTrack.id) {
                val direct = transitions[transitionKey(anchorTrack.id, track.id)] ?: 0
                val artTrans = if (!anchorArtist.isNullOrBlank() && artistKey.isNotBlank()) {
                    transitions[artistTransitionKey(anchorArtist, artistKey)] ?: 0
                } else 0
                1.0 + minOf(direct, 4) * 0.32 + minOf(artTrans, 6) * 0.10
            } else 1.0

            // Реакции: лайк (буст) и временное понижение (с плавным восстановлением за 14 дней)
            val likeFactor = if (st?.liked == true) 1.85 else 1.0
            val downvoteFactor = st?.downvoteWeightFactor(nowMs) ?: 1.0

            // Базовый вес по режиму
            var weight = when (settings.mode) {
                WaveMode.MIX -> {
                    val base = 1.6 +
                            (if (inPlaylist) 2.0 else 0.0) +
                            ln(1.0 + plays * 1.2 + fullPlays * 0.8) * 1.7 +
                            artScore.coerceAtLeast(0.0) * 0.24 +
                            genScore.coerceAtLeast(0.0) * 0.18 +
                            recencyNorm * 0.55
                    base * completionBoost * skipFactor * repeatBoost * slotBoost * transitionBoost * cooldownFactor
                }

                WaveMode.FAVORITES -> {
                    val favSignal = (if (inPlaylist) 3.8 else 0.0) +
                            plays * 1.9 +
                            fullPlays * 1.5 +
                            (if (st?.liked == true) 5.0 else 0.0) +
                            artScore.coerceAtLeast(0.0) * 0.45
                    val base = if (favSignal > 0.2) 1.0 + favSignal else 0.25
                    base * completionBoost * skipFactor * repeatBoost * (0.25 + 0.75 * cooldownFactor)
                }

                WaveMode.DISCOVERY -> {
                    val freshSignal = when {
                        plays == 0 && lastAt == 0L -> 5.8
                        hoursSinceLast > 168.0 -> 4.2
                        hoursSinceLast > 48.0 -> 2.4
                        else -> 0.22
                    }
                    val tasteHint = 1.0 + artScore.coerceAtLeast(0.0) * 0.14 + genScore.coerceAtLeast(0.0) * 0.14
                    freshSignal * tasteHint * skipFactor
                }

                WaveMode.RECENT -> {
                    val ageBoost = 0.25 + recencyNorm.pow(2.4) * 7.5
                    val likeHint = 1.0 + (if (inPlaylist) 0.5 else 0.0) + ln(1.0 + plays) * 0.35
                    ageBoost * likeHint * skipFactor * cooldownFactor
                }

                WaveMode.SIMILAR -> {
                    var sim = 0.55
                    if (anchorTrack != null && track.id != anchorTrack.id) {
                        if (artistKey == anchorArtist && !artistKey.contains("неизвестный")) sim += 5.5
                        if (track.album.trim().lowercase(Locale.getDefault()) == anchorAlbum &&
                            anchorAlbum != null && !anchorAlbum.contains("без альбома")
                        ) sim += 3.0
                        if (track.folderPath == anchorFolder) sim += 1.6
                        // Уровень 2: совпадение жанра и эпохи
                        if (anchorProfile?.genre != null && profile?.genre == anchorProfile.genre) sim += 3.4
                        if (anchorProfile != null && profile != null && anchorProfile.year > 1950 && profile.year > 1950) {
                            if (abs(anchorProfile.year - profile.year) <= 5) sim += 1.1
                        }
                        // Уровень 3: совпадение DSP-энергии и темпа BPM
                        if (anchorProfile != null && profile != null && anchorProfile.energy >= 0f && profile.energy >= 0f) {
                            val eDiff = abs(anchorProfile.energy - profile.energy)
                            if (eDiff <= 0.18f) sim += 2.6 else if (eDiff <= 0.30f) sim += 1.2
                        }
                        if (anchorProfile != null && profile != null && anchorProfile.bpm > 0 && profile.bpm > 0) {
                            val bpmDiff = minOf(
                                abs(anchorProfile.bpm - profile.bpm),
                                abs(anchorProfile.bpm - profile.bpm * 2),
                                abs(anchorProfile.bpm * 2 - profile.bpm)
                            )
                            if (bpmDiff <= 12) sim += 2.2 else if (bpmDiff <= 22) sim += 0.9
                        }
                        if (anchorDuration > 0L) {
                            val diffRatio = abs(track.durationMs - anchorDuration).toDouble() / anchorDuration.toDouble()
                            if (diffRatio <= 0.25) sim += 0.8
                        }
                    } else {
                        sim += (if (inPlaylist) 1.5 else 0.0) + ln(1.0 + plays)
                    }
                    sim * completionBoost * skipFactor * transitionBoost * cooldownFactor
                }
            }

            // Характер потока (Знакомое / Баланс / Открытия)
            val characterFactor = when (settings.character) {
                WaveCharacter.FAMILIAR -> if (plays > 0 || inPlaylist || st?.liked == true) 1.65 else 0.42
                WaveCharacter.BALANCED -> 1.0
                WaveCharacter.DISCOVERY -> when {
                    plays == 0 -> 2.15
                    plays <= 2 -> 1.25
                    else -> 0.50
                }
            }

            // DSP-фильтр энергии и темпа
            val energyFactor = if (profile != null && profile.energy >= 0f) {
                when (settings.energyFilter) {
                    WaveEnergyFilter.ANY -> 1.0
                    WaveEnergyFilter.CALM -> when {
                        profile.energy <= 0.44f -> 2.1
                        profile.energy <= 0.58f -> 1.05
                        else -> 0.28
                    }
                    WaveEnergyFilter.MEDIUM -> when {
                        profile.energy in 0.34f..0.72f -> 1.75
                        else -> 0.55
                    }
                    WaveEnergyFilter.ENERGETIC -> when {
                        profile.energy >= 0.60f -> 2.15
                        profile.energy >= 0.46f -> 1.05
                        else -> 0.28
                    }
                }
            } else 1.0

            weight *= characterFactor * energyFactor * likeFactor * downvoteFactor

            if (track.id in excludeFirstIds) {
                weight *= 0.10
            }

            // Взвешенная выборка Efraimidis-Spirakis
            val safeWeight = weight.coerceAtLeast(0.015)
            val u = rng.nextDouble(0.0001, 0.9999)
            val rankKey = u.pow(1.0 / safeWeight)
            track to rankKey
        }.sortedByDescending { it.second }.map { it.first }

        // Анти-слипание артистов (и альбомов при строгом режиме)
        val targetCount = minOf(maxSize, scored.size)
        val pool = scored.toMutableList()
        val result = ArrayList<AudioTrack>(targetCount)

        val firstIdx = pool.indexOfFirst { it.id !in excludeFirstIds }.takeIf { it >= 0 } ?: 0
        result.add(pool.removeAt(firstIdx))

        while (result.size < targetCount && pool.isNotEmpty()) {
            val prevArtist = result.last().artist.trim().lowercase(Locale.getDefault())
            val prev2Artist = result.getOrNull(result.size - 2)?.artist?.trim()?.lowercase(Locale.getDefault())
            val prevAlbum = result.last().album.trim().lowercase(Locale.getDefault())
            val pickIdx = when {
                settings.mode == WaveMode.SIMILAR -> {
                    pool.indexOfFirst { t ->
                        val a = t.artist.trim().lowercase(Locale.getDefault())
                        !(a == prevArtist && a == prev2Artist)
                    }.takeIf { it >= 0 } ?: 0
                }
                settings.repeatGuard == WaveRepeatGuard.STRICT -> {
                    pool.indexOfFirst { t ->
                        val a = t.artist.trim().lowercase(Locale.getDefault())
                        val al = t.album.trim().lowercase(Locale.getDefault())
                        a != prevArtist && a != prev2Artist && (al != prevAlbum || al.contains("без альбома"))
                    }.takeIf { it >= 0 }
                        ?: pool.indexOfFirst { it.artist.trim().lowercase(Locale.getDefault()) != prevArtist }
                            .takeIf { it >= 0 } ?: 0
                }
                else -> {
                    pool.indexOfFirst { it.artist.trim().lowercase(Locale.getDefault()) != prevArtist }
                        .takeIf { it >= 0 } ?: 0
                }
            }
            result.add(pool.removeAt(pickIdx))
        }

        return result
    }
}

// ==================== Живая карточка «Моя волна» ====================

@Composable
fun MyWaveCard(
    waveSettings: WaveSettings,
    isWaveActive: Boolean,
    isPlaying: Boolean,
    currentTrackTitle: String?,
    currentTrackLiked: Boolean,
    currentTrackDownvoted: Boolean,
    hasCurrentTrack: Boolean,
    onToggleWave: () -> Unit,
    onSelectMode: (WaveMode) -> Unit,
    onOpenWaveSettings: () -> Unit,
    onOpenTasteProfile: () -> Unit,
    onToggleLikeCurrent: () -> Unit,
    onDownvoteCurrent: () -> Unit,
    modifier: Modifier = Modifier,
    isAnimationActive: Boolean = true
) {
    val waveMode = waveSettings.mode
    val isLivePlaying = isWaveActive && isPlaying
    val isGlitch = LocalIsGlitchTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val phaseState = remember { mutableFloatStateOf(0f) }
    val wavePath = remember { Path() }
    val cardShape = remember { RoundedCornerShape(20.dp) }

    LaunchedEffect(isLivePlaying, isAnimationActive) {
        if (!isAnimationActive) return@LaunchedEffect
        var lastNanos = 0L
        val minStepNs = if (isLivePlaying) 0L else 33_000_000L
        while (isActive) {
            withFrameNanos { nowNanos ->
                if (lastNanos == 0L) {
                    lastNanos = nowNanos
                    return@withFrameNanos
                }
                val deltaNs = nowNanos - lastNanos
                if (deltaNs < minStepNs) return@withFrameNanos
                val dt = (deltaNs / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nowNanos
                val speed = if (isLivePlaying) 2.5f else 0.72f
                phaseState.floatValue = (phaseState.floatValue + dt * speed) % (2f * PI.toFloat() * 100f)
            }
        }
    }

    Surface(
        shape = cardShape,
        color = surface,
        border = BorderStroke(
            width = if (isWaveActive) 1.5.dp else 1.dp,
            color = if (isGlitch) {
                Color.White.copy(alpha = if (isWaveActive) 0.72f else 0.28f)
            } else {
                primary.copy(alpha = if (isWaveActive) 0.72f else 0.28f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .chromaticSplitShape(
                enabled = isGlitch,
                shape = cardShape,
                offsetDp = 2.4.dp,
                alpha = if (isWaveActive) 0.88f else 0.70f
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clickable(onClick = onToggleWave)
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val w = size.width
                val h = size.height
                val phase = phaseState.floatValue

                if (isGlitch) {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                GlitchCyan.copy(alpha = if (isLivePlaying) 0.14f else 0.08f),
                                Color.Transparent,
                                GlitchMagenta.copy(alpha = if (isLivePlaying) 0.14f else 0.08f)
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w, h)
                        )
                    )
                } else {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                primary.copy(alpha = if (isLivePlaying) 0.24f else 0.14f),
                                secondary.copy(alpha = if (isLivePlaying) 0.11f else 0.05f),
                                Color.Transparent
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w, h)
                        )
                    )
                }

                val ampScale = if (isLivePlaying) 1.25f else 0.78f
                val stepPx = (w / 44f).coerceAtLeast(8f)

                fun drawSineWave(
                    baseYFactor: Float,
                    amplitudeDp: Float,
                    freq: Float,
                    phaseMul: Float,
                    phaseShift: Float,
                    color: Color,
                    strokeWidthDp: Float,
                    filled: Boolean,
                    xOffsetPx: Float = 0f,
                    yOffsetPx: Float = 0f
                ) {
                    val baseY = h * baseYFactor + yOffsetPx
                    val amp = amplitudeDp.dp.toPx() * ampScale
                    wavePath.reset()

                    var x = 0f
                    var first = true
                    while (x <= w + stepPx) {
                        val clampedX = x.coerceAtMost(w)
                        val t = clampedX / w.coerceAtLeast(1f)
                        val envelope = sin(t * PI).toFloat().coerceAtLeast(0.18f)
                        val y = baseY + sin((t * freq * 2f * PI).toFloat() + phase * phaseMul + phaseShift) * amp * envelope
                        val drawX = clampedX + xOffsetPx
                        if (first) {
                            wavePath.moveTo(drawX, y)
                            first = false
                        } else {
                            wavePath.lineTo(drawX, y)
                        }
                        if (clampedX >= w) break
                        x += stepPx
                    }

                    if (filled) {
                        wavePath.lineTo(w + xOffsetPx, h)
                        wavePath.lineTo(xOffsetPx, h)
                        wavePath.close()
                        drawPath(wavePath, color = color)
                    } else {
                        drawPath(
                            path = wavePath,
                            color = color,
                            style = Stroke(width = strokeWidthDp.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                if (isGlitch) {
                    val splitX = 2.8.dp.toPx()
                    val splitY = 0.8.dp.toPx()
                    drawSineWave(0.64f, 11f, 1.35f, 0.9f, 0.4f, Color.White.copy(alpha = if (isLivePlaying) 0.08f else 0.05f), 0f, true)
                    drawSineWave(0.56f, 9.5f, 1.9f, -1.25f, 2.1f, GlitchCyan.copy(alpha = if (isLivePlaying) 0.34f else 0.20f), 1.5f, false, -splitX * 0.7f)
                    drawSineWave(0.56f, 9.5f, 1.9f, -1.25f, 2.1f, GlitchMagenta.copy(alpha = if (isLivePlaying) 0.34f else 0.20f), 1.5f, false, splitX * 0.7f)
                    drawSineWave(0.50f, 13f, 1.55f, 1.4f, 0f, GlitchCyan.copy(alpha = if (isLivePlaying) 0.72f else 0.44f), 2.2f, false, -splitX, -splitY)
                    drawSineWave(0.50f, 13f, 1.55f, 1.4f, 0f, GlitchMagenta.copy(alpha = if (isLivePlaying) 0.72f else 0.44f), 2.2f, false, splitX, splitY)
                    drawSineWave(0.50f, 13f, 1.55f, 1.4f, 0f, Color.White.copy(alpha = if (isLivePlaying) 0.85f else 0.55f), 1.9f, false)
                } else {
                    drawSineWave(0.62f, 12f, 1.35f, 0.9f, 0.4f, primary.copy(alpha = if (isLivePlaying) 0.13f else 0.08f), 0f, true)
                    drawSineWave(0.56f, 10f, 1.9f, -1.25f, 2.1f, secondary.copy(alpha = if (isLivePlaying) 0.36f else 0.20f), 1.6f, false)
                    drawSineWave(0.50f, 13f, 1.55f, 1.4f, 0f, primary.copy(alpha = if (isLivePlaying) 0.58f else 0.34f), 2.2f, false)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 13.dp, vertical = 11.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .chromaticSplitShape(isGlitch, CircleShape, offsetDp = 2.2.dp, alpha = 0.92f)
                            .clip(CircleShape)
                            .background(primary)
                            .clickable(onClick = onToggleWave),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isLivePlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = "Моя волна",
                            tint = onPrimary,
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ChromaticGlitchText(
                                text = "Моя волна",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = onSurface,
                                enabled = isGlitch,
                                offsetDp = 1.4.dp
                            )
                            if (isWaveActive) {
                                Spacer(Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = primary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }

                        val filterTag = buildString {
                            append(waveMode.title)
                            if (waveSettings.energyFilter != WaveEnergyFilter.ANY) {
                                append(" · ${waveSettings.energyFilter.title}")
                            }
                            if (waveSettings.character != WaveCharacter.BALANCED) {
                                append(" · ${waveSettings.character.title}")
                            }
                        }
                        val subtitleText = when {
                            isLivePlaying && !currentTrackTitle.isNullOrBlank() -> "$filterTag • $currentTrackTitle"
                            isWaveActive -> "$filterTag • на паузе"
                            else -> "$filterTag • ${waveMode.shortHint}"
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isWaveActive) primary else muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(Modifier.width(6.dp))

                    // Кнопка «Профиль вкусов» (мозг алгоритма и коррекция)
                    // Непрозрачный Box вместо Surface(onClick), чтобы 48dp touch-padding не раздувал хроматический сдвиг
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .chromaticSplitShape(isGlitch, CircleShape, offsetDp = 1.6.dp, alpha = 0.86f)
                            .clip(CircleShape)
                            .background(surfaceVariant)
                            .border(1.dp, primary.copy(alpha = 0.28f), CircleShape)
                            .clickable(onClick = onOpenTasteProfile),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = "Профиль вкусов",
                            tint = primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    // Кнопка «Настроить» (пульт управления потоком)
                    val settingsPillShape = RoundedCornerShape(50)
                    val settingsBg = when {
                        isGlitch && waveSettings.hasCustomFilters -> Color(0xFF282834)
                        waveSettings.hasCustomFilters -> lerp(surfaceVariant, primary, 0.24f)
                        else -> surfaceVariant
                    }
                    Row(
                        modifier = Modifier
                            .chromaticSplitShape(
                                enabled = isGlitch,
                                shape = settingsPillShape,
                                offsetDp = 1.6.dp,
                                alpha = 0.86f
                            )
                            .clip(settingsPillShape)
                            .background(settingsBg)
                            .border(
                                width = 1.dp,
                                color = primary.copy(alpha = if (waveSettings.hasCustomFilters) 0.62f else 0.28f),
                                shape = settingsPillShape
                            )
                            .clickable(onClick = onOpenWaveSettings)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "Настроить волну",
                            tint = primary,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Настроить",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = onSurface
                        )
                    }
                }

                Spacer(Modifier.height(9.dp))

                // Быстрые чипы режимов волны в 1 нажатие
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WaveMode.entries.forEach { mode ->
                        val selected = mode == waveMode
                        val chipShape = RoundedCornerShape(50)
                        Box(
                            modifier = Modifier
                                .chromaticSplitShape(
                                    enabled = isGlitch && selected,
                                    shape = chipShape,
                                    offsetDp = 1.6.dp,
                                    alpha = 0.90f
                                )
                                .clip(chipShape)
                                .background(
                                    if (selected) primary
                                    else surfaceVariant.copy(alpha = 0.72f)
                                )
                                .clickable { onSelectMode(mode) }
                                .padding(horizontal = 11.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = mode.title,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) onPrimary else onSurface
                            )
                        }
                    }
                }

                // Реакции на текущий трек: лайк («Больше такого») и временное понижение («Показывать реже»)
                if (hasCurrentTrack) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val likeBg = if (currentTrackLiked) {
                            if (isGlitch) Color.White else primary.copy(alpha = 0.22f)
                        } else {
                            surfaceVariant.copy(alpha = 0.65f)
                        }
                        val likeFg = if (currentTrackLiked) {
                            if (isGlitch) Color(0xFF050508) else primary
                        } else {
                            onSurface
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(likeBg)
                                .clickable(onClick = onToggleLikeCurrent)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (currentTrackLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                contentDescription = null,
                                tint = likeFg,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (currentTrackLiked) "В любимых" else "Больше такого",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = likeFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val downBg = if (currentTrackDownvoted) {
                            MaterialTheme.colorScheme.error.copy(alpha = 0.20f)
                        } else {
                            surfaceVariant.copy(alpha = 0.65f)
                        }
                        val downFg = if (currentTrackDownvoted) MaterialTheme.colorScheme.error else onSurface
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(downBg)
                                .clickable(onClick = onDownvoteCurrent)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ThumbDownOffAlt,
                                contentDescription = null,
                                tint = downFg,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = "Показывать реже",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = downFg,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

// ==================== Компактная статистика прослушиваний под «Моей волной» ====================

@Composable
fun CompactListeningStatsSection(
    stats: ListeningStatsSnapshot,
    selectedPeriod: StatsPeriod,
    analyzedCount: Int,
    totalTracksCount: Int,
    isAnalyzing: Boolean,
    onSelectPeriod: (StatsPeriod) -> Unit,
    onPlayTrack: (AudioTrack) -> Unit,
    onPlayAlbum: (String) -> Unit,
    onOpenTasteProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isGlitch = LocalIsGlitchTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surface = MaterialTheme.colorScheme.surface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Заголовок и краткая строка охвата
        Column(modifier = Modifier.padding(horizontal = 2.dp)) {
            ChromaticGlitchText(
                text = "Статистика прослушиваний",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = onSurface,
                enabled = isGlitch,
                offsetDp = 1.2.dp
            )
            Text(
                text = "${selectedPeriod.subtitle} · ${stats.uniqueTracks} треков · ${stats.uniqueArtists} исп. · ${stats.uniqueAlbums} альб.",
                style = MaterialTheme.typography.labelSmall,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Переключатель периода: Неделя / Месяц / Всё время
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(surface)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            StatsPeriod.entries.forEach { period ->
                val sel = period == selectedPeriod
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (sel) primary else Color.Transparent)
                        .clickable { onSelectPeriod(period) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = period.title,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) onPrimary else muted
                    )
                }
            }
        }

        // Верхний сжатый ряд: Всего прослушано | Дней подряд | Топ-исполнитель
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Всего прослушано
            val (durNum, durUnit) = formatListeningDurationSplit(stats.totalListenedMs)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isGlitch) Color.White else primary,
                modifier = Modifier
                    .weight(1.05f)
                    .height(86.dp)
                    .chromaticSplitShape(isGlitch, RoundedCornerShape(16.dp), offsetDp = 1.8.dp, alpha = 0.85f)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ПРОСЛУШАНО",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = onPrimary.copy(alpha = 0.72f),
                        maxLines = 1
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = durNum,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = onPrimary,
                            lineHeight = 24.sp
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = durUnit,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = onPrimary.copy(alpha = 0.82f),
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                    Text(
                        text = formatCompactDuration(stats.totalListenedMs),
                        fontSize = 10.sp,
                        color = onPrimary.copy(alpha = 0.76f),
                        maxLines = 1
                    )
                }
            }

            // 2. Дней подряд (стрик)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surface,
                modifier = Modifier.weight(0.85f).height(86.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = if (stats.streakDays > 0) primary else muted,
                        modifier = Modifier.size(18.dp)
                    )
                    Column {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = stats.streakDays.toString(),
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = onSurface,
                                lineHeight = 20.sp
                            )
                            Spacer(Modifier.width(3.dp))
                            Text(
                                text = "дн.",
                                fontSize = 10.sp,
                                color = muted,
                                modifier = Modifier.padding(bottom = 1.dp)
                            )
                        }
                        Text(
                            text = "ПОДРЯД",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = muted,
                            maxLines = 1
                        )
                    }
                }
            }

            // 3. Топ-исполнитель
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surface,
                modifier = Modifier.weight(1.25f).height(86.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val coverUri = stats.topArtist?.coverUri
                        if (coverUri != null) {
                            StatsMiniCover(uri = coverUri, sizeDp = 24, cornerDp = 6)
                        } else {
                            Box(
                                modifier = Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).background(surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Person, null, tint = muted, modifier = Modifier.size(14.dp))
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "ТОП-АРТИСТ",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = muted,
                            maxLines = 1
                        )
                    }
                    Column {
                        Text(
                            text = stats.topArtist?.name ?: "—",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stats.topArtist?.let { formatPlayCount(it.plays) } ?: "нет данных",
                            fontSize = 10.sp,
                            color = muted,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Компактная плашка «Сеансы»
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                Text(
                    text = "Сеансы",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = onSurface
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SessionStatCell(stats.sessionsCount.toString(), "всего", Modifier.weight(1f))
                    Box(Modifier.width(1.dp).height(24.dp).background(surfaceVariant))
                    SessionStatCell(formatCompactDuration(stats.avgSessionMs), "ср. длит.", Modifier.weight(1f).padding(start = 10.dp))
                    Box(Modifier.width(1.dp).height(24.dp).background(surfaceVariant))
                    SessionStatCell(formatCompactDuration(stats.longestSessionMs), "макс.", Modifier.weight(1f).padding(start = 10.dp))
                }
            }
        }

        // Компактная тепловая карта «Когда вы слушаете» (7 дней × 6 слотов)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = surface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Когда вы слушаете",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface
                    )
                    Text(
                        text = selectedPeriod.subtitle.uppercase(Locale.getDefault()),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = muted
                    )
                }
                Spacer(Modifier.height(6.dp))
                val slotLabels = remember { listOf("Ночь", "Рассв.", "Утро", "День", "Вечер", "Ночь") }
                val dayLabels = remember { listOf("П", "В", "С", "Ч", "П", "С", "В") }

                Row(modifier = Modifier.fillMaxWidth()) {
                    Spacer(Modifier.width(18.dp))
                    slotLabels.forEach { label ->
                        Text(
                            text = label,
                            fontSize = 9.sp,
                            color = muted,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (r in 0..6) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = dayLabels[r],
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(14.dp)
                            )
                            for (c in 0..5) {
                                val intensity = stats.heatmap.getOrNull(r)?.getOrNull(c) ?: 0f
                                val cellColor = when {
                                    intensity <= 0.01f -> surfaceVariant.copy(alpha = 0.55f)
                                    isGlitch -> if (intensity > 0.7f) Color.White else GlitchCyan.copy(alpha = 0.25f + intensity * 0.65f)
                                    else -> primary.copy(alpha = 0.18f + intensity * 0.82f)
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(17.dp)
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(cellColor)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Компактный «Топ треков»
        if (stats.topTracks.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Топ треков",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = onSurface
                        )
                        Text(
                            text = "ПРОСЛУШИВАНИЙ",
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = muted
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    stats.topTracks.forEachIndexed { idx, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onPlayTrack(item.track) }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (idx == 0) primary else muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            StatsMiniCover(uri = item.track.albumArtUri, sizeDp = 34, cornerDp = 7)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.track.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.track.artist,
                                    fontSize = 10.5.sp,
                                    color = muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = item.plays.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (idx == 0) primary else onSurface
                            )
                        }
                    }
                }
            }
        }

        // Компактный «Топ альбомов» (горизонтальная лента)
        if (stats.topAlbums.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 10.dp)) {
                    Text(
                        text = "Топ альбомов",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        stats.topAlbums.forEach { album ->
                            Column(
                                modifier = Modifier
                                    .width(108.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPlayAlbum(album.albumKey) }
                            ) {
                                Box(modifier = Modifier.size(108.dp)) {
                                    StatsMiniCover(uri = album.coverUri, sizeDp = 108, cornerDp = 12)
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(6.dp)
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Играть альбом",
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = album.name,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatPlayCount(album.plays),
                                    fontSize = 10.sp,
                                    color = muted,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Компактные «Жанры» (кольцевые диаграммы как на фото)
        if (stats.topGenres.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 10.dp)) {
                    Text(
                        text = "Жанры",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        stats.topGenres.forEachIndexed { idx, g ->
                            Column(
                                modifier = Modifier.width(56.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier.size(46.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val strokePx = 4.dp.toPx()
                                        val inset = strokePx * 0.5f
                                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                                        drawArc(
                                            color = surfaceVariant,
                                            startAngle = 0f,
                                            sweepAngle = 360f,
                                            useCenter = false,
                                            topLeft = Offset(inset, inset),
                                            size = arcSize,
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                        )
                                        val sweep = (g.ratioToMax * 360f).coerceIn(22f, 360f)
                                        val arcColor = when {
                                            isGlitch && idx == 0 -> Color.White
                                            isGlitch && idx % 2 == 1 -> GlitchCyan
                                            isGlitch -> GlitchMagenta
                                            idx == 0 -> primary
                                            else -> primary.copy(alpha = (0.82f - idx * 0.10f).coerceAtLeast(0.40f))
                                        }
                                        drawArc(
                                            color = arcColor,
                                            startAngle = -90f,
                                            sweepAngle = sweep,
                                            useCenter = false,
                                            topLeft = Offset(inset, inset),
                                            size = arcSize,
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                        )
                                    }
                                    Text(
                                        text = g.plays.toString(),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = g.genre,
                                    fontSize = 10.sp,
                                    color = muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }

        // Компактная плашка «Профиль вкусов и DSP-анализ» (открывает TasteProfileDialog)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = surface,
            modifier = Modifier
                .fillMaxWidth()
                .chromaticSplitShape(isGlitch, RoundedCornerShape(16.dp), offsetDp = 1.6.dp, alpha = 0.65f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenTasteProfile)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Профиль вкусов и коррекция",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = onSurface
                        )
                        val dspLine = if (totalTracksCount > 0) {
                            if (isAnalyzing) "DSP-анализ (энергия/BPM/жанры): $analyzedCount из $totalTracksCount..."
                            else "Проанализировано DSP: $analyzedCount из $totalTracksCount · Нажмите для управления"
                        } else {
                            "Топы, лайки, временно пониженные треки и сброс"
                        }
                        Text(
                            text = dspLine,
                            fontSize = 10.5.sp,
                            color = muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isAnalyzing && totalTracksCount > 0) {
                    Spacer(Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (analyzedCount.toFloat() / totalTracksCount.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)),
                        color = primary,
                        trackColor = surfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SessionStatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StatsMiniCover(uri: Uri, sizeDp: Int, cornerDp: Int) {
    val context = LocalContext.current
    val decodePx = (sizeDp * 2).coerceIn(96, 256)
    val request = remember(uri, decodePx) {
        ImageRequest.Builder(context)
            .data(uri)
            .size(decodePx)
            .allowRgb565(true)
            .crossfade(false)
            .build()
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(cornerDp.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size((sizeDp * 0.45f).dp)
        )
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

// ==================== Диалог 1: «Настроить» (пульт управления текущим потоком) ====================

@Composable
fun WaveSettingsDialog(
    settings: WaveSettings,
    folders: List<MusicFolder>,
    playlists: List<UserPlaylist>,
    onUpdateSettings: (WaveSettings) -> Unit,
    onRefreshWave: () -> Unit,
    onDismiss: () -> Unit
) {
    val isGlitch = LocalIsGlitchTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Tune, null, tint = primary)
                Spacer(Modifier.width(10.dp))
                ChromaticGlitchText(
                    text = "Настройка потока",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = onSurface,
                    enabled = isGlitch,
                    offsetDp = 1.2.dp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. Характер потока (Знакомое / Баланс / Открытия)
                WaveSectionLabel("Характер потока")
                WaveSegmentedRow(
                    items = WaveCharacter.entries,
                    selected = settings.character,
                    label = { it.title },
                    onSelect = { onUpdateSettings(settings.copy(character = it)) }
                )

                // 2. Энергия и темп (использует локальный DSP-анализ)
                WaveSectionLabel("Энергия и темп (DSP)")
                WaveSegmentedRow(
                    items = WaveEnergyFilter.entries,
                    selected = settings.energyFilter,
                    label = { it.title },
                    onSelect = { onUpdateSettings(settings.copy(energyFilter = it)) }
                )

                // 3. Анти-повтор
                WaveSectionLabel("Анти-повтор")
                WaveSegmentedRow(
                    items = WaveRepeatGuard.entries,
                    selected = settings.repeatGuard,
                    label = { it.title },
                    onSelect = { onUpdateSettings(settings.copy(repeatGuard = it)) }
                )

                // 4. Режим волны
                WaveSectionLabel("Режим волны")
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    WaveMode.entries.forEach { mode ->
                        val icon: ImageVector = when (mode) {
                            WaveMode.MIX -> Icons.Rounded.AutoAwesome
                            WaveMode.FAVORITES -> Icons.Rounded.Favorite
                            WaveMode.DISCOVERY -> Icons.Rounded.Explore
                            WaveMode.RECENT -> Icons.Rounded.NewReleases
                            WaveMode.SIMILAR -> Icons.Rounded.GraphicEq
                        }
                        val selected = mode == settings.mode
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) primary.copy(alpha = 0.14f) else Color.Transparent)
                                .clickable { onUpdateSettings(settings.copy(mode = mode)) }
                                .padding(vertical = 7.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, tint = if (selected) primary else muted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(mode.title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                Text(mode.shortHint, style = MaterialTheme.typography.labelSmall, color = muted)
                            }
                            if (selected) Icon(Icons.Rounded.Check, null, tint = primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // 5. Источники: ограничить плейлистами
                if (playlists.isNotEmpty()) {
                    HorizontalDivider(color = surfaceVariant.copy(alpha = 0.6f))
                    WaveSectionLabel("Только из плейлистов (пусто = все)")
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        playlists.forEach { pl ->
                            val checked = pl.id in settings.onlyPlaylistIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val next = if (checked) settings.onlyPlaylistIds - pl.id else settings.onlyPlaylistIds + pl.id
                                        onUpdateSettings(settings.copy(onlyPlaylistIds = next))
                                    }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { c ->
                                        val next = if (c) settings.onlyPlaylistIds + pl.id else settings.onlyPlaylistIds - pl.id
                                        onUpdateSettings(settings.copy(onlyPlaylistIds = next))
                                    },
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Rounded.QueueMusic, null, tint = muted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(pl.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }

                // 6. Исключить папки (например, подкасты / диктофон)
                if (folders.size > 1) {
                    HorizontalDivider(color = surfaceVariant.copy(alpha = 0.6f))
                    WaveSectionLabel("Папки в волне (снимите галочку, чтобы исключить)")
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        folders.forEach { folder ->
                            val included = folder.path !in settings.excludedFolders
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        val next = if (included) settings.excludedFolders + folder.path else settings.excludedFolders - folder.path
                                        onUpdateSettings(settings.copy(excludedFolders = next))
                                    }
                                    .padding(vertical = 2.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = included,
                                    onCheckedChange = { inc ->
                                        val next = if (inc) settings.excludedFolders - folder.path else settings.excludedFolders + folder.path
                                        onUpdateSettings(settings.copy(excludedFolders = next))
                                    },
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Rounded.FolderOpen, null, tint = muted, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${folder.name} (${folder.tracks.size})",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = onRefreshWave,
                    modifier = Modifier
                        .fillMaxWidth()
                        .chromaticSplitShape(isGlitch, RoundedCornerShape(12.dp), offsetDp = 2.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Обновить поток сейчас")
                }

                if (settings.hasCustomFilters) {
                    TextButton(
                        onClick = { onUpdateSettings(WaveSettings(mode = settings.mode)) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Сбросить фильтры потока")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

@Composable
private fun WaveSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun <T> WaveSegmentedRow(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        items.forEach { item ->
            val sel = item == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onSelect(item) }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(item),
                    fontSize = 11.sp,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                    color = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ==================== Диалог 2: «Профиль вкусов» (мозг алгоритма и коррекция) ====================

@Composable
fun TasteProfileDialog(
    profile: TasteProfileSnapshot,
    analyzedCount: Int,
    totalTracksCount: Int,
    isAnalyzing: Boolean,
    onRestoreDownvoted: (Long) -> Unit,
    onRemoveLiked: (Long) -> Unit,
    onRescanAudioProfiles: () -> Unit,
    onResetStats: () -> Unit,
    onOpenMusicPassport: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val isGlitch = LocalIsGlitchTheme.current
    val primary = MaterialTheme.colorScheme.primary
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Psychology, null, tint = primary)
                Spacer(Modifier.width(10.dp))
                ChromaticGlitchText(
                    text = "Профиль вкусов",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = onSurface,
                    enabled = isGlitch,
                    offsetDp = 1.2.dp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Сводка обучения модели
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Изучено треков: ${profile.studiedTracksCount} · Дослушиваемость: ${profile.avgCompletionPercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = primary
                        )
                        profile.favoriteTimeSlotLabel?.let { slot ->
                            Text(
                                text = "Пик прослушиваний: $slot",
                                style = MaterialTheme.typography.bodySmall,
                                color = muted
                            )
                        }
                        Text(
                            text = if (isAnalyzing) "DSP-скан аудио (энергия/BPM/жанры): $analyzedCount / $totalTracksCount..."
                            else "DSP-база аудио: $analyzedCount из $totalTracksCount треков",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }

                // Топ-артисты в профиле вкусов
                if (profile.topArtists.isNotEmpty()) {
                    WaveSectionLabel("Любимые исполнители")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        profile.topArtists.forEachIndexed { idx, artist ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${idx + 1}.", style = MaterialTheme.typography.labelMedium, color = muted, modifier = Modifier.width(20.dp))
                                Text(artist.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(formatPlayCount(artist.plays), style = MaterialTheme.typography.labelSmall, color = primary)
                            }
                        }
                    }
                }

                if (onOpenMusicPassport != null) {
                    FilledTonalButton(
                        onClick = onOpenMusicPassport,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Паспорт меломана (PNG-визитка)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                }

                // Лайкнутые треки («Больше такого»)
                if (profile.likedTracks.isNotEmpty()) {
                    HorizontalDivider(color = surfaceVariant.copy(alpha = 0.6f))
                    WaveSectionLabel("Любимые в волне (${profile.likedTracks.size})")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        profile.likedTracks.take(8).forEach { track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(surfaceVariant.copy(alpha = 0.35f))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Favorite, null, tint = primary, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(track.artist, fontSize = 10.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                TextButton(onClick = { onRemoveLiked(track.id) }) {
                                    Text("Убрать", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                // Временно пониженные треки (с процентом восстановления веса)
                HorizontalDivider(color = surfaceVariant.copy(alpha = 0.6f))
                WaveSectionLabel("Временно понижены (${profile.downvotedTracks.size})")
                if (profile.downvotedTracks.isEmpty()) {
                    Text(
                        text = "Нет пониженных треков. Нажмите «Показывать реже» на карточке волны — вес трека снизится и плавно восстановится за ${DOWNVOTE_RECOVERY_DAYS.toInt()} дней.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        profile.downvotedTracks.forEach { info ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(surfaceVariant.copy(alpha = 0.45f))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(info.track.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "Восстановлен на ${info.recoveryPercent}% · ~${info.daysRemaining} дн.",
                                        fontSize = 10.sp,
                                        color = muted
                                    )
                                }
                                TextButton(onClick = { onRestoreDownvoted(info.track.id) }) {
                                    Icon(Icons.Rounded.Restore, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(3.dp))
                                    Text("Вернуть", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = surfaceVariant.copy(alpha = 0.6f))

                OutlinedButton(
                    onClick = onRescanAudioProfiles,
                    enabled = !isAnalyzing,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isAnalyzing) "Идёт DSP-сканирование..." else "Пересканировать аудио (DSP + теги)")
                }

                if (profile.studiedTracksCount > 0 || profile.downvotedTracks.isNotEmpty() || profile.likedTracks.isNotEmpty()) {
                    OutlinedButton(
                        onClick = onResetStats,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Сбросить историю и статистику")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Готово") } }
    )
}

// ==================== Форматирование для статистики ====================

private fun formatListeningDurationSplit(ms: Long): Pair<String, String> {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    return if (totalMin >= 60L) {
        val hours = totalMin / 60L
        hours.toString() to "ч"
    } else {
        totalMin.toString() to "мин"
    }
}

private fun formatCompactDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val totalMin = totalSec / 60L
    val hours = totalMin / 60L
    val remMin = totalMin % 60L
    return when {
        hours > 0L && remMin > 0L -> "${hours}ч ${remMin}м"
        hours > 0L -> "${hours}ч"
        totalMin > 0L -> "${totalMin}м"
        totalSec > 0L -> "${totalSec}с"
        else -> "0м"
    }
}

private fun formatPlayCount(count: Int): String {
    val m100 = count % 100
    val m10 = count % 10
    val word = when {
        m100 in 11..14 -> "прослушиваний"
        m10 == 1 -> "прослушивание"
        m10 in 2..4 -> "прослушивания"
        else -> "прослушиваний"
    }
    return "$count $word"
}