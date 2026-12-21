package com.myplayer.app
import android.content.Context
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private const val PRE_ROLL_MS = 1800.0
private const val PERFECT_WINDOW_MS = 55.0
private const val GREAT_WINDOW_MS = 105.0
private const val GOOD_WINDOW_MS = 150.0
private const val MISS_WINDOW_MS = 180.0
private const val HOLD_TICK_MS = 125.0
private const val HOLD_EARLY_PERFECT_MS = 220.0
private const val HOLD_EARLY_GRACE_MS = 340.0

private enum class SekaiScreenPhase { LOBBY, ANALYZING, PLAYING, RESULTS }

internal enum class HitJudgment(val label: String, val color: Color, val accuracyWeight: Float, val basePoints: Int) {
    PERFECT("PERFECT", Color(0xFF39E5FF), 1.0f, 1000),
    GREAT("GREAT", Color(0xFFFF7AD9), 0.75f, 700),
    GOOD("GOOD", Color(0xFF69E050), 0.45f, 400),
    MISS("MISS", Color(0xFF9EA5B0), 0.0f, 0)
}

internal enum class NotePlayState { PENDING, HOLDING, HIT, MISSED }

internal class RuntimeNote(
    val note: SekaiNote,
    var doublePartnerLane: Int = -1,
    var state: NotePlayState = NotePlayState.PENDING,
    var nextHoldTickMs: Double = note.startTimeMs + HOLD_TICK_MS
)

internal data class HitRipple(val lane: Int, val color: Color, val createdRealMs: Long)

internal data class SekaiHudSnapshot(
    val score: Int = 0,
    val combo: Int = 0,
    val accuracy: Float = 100f,
    val lastJudgment: HitJudgment? = null,
    val lastTimingHint: String? = null,
    val judgmentNonce: Int = 0,
    val countdownSec: Int = 3,
    val progress: Float = 0f
)

internal data class SekaiGameResult(
    val track: AudioTrack, val difficulty: SekaiDifficulty, val score: Int, val accuracy: Float,
    val maxCombo: Int, val perfectCount: Int, val greatCount: Int, val goodCount: Int, val missCount: Int,
    val rank: String, val isFullCombo: Boolean, val isAllPerfect: Boolean, val isNewRecord: Boolean,
    val avgTimingOffsetMs: Int = 0
)

internal class SekaiGameplayEngine(val chart: SekaiChart, val audioOffsetMs: Int) {
    val runtimeNotes: Array<RuntimeNote> = Array(chart.notes.size) { RuntimeNote(chart.notes[it]) }
    val lanePressCount = IntArray(4)
    val ripples = ArrayList<HitRipple>(24)

    var songTimeMs: Double = -PRE_ROLL_MS
    var scanStartIndex: Int = 0

    var score: Int = 0
    var combo: Int = 0
    var maxCombo: Int = 0
    var perfectCount: Int = 0
    var greatCount: Int = 0
    var goodCount: Int = 0
    var missCount: Int = 0
    var totalJudged: Int = 0
    var accuracySum: Float = 0f

    var lastJudgment: HitJudgment? = null
    var lastTimingHint: String? = null
    var judgmentNonce: Int = 0
    var timingDeltaSumMs: Double = 0.0
    var timingDeltaCount: Int = 0
    var hudDirty: Boolean = true
    private var lastProgressBucket: Int = -1
    private var lastCountdownSec: Int = 3

    init {
        var i = 0
        while (i + 1 < runtimeNotes.size) {
            val a = runtimeNotes[i]
            val b = runtimeNotes[i + 1]
            if (a.note.isDouble && b.note.isDouble &&
                a.note.type == SekaiNoteType.TAP && b.note.type == SekaiNoteType.TAP &&
                a.note.startTimeMs == b.note.startTimeMs
            ) {
                a.doublePartnerLane = b.note.lane
                i += 2
            } else {
                i++
            }
        }
    }

    val accuracyPercent: Float
        get() = if (totalJudged == 0) 100f else (accuracySum / totalJudged.toFloat()) * 100f

    fun isLanePressed(lane: Int): Boolean = lanePressCount[lane] > 0
    fun clearPressedLanes() { for (i in 0..3) lanePressCount[i] = 0 }
    private fun judgedTimeMs(): Double = songTimeMs - audioOffsetMs.toDouble()

    fun onLaneDown(lane: Int, nowRealMs: Long): HitJudgment? {
        lanePressCount[lane]++
        val jt = judgedTimeMs()
        var bestCandidate: RuntimeNote? = null
        var bestDiff = Double.MAX_VALUE

        for (i in scanStartIndex until runtimeNotes.size) {
            val rn = runtimeNotes[i]
            val diff = rn.note.startTimeMs.toDouble() - jt
            if (diff > MISS_WINDOW_MS) break
            if (rn.state != NotePlayState.PENDING || rn.note.lane != lane) continue
            val absDiff = abs(diff)
            if (absDiff <= MISS_WINDOW_MS && absDiff < bestDiff) {
                bestDiff = absDiff
                bestCandidate = rn
            }
        }

        val target = bestCandidate ?: return null
        val signedDiffMs = jt - target.note.startTimeMs.toDouble()
        val judgment = when {
            bestDiff <= PERFECT_WINDOW_MS -> HitJudgment.PERFECT
            bestDiff <= GREAT_WINDOW_MS -> HitJudgment.GREAT
            bestDiff <= GOOD_WINDOW_MS -> HitJudgment.GOOD
            else -> HitJudgment.MISS
        }

        if (judgment == HitJudgment.MISS) {
            target.state = NotePlayState.MISSED
            lastTimingHint = null
            registerJudgment(HitJudgment.MISS, lane, nowRealMs, addRipple = false)
        } else {
            timingDeltaSumMs += signedDiffMs
            timingDeltaCount++
            lastTimingHint = when {
                signedDiffMs < -PERFECT_WINDOW_MS -> "EARLY"
                signedDiffMs > PERFECT_WINDOW_MS -> "LATE"
                else -> null
            }
            if (target.note.type == SekaiNoteType.HOLD) {
                target.state = NotePlayState.HOLDING
                target.nextHoldTickMs = target.note.startTimeMs + HOLD_TICK_MS
            } else {
                target.state = NotePlayState.HIT
            }
            registerJudgment(judgment, lane, nowRealMs, addRipple = true)
        }
        return judgment
    }

    fun onLaneUp(lane: Int, nowRealMs: Long) {
        lanePressCount[lane] = (lanePressCount[lane] - 1).coerceAtLeast(0)
        if (lanePressCount[lane] > 0) return

        val jt = judgedTimeMs()
        for (i in scanStartIndex until runtimeNotes.size) {
            val rn = runtimeNotes[i]
            if (rn.note.startTimeMs.toDouble() > jt + 350.0) break
            // Если слайд уже автоматически завершился (HIT), позднее отпускание пальца вообще не штрафуется
            if (rn.state == NotePlayState.HOLDING && rn.note.lane == lane) {
                val totalHold = (rn.note.endTimeMs - rn.note.startTimeMs).coerceAtLeast(1L).toDouble()
                val remaining = rn.note.endTimeMs.toDouble() - jt
                val heldRatio = ((jt - rn.note.startTimeMs.toDouble()) / totalHold).coerceIn(0.0, 1.0)

                when {
                    remaining <= HOLD_EARLY_PERFECT_MS -> {
                        rn.state = NotePlayState.HIT
                        registerJudgment(HitJudgment.PERFECT, lane, nowRealMs, addRipple = true)
                    }
                    remaining <= HOLD_EARLY_GRACE_MS || heldRatio >= 0.75 -> {
                        rn.state = NotePlayState.HIT
                        registerJudgment(HitJudgment.GREAT, lane, nowRealMs, addRipple = true)
                    }
                    else -> {
                        rn.state = NotePlayState.MISSED
                        registerJudgment(HitJudgment.MISS, lane, nowRealMs, addRipple = false)
                    }
                }
            }
        }
    }

    fun update(nowRealMs: Long, inResumeGrace: Boolean = false) {
        val jt = judgedTimeMs()

        while (scanStartIndex < runtimeNotes.size) {
            val rn = runtimeNotes[scanStartIndex]
            val done = rn.state == NotePlayState.HIT ||
                    (rn.state == NotePlayState.MISSED && rn.note.endTimeMs.toDouble() < jt - 350.0)
            if (done) scanStartIndex++ else break
        }

        for (i in scanStartIndex until runtimeNotes.size) {
            val rn = runtimeNotes[i]
            if (rn.note.startTimeMs.toDouble() > jt + 2500.0) break

            when (rn.state) {
                NotePlayState.PENDING -> {
                    if (jt > rn.note.startTimeMs.toDouble() + MISS_WINDOW_MS) {
                        rn.state = NotePlayState.MISSED
                        lastTimingHint = null
                        registerJudgment(HitJudgment.MISS, rn.note.lane, nowRealMs, addRipple = false)
                    }
                }

                NotePlayState.HOLDING -> {
                    if (!isLanePressed(rn.note.lane)) {
                        if (inResumeGrace) continue
                        val remaining = rn.note.endTimeMs.toDouble() - jt
                        if (remaining <= HOLD_EARLY_GRACE_MS) {
                            rn.state = NotePlayState.HIT
                            lastTimingHint = null
                            registerJudgment(HitJudgment.PERFECT, rn.note.lane, nowRealMs, addRipple = true)
                        } else {
                            rn.state = NotePlayState.MISSED
                            lastTimingHint = null
                            registerJudgment(HitJudgment.MISS, rn.note.lane, nowRealMs, addRipple = false)
                        }
                    } else {
                        while (rn.nextHoldTickMs <= jt && rn.nextHoldTickMs < rn.note.endTimeMs.toDouble()) {
                            combo++
                            if (combo > maxCombo) maxCombo = combo
                            score += 180 + (combo.coerceAtMost(100) * 2)
                            ripples.add(HitRipple(rn.note.lane, Color(0xFF39E5B6), nowRealMs))
                            rn.nextHoldTickMs += HOLD_TICK_MS
                            hudDirty = true
                        }
                        // Концовка длинной ноты сама закрывается на PERFECT — отпускать вовремя не нужно!
                        if (jt >= rn.note.endTimeMs.toDouble()) {
                            rn.state = NotePlayState.HIT
                            lastTimingHint = null
                            registerJudgment(HitJudgment.PERFECT, rn.note.lane, nowRealMs, addRipple = true)
                        }
                    }
                }

                else -> Unit
            }
        }

        var rIdx = ripples.size - 1
        while (rIdx >= 0) {
            if (nowRealMs - ripples[rIdx].createdRealMs > 280L) ripples.removeAt(rIdx)
            rIdx--
        }

        val countdown = if (songTimeMs < 0.0) (((-songTimeMs) / 600.0).toInt() + 1).coerceIn(1, 3) else 0
        val progressBucket = ((songTimeMs / chart.durationMs.coerceAtLeast(1L).toDouble()) * 200.0).toInt().coerceIn(0, 200)
        if (countdown != lastCountdownSec || progressBucket != lastProgressBucket) {
            lastCountdownSec = countdown
            lastProgressBucket = progressBucket
            hudDirty = true
        }
    }

    fun consumeHudSnapshotIfDirty(): SekaiHudSnapshot? {
        if (!hudDirty) return null
        hudDirty = false
        return SekaiHudSnapshot(
            score = score, combo = combo, accuracy = accuracyPercent,
            lastJudgment = lastJudgment, lastTimingHint = lastTimingHint, judgmentNonce = judgmentNonce,
            countdownSec = lastCountdownSec, progress = (lastProgressBucket / 200f).coerceIn(0f, 1f)
        )
    }

    private fun registerJudgment(judgment: HitJudgment, lane: Int, nowRealMs: Long, addRipple: Boolean) {
        totalJudged++
        accuracySum += judgment.accuracyWeight
        lastJudgment = judgment
        judgmentNonce++
        hudDirty = true

        when (judgment) {
            HitJudgment.PERFECT -> { perfectCount++; combo++ }
            HitJudgment.GREAT -> { greatCount++; combo++ }
            HitJudgment.GOOD -> { goodCount++; combo++ }
            HitJudgment.MISS -> { missCount++; combo = 0 }
        }
        if (combo > maxCombo) maxCombo = combo
        if (judgment != HitJudgment.MISS) {
            score += (judgment.basePoints * (1f + combo.coerceAtMost(100) / 200f)).roundToInt()
            if (addRipple) ripples.add(HitRipple(lane, judgment.color, nowRealMs))
        }
    }

    fun buildResult(context: Context, track: AudioTrack): SekaiGameResult {
        val acc = accuracyPercent
        val rank = when { acc >= 95f && missCount == 0 -> "S"; acc >= 90f -> "A"; acc >= 80f -> "B"; acc >= 68f -> "C"; else -> "D" }
        val fc = missCount == 0 && totalJudged > 0
        val ap = fc && greatCount == 0 && goodCount == 0
        val avgOffset = if (timingDeltaCount > 0) (timingDeltaSumMs / timingDeltaCount.toDouble()).roundToInt() else 0
        val isNewBest = SekaiPrefsStorage.saveRecordIfBetter(context, track.id, chart.difficulty, score, acc, rank, fc, ap)
        val meta = "$rank • ${String.format(Locale.US, "%.1f%%", acc)}"
        GlobalLeaderboardManager.submitScore(context, LeaderboardGame.BAKA_SEKAI, score, meta)
        return SekaiGameResult(track, chart.difficulty, score, acc, maxCombo, perfectCount, greatCount, goodCount, missCount, rank, fc, ap, isNewBest, avgOffset)
    }
}

// Пропорция дорожки (ширина / высота) на планшетах: дорожка центрируется,
// а полосы не растягиваются на весь экран
private const val SEKAI_HIGHWAY_ASPECT_RATIO = 0.6f

@Composable
fun BakaSekaiScreen(
    tracks: List<AudioTrack>,
    initialTrack: AudioTrack?,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    gameTheme: GameTheme,
    gameSecondaryTheme: AppTheme,
    onSelectGameTheme: (GameTheme) -> Unit,
    onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onPauseMainMusic: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var phase by remember { mutableStateOf(SekaiScreenPhase.LOBBY) }
    var selectedTrack by remember { mutableStateOf(initialTrack ?: tracks.firstOrNull()) }
    var selectedDifficulty by remember { mutableStateOf(SekaiDifficulty.NORMAL) }
    var noteSpeed by remember { mutableFloatStateOf(SekaiPrefsStorage.getNoteSpeed(context)) }
    var audioOffsetMs by remember { mutableIntStateOf(SekaiPrefsStorage.getAudioOffsetMs(context)) }
    var laneKeys by remember { mutableStateOf(SekaiPrefsStorage.getLaneKeys(context)) }
    var capturingLane by remember { mutableIntStateOf(-1) }

    /** Новая клавиша дорожки: если она уже занята — дорожки меняются клавишами. */
    fun bindLaneKey(key: Key) {
        val lane = capturingLane
        capturingLane = -1
        if (lane < 0 || key == Key.Escape) return
        val next = laneKeys.toMutableList()
        val takenBy = next.indexOf(key)
        if (takenBy >= 0 && takenBy != lane) next[takenBy] = next[lane]
        next[lane] = key
        laneKeys = next
        SekaiPrefsStorage.saveLaneKeys(context, next)
    }

    var analyzeProgress by remember { mutableFloatStateOf(0f) }
    var activeChart by remember { mutableStateOf<SekaiChart?>(null) }
    var gameResult by remember { mutableStateOf<SekaiGameResult?>(null) }
    var playSessionNonce by remember { mutableIntStateOf(0) }
    var isTrackPickerOpen by remember { mutableStateOf(false) }

    fun launchSong() {
        val track = selectedTrack ?: return
        onPauseMainMusic()
        analyzeProgress = 0.02f
        phase = SekaiScreenPhase.ANALYZING
        scope.launch {
            val chart = RhythmChartGenerator.generateOrLoadChart(context, track, selectedDifficulty) { analyzeProgress = it }
            activeChart = chart
            playSessionNonce++
            phase = SekaiScreenPhase.PLAYING
        }
    }

    BackHandler {
        when (phase) {
            SekaiScreenPhase.LOBBY -> onClose()
            SekaiScreenPhase.ANALYZING, SekaiScreenPhase.RESULTS -> phase = SekaiScreenPhase.LOBBY
            SekaiScreenPhase.PLAYING -> Unit
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .keyCapture(active = capturingLane >= 0) { event -> bindLaneKey(event.key) },
        color = MaterialTheme.colorScheme.background
    ) {
        when (phase) {
            SekaiScreenPhase.LOBBY -> SekaiLobbyView(
                tracks, selectedTrack, selectedDifficulty, noteSpeed, audioOffsetMs, playSessionNonce,
                appTheme = appTheme,
                amoledBlack = amoledBlack,
                gameTheme = gameTheme,
                gameSecondaryTheme = gameSecondaryTheme,
                onSelectGameTheme = onSelectGameTheme,
                onSelectGameSecondaryTheme = onSelectGameSecondaryTheme,
                onSelectDifficulty = { selectedDifficulty = it },
                onChangeNoteSpeed = { noteSpeed = it; SekaiPrefsStorage.saveNoteSpeed(context, it) },
                onChangeAudioOffset = { audioOffsetMs = it; SekaiPrefsStorage.saveAudioOffsetMs(context, it) },
                laneKeys = laneKeys, capturingLane = capturingLane, onCaptureLane = { capturingLane = it },
                onOpenTrackPicker = { isTrackPickerOpen = true },
                onStartGame = ::launchSong,
                onClose = onClose
            )

            SekaiScreenPhase.ANALYZING -> SekaiAnalyzingView(selectedTrack, selectedDifficulty, analyzeProgress) { phase = SekaiScreenPhase.LOBBY }

            SekaiScreenPhase.PLAYING -> {
                val track = selectedTrack; val chart = activeChart
                if (track != null && chart != null) {
                    SekaiGameplayView(
                        playSessionNonce, track, chart, noteSpeed, audioOffsetMs, laneKeys,
                        appTheme, amoledBlack, gameTheme, gameSecondaryTheme,
                        onFinish = { gameResult = it; phase = SekaiScreenPhase.RESULTS },
                        onRestart = { playSessionNonce++ },
                        onExitToLobby = { phase = SekaiScreenPhase.LOBBY }
                    )
                } else phase = SekaiScreenPhase.LOBBY
            }

            SekaiScreenPhase.RESULTS -> {
                val res = gameResult
                if (res != null) {
                    SekaiResultsView(res, onReplay = { playSessionNonce++; phase = SekaiScreenPhase.PLAYING }, onBackToLobby = { phase = SekaiScreenPhase.LOBBY })
                } else phase = SekaiScreenPhase.LOBBY
            }
        }
    }

    if (isTrackPickerOpen) {
        SekaiTrackPickerDialog(tracks, selectedTrack?.id, onSelect = { selectedTrack = it; isTrackPickerOpen = false }, onDismiss = { isTrackPickerOpen = false })
    }
}

@Composable
private fun SekaiLobbyView(
    tracks: List<AudioTrack>, selectedTrack: AudioTrack?, selectedDifficulty: SekaiDifficulty,
    noteSpeed: Float, audioOffsetMs: Int, refreshKey: Int,
    laneKeys: List<Key>, capturingLane: Int, onCaptureLane: (Int) -> Unit,
    appTheme: AppTheme, amoledBlack: Boolean,
    gameTheme: GameTheme, gameSecondaryTheme: AppTheme,
    onSelectGameTheme: (GameTheme) -> Unit, onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onSelectDifficulty: (SekaiDifficulty) -> Unit, onChangeNoteSpeed: (Float) -> Unit,
    onChangeAudioOffset: (Int) -> Unit, onOpenTrackPicker: () -> Unit,
    onStartGame: () -> Unit, onClose: () -> Unit
) {
    val context = LocalContext.current
    AdaptiveContentContainer(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(modifier = Modifier.adaptiveContentWidth().fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Закрыть") }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Baka Sekai", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("4 клавиши • Тапы и прямые слайды", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                GameMenuIconButton(
                    currentTheme = gameTheme,
                    currentSecondaryTheme = gameSecondaryTheme,
                    amoledBlack = amoledBlack,
                    onSelectTheme = onSelectGameTheme,
                    onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                    tint = MaterialTheme.colorScheme.primary,
                    leaderboardGame = LeaderboardGame.BAKA_SEKAI
                )
            }
            Spacer(Modifier.height(10.dp))

            if (tracks.isEmpty() || selectedTrack == null) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text("В медиатеке пока нет треков для генерации карты.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                return@Column
            }

            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Surface(
                    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).clickable(onClick = onOpenTrackPicker)
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(modifier = Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(30.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            AsyncImage(selectedTrack.albumArtUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(selectedTrack.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(selectedTrack.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            Text("Нажмите, чтобы выбрать другой трек", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Icon(Icons.Rounded.SwapHoriz, "Сменить трек", tint = MaterialTheme.colorScheme.primary)
                    }
                }

                Text("Сложность", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SekaiDifficulty.entries.chunked(2).forEach { rowItems ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            rowItems.forEach { diff ->
                                val isSelected = diff == selectedDifficulty
                                val record = remember(selectedTrack.id, diff, refreshKey) { SekaiPrefsStorage.getRecord(context, selectedTrack.id, diff) }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isSelected) diff.badgeColor.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) diff.badgeColor else MaterialTheme.colorScheme.surfaceVariant),
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable { onSelectDifficulty(diff) }
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(diff.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = diff.badgeColor)
                                            Text(diff.levelLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        if (record.bestScore > 0) {
                                            val badge = when { record.allPerfect -> "AP"; record.fullCombo -> "FC"; else -> record.bestRank }
                                            Text("$badge • ${record.bestScore} (${String.format(Locale.US, "%.1f%%", record.bestAccuracy)})", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        } else {
                                            Text("Нет рекорда", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Скорость нот", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(String.format(Locale.US, "%.1f", noteSpeed), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(value = noteSpeed, onValueChange = { onChangeNoteSpeed((it * 2f).roundToInt() / 2f) }, valueRange = 5.0f..12.0f)

                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Сдвиг звука (Bluetooth)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(if (audioOffsetMs > 0) "+${audioOffsetMs} мс" else "${audioOffsetMs} мс", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(value = audioOffsetMs.toFloat(), onValueChange = { onChangeAudioOffset(((it / 10f).roundToInt()) * 10) }, valueRange = -200f..200f)
                        Text("Если ноты идут раньше звука в Bluetooth-наушниках — сдвиньте ползунок в плюс (+50..+150 мс).", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        if (AppPlatform.current.handlesGameKeys) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 4.dp))
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("Клавиши дорожек", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Spacer(Modifier.weight(1f))
                                laneKeys.forEachIndexed { lane, key ->
                                    SekaiKeyChip(
                                        label = keyLabel(key),
                                        waiting = capturingLane == lane,
                                        modifier = Modifier.testTag("sekai-key-$lane")
                                    ) {
                                        onCaptureLane(if (capturingLane == lane) -1 else lane)
                                    }
                                }
                            }
                            Text(
                                text = if (capturingLane >= 0) "Нажмите клавишу для дорожки ${capturingLane + 1}. Esc — отмена." else "Клик по клавише переназначает её.",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (capturingLane >= 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(onClick = onStartGame, modifier = Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(18.dp)) {
                Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(8.dp))
                Text("ИГРАТЬ (${selectedDifficulty.title})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SekaiAnalyzingView(track: AudioTrack?, difficulty: SekaiDifficulty, progress: Float, onCancel: () -> Unit) {
    Column(modifier = Modifier.adaptiveContentWidth().fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (track != null) {
            Box(modifier = Modifier.size(130.dp).clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(54.dp), tint = MaterialTheme.colorScheme.primary)
                AsyncImage(track.albumArtUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(20.dp))
            Text(track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text("${difficulty.title} • 4 клавиши", style = MaterialTheme.typography.labelLarge, color = difficulty.badgeColor)
        }
        Spacer(Modifier.height(28.dp))
        LinearProgressIndicator(progress = { progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(0.8f).height(6.dp).clip(RoundedCornerShape(50)))
        Spacer(Modifier.height(10.dp))
        Text("Анализ ритма... ${(progress * 100f).roundToInt()}%", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        TextButton(onClick = onCancel) { Text("Отмена") }
    }
}

/** Движок текущей партии: проверке нужно заглянуть в него снаружи. */
internal object SekaiSession {
    @Volatile
    var engine: SekaiGameplayEngine? = null
}

@Composable
private fun SekaiGameplayView(
    sessionKey: Int, track: AudioTrack, chart: SekaiChart, noteSpeed: Float, audioOffsetMs: Int,
    laneKeys: List<Key>,
    appTheme: AppTheme, amoledBlack: Boolean, gameTheme: GameTheme, gameSecondaryTheme: AppTheme,
    onFinish: (SekaiGameResult) -> Unit, onRestart: () -> Unit, onExitToLobby: () -> Unit
) {
    val context = LocalContext.current
    val engine = remember(sessionKey, chart) { SekaiGameplayEngine(chart, audioOffsetMs) }
    DisposableEffect(engine) {
        // текущая партия видна снаружи: проверке нужно заглянуть в её движок
        SekaiSession.engine = engine
        onDispose { if (SekaiSession.engine === engine) SekaiSession.engine = null }
    }
    val haptic = LocalHapticFeedback.current
    var isPaused by remember(sessionKey) { mutableStateOf(false) }
    var songFinished by remember(sessionKey) { mutableStateOf(false) }

    // Читается ТОЛЬКО в Draw-фазе Canvas — экран не пересобирается!
    val canvasFrameTick = remember(sessionKey) { mutableLongStateOf(0L) }
    var hudSnapshot by remember(sessionKey) { mutableStateOf(SekaiHudSnapshot()) }

    val audioPlayer = remember(sessionKey, track.id) {
        AppPlatform.current.createInProcessPlayer(context).apply {
            setMediaItems(listOf(TransportItem.fromUri(track.uri)), 0, 0L)
            prepare()
        }
    }

    var audioStarted by remember(sessionKey) { mutableStateOf(false) }
    var resumeGraceUntilMs by remember(sessionKey) { mutableLongStateOf(0L) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(audioPlayer) {
        val listener = object : PlayerTransport.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == PlayerTransport.STATE_ENDED && !songFinished) songFinished = true
            }
        }
        audioPlayer.addListener(listener)

        val lifecycle = lifecycleOwner.lifecycle
        val lifecycleObs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && !songFinished) {
                isPaused = true; audioPlayer.pause(); engine.clearPressedLanes()
            }
        }
        lifecycle.addObserver(lifecycleObs)

        onDispose {
            lifecycle.removeObserver(lifecycleObs)
            audioPlayer.removeListener(listener)
            audioPlayer.release()
        }
    }

    fun togglePause() {
        isPaused = !isPaused
        if (isPaused) { audioPlayer.pause(); engine.clearPressedLanes() }
        else if (audioStarted) {
            resumeGraceUntilMs = SystemClock.elapsedRealtime() + 450L
            audioPlayer.play()
        }
    }

    BackHandler(enabled = !songFinished) { togglePause() }

    LaunchedEffect(songFinished) {
        if (songFinished) onFinish(engine.buildResult(context, track))
    }

    // Монотонные 60/120 FPS часы на Double со сглаженной EMA-синхронизацией к ExoPlayer
    LaunchedEffect(sessionKey, isPaused) {
        if (isPaused) {
            audioPlayer.pause()
            engine.clearPressedLanes()
            return@LaunchedEffect
        }
        if (audioStarted && !songFinished) {
            resumeGraceUntilMs = SystemClock.elapsedRealtime() + 450L
            audioPlayer.play()
        }

        var lastFrameNanos = 0L
        var filteredDriftMs = 0.0
        while (isActive && !songFinished) {
            withFrameNanos { frameNanos ->
                val nowRealMs = SystemClock.elapsedRealtime()
                val dtMs = if (lastFrameNanos == 0L) 0.0 else ((frameNanos - lastFrameNanos) / 1_000_000.0).coerceIn(0.0, 34.0)
                lastFrameNanos = frameNanos

                if (!audioStarted) {
                    engine.songTimeMs += dtMs
                    if (engine.songTimeMs >= 0.0) {
                        engine.songTimeMs = 0.0
                        audioStarted = true
                        filteredDriftMs = 0.0
                        audioPlayer.play()
                    }
                } else {
                    if (audioPlayer.playbackState != PlayerTransport.STATE_BUFFERING) {
                        val prevTime = engine.songTimeMs
                        var stepMs = dtMs

                        if (audioPlayer.isPlaying) {
                            val playerPos = audioPlayer.currentPosition.toDouble()
                            if (playerPos > 0.0 || prevTime > 300.0) {
                                val rawDrift = playerPos - (prevTime + dtMs)
                                filteredDriftMs = filteredDriftMs * 0.90 + rawDrift * 0.10
                                when {
                                    filteredDriftMs > 380.0 -> {
                                        stepMs = (playerPos - prevTime).coerceAtLeast(dtMs)
                                        filteredDriftMs = 0.0
                                    }
                                    filteredDriftMs < -380.0 -> {
                                        stepMs = dtMs * 0.65
                                    }
                                    abs(filteredDriftMs) > 10.0 -> {
                                        stepMs = dtMs + (filteredDriftMs * 0.015).coerceIn(-dtMs * 0.14, dtMs * 0.18)
                                    }
                                }
                            }
                        }

                        // Строго монотонное время: ноты никогда не прыгают назад вверх
                        engine.songTimeMs = prevTime + stepMs.coerceAtLeast(0.0)
                    }

                    val totalDur = (audioPlayer.duration.takeIf { it > 0L } ?: chart.durationMs).toDouble()
                    if (engine.songTimeMs >= totalDur + 350.0) songFinished = true
                }

                engine.update(nowRealMs, nowRealMs < resumeGraceUntilMs)
                engine.consumeHudSnapshotIfDirty()?.let { hudSnapshot = it }
                canvasFrameTick.longValue = frameNanos
            }
        }
    }

    val approachMs = remember(noteSpeed) { (1650.0 - noteSpeed * 95.0).coerceIn(460.0, 1250.0) }
    val sekaiPalette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme) {
        gameTheme.sekaiPalette(appTheme, amoledBlack, gameSecondaryTheme)
    }
    val primaryColor = sekaiPalette.accent
    val bgColor = MaterialTheme.colorScheme.background

    Box(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys(onReleaseAll = { engine.clearPressedLanes() }) { event ->
                val lane = laneKeys.indexOf(event.key)
                when {
                    lane >= 0 -> {
                        if (!isPaused && !songFinished) {
                            if (event.type == KeyEventType.KeyDown) {
                                val hit = engine.onLaneDown(lane, SystemClock.elapsedRealtime())
                                if (hit != null && hit != HitJudgment.MISS) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            } else if (event.type == KeyEventType.KeyUp) {
                                engine.onLaneUp(lane, SystemClock.elapsedRealtime())
                            }
                        }
                        true
                    }
                    event.pressed(Key.P) -> {
                        if (!songFinished) togglePause()
                        true
                    }
                    else -> false
                }
            }
    ) {
        AsyncImage(track.albumArtUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.22f })
        Box(modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bgColor.copy(alpha = 0.88f), bgColor.copy(alpha = 0.72f), bgColor.copy(alpha = 0.94f)))))

        // На планшете дорожка вписывается в пропорцию и центрируется — ширина полос остаётся игровой
        AdaptiveGameStage(aspectRatio = SEKAI_HIGHWAY_ASPECT_RATIO, maxStageWidth = 640.dp) {
            SekaiHighwayCanvas(sessionKey, engine, canvasFrameTick, isPaused, approachMs, audioOffsetMs, sekaiPalette)
        }

        SekaiHudOverlay(
            trackTitle = track.title,
            difficulty = chart.difficulty,
            hud = hudSnapshot,
            primaryColor = primaryColor,
            keyHints = if (AppPlatform.current.handlesGameKeys) {
                laneKeys.mapIndexed { lane, key -> keyLabel(key) to "дорожка ${lane + 1}" } + ("P" to "пауза")
            } else {
                emptyList()
            },
            onPauseClick = {
                isPaused = true; audioPlayer.pause(); engine.clearPressedLanes()
            },
            onRestartClick = onRestart
        )

        if (isPaused) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)), contentAlignment = Alignment.Center) {
                Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth(0.82f)) {
                    Column(modifier = Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ПАУЗА", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = primaryColor)
                        Text(track.title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        Button(onClick = { isPaused = false }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Продолжить") }
                        OutlinedButton(onClick = onExitToLobby, modifier = Modifier.fillMaxWidth()) { Text("Выйти в меню") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SekaiHighwayCanvas(
    sessionKey: Int, engine: SekaiGameplayEngine, frameTickState: State<Long>,
    isPaused: Boolean, approachMs: Double, audioOffsetMs: Int, palette: SekaiThemePalette
) {
    val haptic = LocalHapticFeedback.current
    val sharedPath = remember { Path() }
    val primaryColor = palette.accent
    val keyColor = palette.keyColor
    val holdRibbonColor = palette.holdColor
    val doubleOutlineColor = palette.doubleColor
    val tapNoteColor = palette.tapColor

    Canvas(
        modifier = Modifier.fillMaxSize().pointerInput(sessionKey, isPaused) {
            if (isPaused) return@pointerInput
            val activePointers = HashMap<PointerId, Int>(8)

            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val nowMs = SystemClock.elapsedRealtime()
                    val w = size.width.toFloat().coerceAtLeast(1f)

                    for (change in event.changes) {
                        val id = change.id
                        if (change.pressed && !change.previousPressed) {
                            val lane = ((change.position.x / w) * 4f).toInt().coerceIn(0, 3)
                            activePointers[id] = lane
                            val hit = engine.onLaneDown(lane, nowMs)
                            if (hit != null && hit != HitJudgment.MISS) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            change.consume()
                        } else if (!change.pressed && change.previousPressed) {
                            val releasedLane = activePointers.remove(id)
                            if (releasedLane != null) engine.onLaneUp(releasedLane, nowMs)
                            change.consume()
                        }
                    }
                }
            }
        }
    ) {
        @Suppress("UNUSED_VARIABLE")
        val tick = frameTickState.value

        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        val topY = h * 0.14f
        val hitY = h * 0.83f
        val bottomY = h
        val topHalfW = w * 0.22f
        val hitHalfW = w * 0.47f

        // Мягкая, ровная перспектива — ноты падают плавным «дождём» без резкого рывка внизу
        val depthK = 1.15f
        val minDepth = 1f / (1f + depthK)
        fun project(linearP: Float): Float {
            val z = 1f - linearP
            val raw = 1f / (1f + z * depthK).coerceAtLeast(0.24f)
            return (raw - minDepth) / (1f - minDepth)
        }

        fun yAtProj(proj: Float): Float = topY + (hitY - topY) * proj
        fun halfWAtProj(proj: Float): Float = topHalfW + (hitHalfW - topHalfW) * proj
        fun laneX(laneEdge: Int, proj: Float): Float {
            val hw = halfWAtProj(proj)
            return (cx - hw) + (hw * 2f) * (laneEdge * 0.25f)
        }

        val bottomProj = (bottomY - topY) / (hitY - topY)
        val currentT = engine.songTimeMs - audioOffsetMs.toDouble()

        // 1. Полотно 3D-дорожки
        sharedPath.reset()
        sharedPath.moveTo(laneX(0, 0f), topY)
        sharedPath.lineTo(laneX(4, 0f), topY)
        sharedPath.lineTo(laneX(4, bottomProj), bottomY)
        sharedPath.lineTo(laneX(0, bottomProj), bottomY)
        sharedPath.close()
        drawPath(sharedPath, color = palette.highwayBg)

        // 2. Линии ритма по реальному BPM и фазе трека
        val beatIntervalMs = 60_000.0 / engine.chart.bpm.coerceIn(70f, 190f).toDouble()
        val beatPhaseMs = engine.chart.beatOffsetMs.toDouble()
        val firstK = floor((currentT - 150.0 - beatPhaseMs) / beatIntervalMs)
        var beatT = beatPhaseMs + firstK * beatIntervalMs
        val maxBeatT = currentT + approachMs
        while (beatT <= maxBeatT) {
            val linP = (1.0 - (beatT - currentT) / approachMs).toFloat()
            if (linP in 0.02f..1.12f) {
                val proj = project(linP)
                val y = yAtProj(proj)
                drawLine(palette.beatLineColor.copy(alpha = palette.beatLineColor.alpha * proj.coerceIn(0.2f, 1.2f)), Offset(laneX(0, proj), y), Offset(laneX(4, proj), y), 1.2.dp.toPx())
            }
            beatT += beatIntervalMs
        }

        // 3. Свечение нажатых дорожек
        for (lane in 0..3) {
            if (engine.isLanePressed(lane)) {
                val beamTopProj = 0.35f
                sharedPath.reset()
                sharedPath.moveTo(laneX(lane, beamTopProj), yAtProj(beamTopProj))
                sharedPath.lineTo(laneX(lane + 1, beamTopProj), yAtProj(beamTopProj))
                sharedPath.lineTo(laneX(lane + 1, bottomProj), bottomY)
                sharedPath.lineTo(laneX(lane, bottomProj), bottomY)
                sharedPath.close()
                drawPath(
                    path = sharedPath,
                    brush = Brush.verticalGradient(
                        listOf(Color.Transparent, keyColor.copy(alpha = 0.32f), keyColor.copy(alpha = 0.18f)),
                        startY = yAtProj(beamTopProj), endY = bottomY
                    )
                )
            }
        }

        // 4. Разделители 4 клавиш и внешние рельсы
        for (edge in 1..3) {
            drawLine(palette.dividerColor, Offset(laneX(edge, 0f), topY), Offset(laneX(edge, bottomProj), bottomY), 1.4.dp.toPx())
        }
        drawLine(palette.railColor.copy(alpha = 0.88f), Offset(laneX(0, 0f), topY), Offset(laneX(0, bottomProj), bottomY), 2.5.dp.toPx())
        drawLine(palette.railColor.copy(alpha = 0.88f), Offset(laneX(4, 0f), topY), Offset(laneX(4, bottomProj), bottomY), 2.5.dp.toPx())

        // 5. Линия попадания и 4 рецептора
        drawLine(primaryColor.copy(alpha = if (palette.isFlatSimple) 0.25f else 0.44f), Offset(laneX(0, 1f), hitY), Offset(laneX(4, 1f), hitY), 10.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.95f), Offset(laneX(0, 1f), hitY), Offset(laneX(4, 1f), hitY), 3.dp.toPx(), StrokeCap.Round)

        val padInset = 4.dp.toPx()
        for (lane in 0..3) {
            val pressed = engine.isLanePressed(lane)
            sharedPath.reset()
            sharedPath.moveTo(laneX(lane, 0.96f) + padInset, yAtProj(0.96f))
            sharedPath.lineTo(laneX(lane + 1, 0.96f) - padInset, yAtProj(0.96f))
            sharedPath.lineTo(laneX(lane + 1, 1.045f) - padInset, yAtProj(1.045f))
            sharedPath.lineTo(laneX(lane, 1.045f) + padInset, yAtProj(1.045f))
            sharedPath.close()
            drawPath(sharedPath, color = if (pressed) keyColor.copy(alpha = 0.58f) else palette.receptorBg)
            drawPath(sharedPath, color = if (pressed) Color.White else palette.receptorBorder, style = Stroke(1.5.dp.toPx()))
        }

        val notes = engine.runtimeNotes
        val maxVisibleTime = currentT + approachMs + 60.0
        val minVisibleTime = currentT - 260.0

        // 6. Соединительные полосы двойных нот
        for (i in engine.scanStartIndex until notes.size) {
            val rn = notes[i]
            if (rn.note.startTimeMs.toDouble() > maxVisibleTime) break
            if (rn.doublePartnerLane >= 0 && rn.state == NotePlayState.PENDING) {
                val linP = (1.0 - (rn.note.startTimeMs.toDouble() - currentT) / approachMs).toFloat()
                if (linP in 0.01f..1.14f) {
                    val proj = project(linP)
                    val y = yAtProj(proj)
                    val l1 = minOf(rn.note.lane, rn.doublePartnerLane)
                    val l2 = maxOf(rn.note.lane, rn.doublePartnerLane)
                    val x1 = (laneX(l1, proj) + laneX(l1 + 1, proj)) * 0.5f
                    val x2 = (laneX(l2, proj) + laneX(l2 + 1, proj)) * 0.5f
                    drawLine(doubleOutlineColor.copy(alpha = 0.72f), Offset(x1, y), Offset(x2, y), (2.5f + proj * 3f).dp.toPx())
                }
            }
        }

        // 7. Прямые слайды (HOLD)
        for (i in engine.scanStartIndex until notes.size) {
            val rn = notes[i]
            if (rn.note.startTimeMs.toDouble() > maxVisibleTime) break
            if (rn.note.type != SekaiNoteType.HOLD || rn.state == NotePlayState.HIT) continue
            if (rn.note.endTimeMs.toDouble() < minVisibleTime) continue

            val effectiveStart = if (rn.state == NotePlayState.HOLDING) maxOf(rn.note.startTimeMs.toDouble(), currentT) else rn.note.startTimeMs.toDouble()
            val startLinP = (1.0 - (effectiveStart - currentT) / approachMs).toFloat().coerceIn(0f, 1.15f)
            val endLinP = (1.0 - (rn.note.endTimeMs.toDouble() - currentT) / approachMs).toFloat().coerceIn(0f, 1.15f)
            if (startLinP <= endLinP) continue

            val pHead = project(startLinP)
            val pTail = project(endLinP)
            val yHead = yAtProj(pHead)
            val yTail = yAtProj(pTail)
            val insetHead = (laneX(rn.note.lane + 1, pHead) - laneX(rn.note.lane, pHead)) * 0.14f
            val insetTail = (laneX(rn.note.lane + 1, pTail) - laneX(rn.note.lane, pTail)) * 0.14f

            sharedPath.reset()
            sharedPath.moveTo(laneX(rn.note.lane, pTail) + insetTail, yTail)
            sharedPath.lineTo(laneX(rn.note.lane + 1, pTail) - insetTail, yTail)
            sharedPath.lineTo(laneX(rn.note.lane + 1, pHead) - insetHead, yHead)
            sharedPath.lineTo(laneX(rn.note.lane, pHead) + insetHead, yHead)
            sharedPath.close()

            val ribbonColor = when (rn.state) {
                NotePlayState.MISSED -> Color(0xFF707885).copy(alpha = 0.35f)
                NotePlayState.HOLDING -> holdRibbonColor.copy(alpha = 0.78f)
                else -> holdRibbonColor.copy(alpha = 0.56f)
            }
            drawPath(sharedPath, color = ribbonColor)
            drawPath(sharedPath, color = if (rn.state == NotePlayState.MISSED) Color.White.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.75f), style = Stroke(1.5.dp.toPx()))

            if (endLinP > 0.01f) {
                drawNoteCap(sharedPath, rn.note.lane, pTail, if (rn.state == NotePlayState.MISSED) Color(0xFF88909C) else holdRibbonColor, Color.White, ::laneX, ::yAtProj)
            }

            if (rn.state == NotePlayState.HOLDING) {
                val hx = (laneX(rn.note.lane, 1f) + laneX(rn.note.lane + 1, 1f)) * 0.5f
                drawCircle(holdRibbonColor.copy(alpha = 0.45f), 24.dp.toPx(), Offset(hx, hitY))
                drawCircle(Color.White, 12.dp.toPx(), Offset(hx, hitY), style = Stroke(3.dp.toPx()))
            } else if (startLinP in 0.01f..1.14f) {
                drawNoteCap(sharedPath, rn.note.lane, pHead, if (rn.state == NotePlayState.MISSED) Color(0xFF78808C) else holdRibbonColor, Color.White, ::laneX, ::yAtProj)
            }
        }

        // 8. Обычные ноты (TAP)
        for (i in engine.scanStartIndex until notes.size) {
            val rn = notes[i]
            if (rn.note.startTimeMs.toDouble() > maxVisibleTime) break
            if (rn.note.type != SekaiNoteType.TAP || rn.state == NotePlayState.HIT) continue
            if (rn.note.startTimeMs.toDouble() < minVisibleTime) continue

            val linP = (1.0 - (rn.note.startTimeMs.toDouble() - currentT) / approachMs).toFloat()
            if (linP !in 0.01f..1.15f) continue

            val proj = project(linP)
            val fill = when {
                rn.state == NotePlayState.MISSED -> Color(0xFF707885).copy(alpha = 0.45f)
                rn.note.isDouble -> doubleOutlineColor
                else -> tapNoteColor
            }
            drawNoteCap(sharedPath, rn.note.lane, proj, fill, Color.White.copy(alpha = 0.94f), ::laneX, ::yAtProj)
        }

        // 9. Вспышки попаданий
        val nowReal = SystemClock.elapsedRealtime()
        for (rIdx in 0 until engine.ripples.size) {
            val ripple = engine.ripples[rIdx]
            val age = ((nowReal - ripple.createdRealMs).toFloat() / 270f).coerceIn(0f, 1f)
            val rx = (laneX(ripple.lane, 1f) + laneX(ripple.lane + 1, 1f)) * 0.5f
            drawCircle(ripple.color.copy(alpha = (1f - age) * 0.78f), (14f + age * 36f).dp.toPx(), Offset(rx, hitY), style = Stroke((3.5f * (1f - age) + 1f).dp.toPx()))
        }
    }
}

@Composable
private fun SekaiHudOverlay(
    trackTitle: String,
    difficulty: SekaiDifficulty,
    hud: SekaiHudSnapshot,
    primaryColor: Color,
    keyHints: List<Pair<String, String>> = emptyList(),
    onPauseClick: () -> Unit,
    onRestartClick: () -> Unit
) {
    val judgeAlpha = remember { Animatable(0f) }
    val judgeScale = remember { Animatable(1f) }

    LaunchedEffect(hud.judgmentNonce) {
        if (hud.judgmentNonce > 0 && hud.lastJudgment != null) {
            judgeAlpha.snapTo(1f)
            judgeScale.snapTo(1.22f)
            judgeScale.animateTo(1f, tween(95))
            delay(240L)
            judgeAlpha.animateTo(0f, tween(180))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 6.dp)) {
            LinearProgressIndicator(
                progress = { hud.progress },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)),
                color = primaryColor, trackColor = Color.White.copy(alpha = 0.16f)
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPauseClick, modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))) {
                    Icon(Icons.Rounded.Pause, "Пауза", tint = Color.White)
                }
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = onRestartClick, modifier = Modifier.size(40.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.45f))) {
                    Icon(Icons.Rounded.Refresh, "Начать заново", tint = Color.White)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(trackTitle, style = MaterialTheme.typography.labelLarge, color = Color.White, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${difficulty.title} • 4K", style = MaterialTheme.typography.labelSmall, color = difficulty.badgeColor)
                    if (keyHints.isNotEmpty()) {
                        GameKeyHints(
                            hints = keyHints,
                            capColor = Color.Black.copy(alpha = 0.40f),
                            borderColor = Color.White.copy(alpha = 0.22f),
                            textColor = Color.White.copy(alpha = 0.72f)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(hud.score.toString().padStart(7, '0'), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(String.format(Locale.US, "%.2f%%", hud.accuracy), style = MaterialTheme.typography.labelSmall, color = primaryColor)
                }
            }
        }

        Column(modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 86.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (hud.countdownSec > 0) {
                Text(hud.countdownSec.toString(), fontSize = 54.sp, fontWeight = FontWeight.ExtraBold, color = primaryColor)
                Text("ПРИГОТОВЬСЯ", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
            } else {
                if (hud.combo >= 2) {
                    Text(hud.combo.toString(), fontSize = 46.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                    Text("COMBO", style = MaterialTheme.typography.labelSmall, color = primaryColor, letterSpacing = 2.sp)
                }
                val j = hud.lastJudgment
                if (j != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = j.label, fontSize = 22.sp, fontWeight = FontWeight.Black, color = j.color,
                        modifier = Modifier.graphicsLayer { scaleX = judgeScale.value; scaleY = judgeScale.value; alpha = judgeAlpha.value }
                    )
                    val timingHint = hud.lastTimingHint
                    if (timingHint != null) {
                        Text(
                            text = timingHint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (timingHint == "EARLY") Color(0xFF38BDF8) else Color(0xFFFF8C42),
                            modifier = Modifier.graphicsLayer { alpha = judgeAlpha.value }
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawNoteCap(
    path: Path, lane: Int, proj: Float, fillColor: Color, borderColor: Color,
    laneX: (Int, Float) -> Float, yAtProj: (Float) -> Float
) {
    val halfThick = 0.011f + proj * 0.018f
    val pTop = (proj - halfThick).coerceAtLeast(0f)
    val pBot = proj + halfThick
    val yTop = yAtProj(pTop)
    val yBot = yAtProj(pBot)
    val padTop = (laneX(lane + 1, pTop) - laneX(lane, pTop)) * 0.06f
    val padBot = (laneX(lane + 1, pBot) - laneX(lane, pBot)) * 0.06f

    path.reset()
    path.moveTo(laneX(lane, pTop) + padTop, yTop)
    path.lineTo(laneX(lane + 1, pTop) - padTop, yTop)
    path.lineTo(laneX(lane + 1, pBot) - padBot, yBot)
    path.lineTo(laneX(lane, pBot) + padBot, yBot)
    path.close()
    drawPath(path, color = fillColor)
    drawPath(path, color = borderColor, style = Stroke(width = (1.2f + proj * 1.4f).dp.toPx()))

    val midY = (yTop + yBot) * 0.5f
    val xL = laneX(lane, proj) + padBot * 2f
    val xR = laneX(lane + 1, proj) - padBot * 2f
    if (xR > xL) {
        drawLine(Color.White.copy(alpha = 0.85f), Offset(xL, midY), Offset(xR, midY), (1.2f + proj * 1.5f).dp.toPx(), StrokeCap.Round)
    }
}

/** Клавиша дорожки в лобби: клик запускает переназначение. */
@Composable
private fun SekaiKeyChip(label: String, waiting: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text = if (waiting) "…" else label,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        color = if (waiting) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (waiting) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

@Composable
private fun SekaiResultsView(result: SekaiGameResult, onReplay: () -> Unit, onBackToLobby: () -> Unit) {
    val rankColor = when (result.rank) {
        "S" -> Color(0xFFFFD54F); "A" -> Color(0xFF39E5FF); "B" -> Color(0xFF69E050)
        "C" -> Color(0xFFFF8C42); else -> Color(0xFFE63956)
    }

    Column(
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("РЕЗУЛЬТАТ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, letterSpacing = 2.sp)
            Spacer(Modifier.height(6.dp))
            Text(result.track.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${result.difficulty.title} • 4 клавиши", style = MaterialTheme.typography.labelMedium, color = result.difficulty.badgeColor)
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(112.dp).clip(CircleShape).background(rankColor.copy(alpha = 0.16f)).border(3.dp, rankColor, CircleShape),
                contentAlignment = Alignment.Center
            ) { Text(result.rank, fontSize = 54.sp, fontWeight = FontWeight.Black, color = rankColor) }

            Spacer(Modifier.height(10.dp))
            if (result.isAllPerfect || result.isFullCombo) {
                Row(
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(rankColor.copy(alpha = 0.2f)).padding(horizontal = 14.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.EmojiEvents, null, tint = rankColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (result.isAllPerfect) "ALL PERFECT!" else "FULL COMBO!", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = rankColor)
                }
                Spacer(Modifier.height(8.dp))
            }

            Text(result.score.toString(), fontSize = 36.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                text = buildString {
                    append(String.format(Locale.US, "Точность %.2f%% • Макс. комбо %d", result.accuracy, result.maxCombo))
                    if (result.avgTimingOffsetMs != 0) {
                        val sign = if (result.avgTimingOffsetMs > 0) "+" else ""
                        append(" • Ср. сдвиг: $sign${result.avgTimingOffsetMs} мс")
                    }
                    if (result.isNewRecord) append(" • НОВЫЙ РЕКОРД!")
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (result.isNewRecord) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(18.dp))
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ResultCountRow("PERFECT", result.perfectCount, HitJudgment.PERFECT.color)
                    ResultCountRow("GREAT", result.greatCount, HitJudgment.GREAT.color)
                    ResultCountRow("GOOD", result.goodCount, HitJudgment.GOOD.color)
                    ResultCountRow("MISS", result.missCount, HitJudgment.MISS.color)
                }
            }
        }

        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onReplay, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Играть снова", style = MaterialTheme.typography.titleMedium)
            }
            OutlinedButton(onClick = onBackToLobby, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(16.dp)) {
                Text("К выбору трека")
            }
        }
    }
}

@Composable
private fun ResultCountRow(label: String, count: Int, color: Color) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color)
        Text(count.toString(), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SekaiTrackPickerDialog(tracks: List<AudioTrack>, selectedTrackId: Long?, onSelect: (AudioTrack) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(tracks, query) {
        val q = query.trim()
        if (q.isEmpty()) tracks else tracks.filter { it.title.contains(q, true) || it.artist.contains(q, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("Выберите трек") },
        text = {
            Column {
                OutlinedTextField(value = query, onValueChange = { query = it }, placeholder = { Text("Поиск трека...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                LazyColumn(modifier = Modifier.fillMaxWidth().height(320.dp)) {
                    items(filtered, key = { "sekai_pick_${it.id}" }) { track ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelect(track) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.MusicNote, null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                AsyncImage(track.albumArtUri, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(track.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (track.id == selectedTrackId) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}
