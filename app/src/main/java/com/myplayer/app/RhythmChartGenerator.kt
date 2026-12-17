package com.myplayer.app
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.random.Random

enum class SekaiDifficulty(
    val title: String,
    val badgeColor: Color,
    val levelLabel: String,
    val minIntervalMs: Long,
    val sameHandMinGapMs: Long,
    val thresholdMultiplier: Float,
    val doubleChance: Float,
    val holdChance: Float,
    val allowTapDuringHold: Boolean,
    val maxNotesPerSecond: Float
) {
    EASY(
        title = "Easy",
        badgeColor = Color(0xFF69E050),
        levelLabel = "Lv. 7",
        minIntervalMs = 430L,
        sameHandMinGapMs = 460L,
        thresholdMultiplier = 1.62f,
        doubleChance = 0.0f,
        holdChance = 0.22f,
        allowTapDuringHold = false,
        maxNotesPerSecond = 2.3f
    ),
    NORMAL(
        title = "Normal",
        badgeColor = Color(0xFF39C5BB),
        levelLabel = "Lv. 14",
        minIntervalMs = 275L,
        sameHandMinGapMs = 310L,
        thresholdMultiplier = 1.38f,
        doubleChance = 0.08f,
        holdChance = 0.22f,
        allowTapDuringHold = false,
        maxNotesPerSecond = 3.8f
    ),
    HARD(
        title = "Hard",
        badgeColor = Color(0xFFF5C518),
        levelLabel = "Lv. 22",
        minIntervalMs = 175L,
        sameHandMinGapMs = 225L,
        thresholdMultiplier = 1.18f,
        doubleChance = 0.16f,
        holdChance = 0.20f,
        allowTapDuringHold = true,
        maxNotesPerSecond = 6.0f
    ),
    EXPERT(
        title = "Expert",
        badgeColor = Color(0xFFE63956),
        levelLabel = "Lv. 29",
        minIntervalMs = 115L,
        sameHandMinGapMs = 185L,
        thresholdMultiplier = 1.02f,
        doubleChance = 0.24f,
        holdChance = 0.16f,
        allowTapDuringHold = true,
        maxNotesPerSecond = 8.6f
    )
}

enum class SekaiNoteType {
    TAP,
    HOLD
}

data class SekaiNote(
    val id: Int,
    val lane: Int,            // Строго 0..3 (левый палец: 0..1, правый палец: 2..3)
    val type: SekaiNoteType,  // TAP или HOLD (прямой слайд)
    val startTimeMs: Long,
    val endTimeMs: Long,      // Для TAP равно startTimeMs; для HOLD > startTimeMs
    val isDouble: Boolean = false
)

data class SekaiChart(
    val trackId: Long,
    val difficulty: SekaiDifficulty,
    val durationMs: Long,
    val notes: List<SekaiNote>,
    val bpm: Float = 120f,
    val beatOffsetMs: Long = 0L
)

data class SekaiTrackRecord(
    val bestScore: Int = 0,
    val bestAccuracy: Float = 0f,
    val bestRank: String = "",
    val fullCombo: Boolean = false,
    val allPerfect: Boolean = false
)

object SekaiPrefsStorage {
    private const val PREFS_NAME = "baka_backer_sekai_prefs"
    private const val KEY_NOTE_SPEED = "sekai_note_speed"
    private const val KEY_AUDIO_OFFSET = "sekai_audio_offset_ms"

    fun getNoteSpeed(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_NOTE_SPEED, 8.0f)
            .coerceIn(5.0f, 12.0f)

    fun saveNoteSpeed(context: Context, speed: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_NOTE_SPEED, speed.coerceIn(5.0f, 12.0f))
            .apply()
    }

    fun getAudioOffsetMs(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_AUDIO_OFFSET, 0)
            .coerceIn(-250, 250)

    fun saveAudioOffsetMs(context: Context, offsetMs: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_AUDIO_OFFSET, offsetMs.coerceIn(-250, 250))
            .apply()
    }

    fun getRecord(context: Context, trackId: Long, difficulty: SekaiDifficulty): SekaiTrackRecord {
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = "rec_${trackId}_${difficulty.name}"
        return SekaiTrackRecord(
            bestScore = p.getInt("${prefix}_score", 0),
            bestAccuracy = p.getFloat("${prefix}_acc", 0f),
            bestRank = p.getString("${prefix}_rank", "") ?: "",
            fullCombo = p.getBoolean("${prefix}_fc", false),
            allPerfect = p.getBoolean("${prefix}_ap", false)
        )
    }

    fun saveRecordIfBetter(
        context: Context,
        trackId: Long,
        difficulty: SekaiDifficulty,
        score: Int,
        accuracy: Float,
        rank: String,
        fullCombo: Boolean,
        allPerfect: Boolean
    ): Boolean {
        val old = getRecord(context, trackId, difficulty)
        val isNewBest = score > old.bestScore
        val p = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val prefix = "rec_${trackId}_${difficulty.name}"
        p.edit()
            .putInt("${prefix}_score", max(old.bestScore, score))
            .putFloat("${prefix}_acc", max(old.bestAccuracy, accuracy))
            .putString("${prefix}_rank", if (isNewBest || old.bestRank.isEmpty()) rank else old.bestRank)
            .putBoolean("${prefix}_fc", old.fullCombo || fullCombo)
            .putBoolean("${prefix}_ap", old.allPerfect || allPerfect)
            .apply()
        return isNewBest
    }
}

object RhythmChartGenerator {
    private const val LEGACY_CACHE_DIR_V1 = "sekai_charts_v1"
    private const val LEGACY_CACHE_DIR_V2 = "sekai_charts_v2"
    private const val CACHE_DIR = "sekai_charts_v3"
    private const val FRAME_MS = 20L
    private const val HOLD_RELEASE_BUFFER_MS = 150L

    private data class BuiltChartData(
        val notes: List<SekaiNote>,
        val bpm: Float,
        val beatOffsetMs: Long
    )

    private data class AudioFrame(
        val timeMs: Long,
        val rms: Float,
        val bass: Float,
        val mid: Float,
        val high: Float
    )

    private data class DetectedOnset(
        val frameIndex: Int,
        val timeMs: Long,
        val strength: Float,
        val ratio: Float,
        val rms: Float,
        val bassShare: Float,
        val brightness: Float
    )

    private fun handOf(lane: Int): Int = if (lane <= 1) 0 else 1

    suspend fun generateOrLoadChart(
        context: Context,
        track: AudioTrack,
        difficulty: SekaiDifficulty,
        onProgress: (Float) -> Unit
    ): SekaiChart = withContext(Dispatchers.IO) {
        // Удаляем старые кэши (v1/v2)
        for (legacy in listOf(LEGACY_CACHE_DIR_V1, LEGACY_CACHE_DIR_V2)) {
            val legacyDir = File(context.filesDir, legacy)
            if (legacyDir.exists()) runCatching { legacyDir.deleteRecursively() }
        }

        // 1. Проверяем новый кэш v3
        loadFromCache(context, track.id, difficulty)?.let { cached ->
            onProgress(1f)
            return@withContext cached
        }

        // 2. Декодируем аудиофайл в 3-полосную огибающую (20 мс/кадр)
        onProgress(0.05f)
        val frames = decodeAudioToFrames(
            context = context,
            uri = track.uri,
            fallbackDurationMs = track.durationMs,
            onDecodeProgress = { p -> onProgress(0.05f + p * 0.80f) }
        )

        currentCoroutineContext().ensureActive()
        onProgress(0.88f)

        val actualDurationMs = max(
            track.durationMs,
            frames.lastOrNull()?.timeMs ?: track.durationMs
        ).coerceAtLeast(10_000L)

        // 3. Строим 4-клавишную карту строго под 2 больших пальца
        val built = if (frames.size >= 40) {
            buildNotesFromFrames(frames, track.id, difficulty, actualDurationMs)
        } else {
            BuiltChartData(buildFallbackBeatNotes(track.id, difficulty, actualDurationMs), 120f, 0L)
        }

        // 4. Жёсткая финальная верификация правила 2 пальцев
        val verifiedNotes = enforceTwoThumbRules(built.notes, difficulty)

        val chart = SekaiChart(
            trackId = track.id,
            difficulty = difficulty,
            durationMs = actualDurationMs,
            notes = verifiedNotes,
            bpm = built.bpm,
            beatOffsetMs = built.beatOffsetMs
        )

        saveToCache(context, chart)
        onProgress(1f)
        chart
    }

    private suspend fun decodeAudioToFrames(
        context: Context,
        uri: Uri,
        fallbackDurationMs: Long,
        onDecodeProgress: (Float) -> Unit
    ): List<AudioFrame> {
        val frames = ArrayList<AudioFrame>(12_000)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            extractor.setDataSource(context, uri, null)
            var audioTrackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    format = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || format == null) return frames

            extractor.selectTrack(audioTrackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return frames
            var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                format.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                44100
            }
            var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
            } else {
                2
            }
            var pcmEncoding = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                format.getLong(MediaFormat.KEY_DURATION)
            } else {
                fallbackDurationMs * 1000L
            }.coerceAtLeast(1_000_000L)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            fun calcAlpha(cutoffHz: Float, sr: Int): Float {
                val dt = 1f / sr.toFloat()
                val rc = 1f / (2f * PI.toFloat() * cutoffHz)
                return dt / (rc + dt)
            }

            var lowAlpha = calcAlpha(220f, sampleRate)
            var midHighAlpha = calcAlpha(2400f, sampleRate)
            var hopSamples = max(1, (sampleRate * FRAME_MS / 1000L).toInt())

            var lpLow = 0f
            var lpMid = 0f

            var accTotalSq = 0.0
            var accBassSq = 0.0
            var accMidSq = 0.0
            var accHighSq = 0.0
            var samplesInHop = 0
            var hopStartMs = 0.0
            var lastFrameTimeMs = -1L

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastReportedPct = -1
            var safetyLoops = 0

            while (!outputDone && safetyLoops < 400_000) {
                safetyLoops++
                if (safetyLoops % 256 == 0) {
                    currentCoroutineContext().ensureActive()
                }

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val pts = extractor.sampleTime.coerceAtLeast(0L)
                                codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()

                                val pct = ((pts * 100L) / durationUs).toInt().coerceIn(0, 100)
                                if (pct != lastReportedPct && pct % 2 == 0) {
                                    lastReportedPct = pct
                                    onDecodeProgress(pct / 100f)
                                }
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5_000L)
                when {
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val ordered = outBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val bufStartMs = bufferInfo.presentationTimeUs.coerceAtLeast(0L) / 1000.0
                            val isFloatPcm = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT

                            fun pushMonoSample(mono: Float, monoSampleInBuf: Int) {
                                if (samplesInHop == 0) {
                                    hopStartMs = bufStartMs + (monoSampleInBuf * 1000.0) / sampleRate.toDouble()
                                }
                                lpLow += lowAlpha * (mono - lpLow)
                                lpMid += midHighAlpha * (mono - lpMid)

                                val bass = lpLow
                                val mid = lpMid - lpLow
                                val high = mono - lpMid

                                accTotalSq += (mono * mono).toDouble()
                                accBassSq += (bass * bass).toDouble()
                                accMidSq += (mid * mid).toDouble()
                                accHighSq += (high * high).toDouble()
                                samplesInHop++

                                if (samplesInHop >= hopSamples) {
                                    val inv = 1.0 / samplesInHop.toDouble()
                                    val centerMs = (hopStartMs + FRAME_MS * 0.5).roundToLong()
                                        .coerceAtLeast(if (lastFrameTimeMs < 0L) 0L else lastFrameTimeMs + 1L)
                                    lastFrameTimeMs = centerMs
                                    frames.add(
                                        AudioFrame(
                                            timeMs = centerMs,
                                            rms = sqrt(accTotalSq * inv).toFloat(),
                                            bass = sqrt(accBassSq * inv).toFloat(),
                                            mid = sqrt(accMidSq * inv).toFloat(),
                                            high = sqrt(accHighSq * inv).toFloat()
                                        )
                                    )
                                    accTotalSq = 0.0
                                    accBassSq = 0.0
                                    accMidSq = 0.0
                                    accHighSq = 0.0
                                    samplesInHop = 0
                                }
                            }

                            if (isFloatPcm) {
                                val floatBuf = ordered.asFloatBuffer()
                                val floatCount = floatBuf.remaining()
                                var sIdx = 0
                                var monoIdx = 0
                                while (sIdx + channelCount <= floatCount) {
                                    var mono = 0f
                                    for (ch in 0 until channelCount) {
                                        mono += floatBuf.get(sIdx + ch).coerceIn(-1f, 1f)
                                    }
                                    mono /= channelCount.toFloat()
                                    sIdx += channelCount
                                    pushMonoSample(mono, monoIdx++)
                                }
                            } else {
                                val shortBuf = ordered.asShortBuffer()
                                val shortCount = shortBuf.remaining()
                                var sIdx = 0
                                var monoIdx = 0
                                while (sIdx + channelCount <= shortCount) {
                                    var mono = 0f
                                    for (ch in 0 until channelCount) {
                                        mono += shortBuf.get(sIdx + ch) / 32768f
                                    }
                                    mono /= channelCount.toFloat()
                                    sIdx += channelCount
                                    pushMonoSample(mono, monoIdx++)
                                }
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }

                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                            lowAlpha = calcAlpha(220f, sampleRate)
                            midHighAlpha = calcAlpha(2400f, sampleRate)
                            hopSamples = max(1, (sampleRate * FRAME_MS / 1000L).toInt())
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 8)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Запасной ритм-генератор сработает ниже
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }

        return frames
    }

    private fun estimateBpmAndPhase(frames: List<AudioFrame>, flux: FloatArray): Pair<Float, Long> {
        val n = flux.size
        if (n < 120) return 120f to 0L

        val minLag = 16 // ~187.5 BPM при 20 мс/кадр
        val maxLag = 40 // 75 BPM при 20 мс/кадр
        val acf = FloatArray(maxLag * 2 + 2)
        val endIdx = minOf(n, 4500) // ~90 сек достаточно для стабильного BPM

        for (lag in minLag..(maxLag * 2)) {
            var sum = 0.0
            val count = endIdx - lag
            if (count <= 20) continue
            for (i in 0 until count) {
                sum += (flux[i] * flux[i + lag]).toDouble()
            }
            acf[lag] = (sum / count.toDouble()).toFloat()
        }

        var bestLag = 25
        var bestScore = -1f
        for (lag in minLag..maxLag) {
            val score = acf[lag] + acf[lag * 2] * 0.5f
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }

        var refinedLag = bestLag.toFloat()
        if (bestLag in (minLag + 1) until maxLag) {
            val left = acf[bestLag - 1]
            val center = acf[bestLag]
            val right = acf[bestLag + 1]
            val denom = 2f * (left - 2f * center + right)
            if (abs(denom) > 1e-6f) {
                val shift = ((left - right) / denom).coerceIn(-0.45f, 0.45f)
                refinedLag += shift
            }
        }

        val beatPeriodMs = (refinedLag * FRAME_MS.toFloat()).coerceIn(320f, 820f)
        val bpm = (60_000f / beatPeriodMs).coerceIn(74f, 188f)

        val stepCount = (beatPeriodMs / 10f).toInt().coerceIn(20, 90)
        var bestOffsetMs = 0L
        var bestPhaseSum = -1.0
        for (s in 0 until stepCount) {
            val offsetMs = s * 10L
            var sum = 0.0
            var beatT = offsetMs.toDouble()
            var frameCursor = 0
            val limitTime = frames[endIdx - 1].timeMs.toDouble()
            while (beatT <= limitTime && frameCursor < endIdx) {
                while (frameCursor < endIdx - 1 && frames[frameCursor].timeMs < beatT) {
                    frameCursor++
                }
                sum += flux[frameCursor].toDouble()
                beatT += beatPeriodMs.toDouble()
            }
            if (sum > bestPhaseSum) {
                bestPhaseSum = sum
                bestOffsetMs = offsetMs
            }
        }

        return bpm to bestOffsetMs
    }

    private fun snapToBeatGrid(timeMs: Long, bpm: Float, beatOffsetMs: Long, durationMs: Long): Long {
        val sixteenthMs = (60_000.0 / bpm.toDouble()) / 4.0
        if (sixteenthMs <= 20.0) return timeMs
        val rel = (timeMs - beatOffsetMs).toDouble()
        val k = (rel / sixteenthMs).roundToLong()
        val snapped = beatOffsetMs + (k * sixteenthMs).roundToLong()
        val finalMs = if (abs(snapped - timeMs) <= 20L) snapped else timeMs
        return finalMs.coerceIn(900L, (durationMs - 800L).coerceAtLeast(900L))
    }

    private fun buildNotesFromFrames(
        frames: List<AudioFrame>,
        trackId: Long,
        difficulty: SekaiDifficulty,
        durationMs: Long
    ): BuiltChartData {
        val n = frames.size
        val flux = FloatArray(n)
        var maxRms = 0.001f

        for (i in 1 until n) {
            val prev = frames[i - 1]
            val cur = frames[i]
            if (cur.rms > maxRms) maxRms = cur.rms

            val dBass = max(0f, cur.bass - prev.bass)
            val dMid = max(0f, cur.mid - prev.mid)
            val dHigh = max(0f, cur.high - prev.high)
            flux[i] = dBass * 1.25f + dMid * 1.15f + dHigh * 0.85f
        }

        val (bpm, beatOffsetMs) = estimateBpmAndPhase(frames, flux)

        val noiseFloor = maxRms * 0.045f
        val silenceFloor = maxRms * 0.075f
        val halfWin = 18

        val prefix = FloatArray(n + 1)
        for (i in 0 until n) {
            prefix[i + 1] = prefix[i] + flux[i]
        }

        val candidates = ArrayList<DetectedOnset>(2048)
        for (i in 2 until n - 2) {
            val cur = frames[i]
            if (cur.timeMs < 900L || cur.timeMs > durationMs - 800L) continue
            if (cur.rms < silenceFloor) continue

            val f = flux[i]
            if (f <= flux[i - 1] || f < flux[i + 1]) continue

            val winStart = (i - halfWin).coerceAtLeast(0)
            val winEnd = (i + halfWin).coerceAtMost(n - 1)
            val localMean = (prefix[winEnd + 1] - prefix[winStart]) / (winEnd - winStart + 1).toFloat()
            val threshold = localMean * difficulty.thresholdMultiplier + noiseFloor

            if (f > threshold) {
                val bandSum = (cur.bass + cur.mid + cur.high).coerceAtLeast(0.0001f)
                val bassShare = cur.bass / bandSum
                val brightness = (cur.mid * 0.5f + cur.high) / bandSum
                val ratio = f / (localMean + noiseFloor * 0.5f)
                val quantizedMs = snapToBeatGrid(cur.timeMs, bpm, beatOffsetMs, durationMs)

                candidates.add(
                    DetectedOnset(
                        frameIndex = i,
                        timeMs = quantizedMs,
                        strength = f,
                        ratio = ratio,
                        rms = cur.rms,
                        bassShare = bassShare,
                        brightness = brightness
                    )
                )
            }
        }

        val selected = ArrayList<DetectedOnset>(candidates.size)
        for (cand in candidates) {
            val last = selected.lastOrNull()
            if (last == null) {
                selected.add(cand)
            } else if (cand.timeMs - last.timeMs < difficulty.minIntervalMs) {
                if (cand.strength > last.strength * 1.15f) {
                    selected[selected.lastIndex] = cand
                }
            } else {
                selected.add(cand)
            }
        }

        val targetMaxCount = ((durationMs / 1000f) * difficulty.maxNotesPerSecond).toInt().coerceAtLeast(25)
        val finalOnsets = if (selected.size > targetMaxCount) {
            val keepSet = selected.sortedByDescending { it.strength }
                .take(targetMaxCount)
                .mapTo(HashSet(targetMaxCount)) { it.frameIndex }
            selected.filter { it.frameIndex in keepSet }
        } else {
            selected
        }

        if (finalOnsets.size < 12) {
            return BuiltChartData(buildFallbackBeatNotes(trackId, difficulty, durationMs), bpm, beatOffsetMs)
        }

        // Состояние двух больших пальцев: 0 = левый (клавиши 0, 1), 1 = правый (клавиши 2, 3)
        val rng = Random(trackId * 31L + difficulty.ordinal * 997L)
        val handHoldEndMs = LongArray(2) { 0L }
        val handFreeAtMs = LongArray(2) { 0L }

        val notes = ArrayList<SekaiNote>(finalOnsets.size + 128)
        var nextNoteId = 1
        var lastLane = 1
        var flowDir = 1

        for (idx in finalOnsets.indices) {
            val onset = finalOnsets[idx]
            val t = onset.timeMs

            val leftHolding = t < handHoldEndMs[0] + HOLD_RELEASE_BUFFER_MS
            val rightHolding = t < handHoldEndMs[1] + HOLD_RELEASE_BUFFER_MS
            val anyHandHolding = leftHolding || rightHolding

            // На Easy / Normal во время слайда вообще не спавним посторонние ноты
            if (!difficulty.allowTapDuringHold && anyHandHolding) {
                continue
            }

            // Палец свободен, только если он не держит слайд и прошёл кулдаун этого пальца
            val leftFree = !leftHolding && t >= handFreeAtMs[0]
            val rightFree = !rightHolding && t >= handFreeAtMs[1]

            // Если оба пальца заняты (например, держат 2 слайда) — ничего не спавним!
            if (!leftFree && !rightFree) {
                continue
            }

            val freeLanes = buildList(4) {
                if (leftFree) {
                    add(0)
                    add(1)
                }
                if (rightFree) {
                    add(2)
                    add(3)
                }
            }

            val lane = pickMusicalLane(
                onset = onset,
                freeLanes = freeLanes,
                lastLane = lastLane,
                flowDir = flowDir,
                deltaFromPrevMs = if (idx > 0) t - finalOnsets[idx - 1].timeMs else 1000L,
                rng = rng
            )
            val chosenHand = handOf(lane)
            if (lane != lastLane) {
                flowDir = if (lane > lastLane) 1 else -1
            }

            // Определяем возможную длину прямого слайда
            val nextOnsetTime = finalOnsets.getOrNull(idx + 1)?.timeMs ?: (durationMs - 500L)
            val maxHoldLen = if (anyHandHolding) 1050L else 1700L
            val holdDurationMs = detectHoldDurationMs(
                frames = frames,
                onset = onset,
                maxAllowedEndMs = minOf(durationMs - 500L, t + maxHoldLen),
                nextOnsetTimeMs = nextOnsetTime,
                allowTapDuringHold = difficulty.allowTapDuringHold
            )

            // Если другой палец уже держит слайд, 2-й одновременный слайд делаем реже, чтобы было комфортно играть
            val holdBoost = if (holdDurationMs > 650L) 1.30f else 1.0f
            val secondHoldFactor = if (anyHandHolding) 0.40f else 1.0f
            val holdThreshold = difficulty.holdChance * holdBoost * secondHoldFactor
            val shouldMakeHold = holdDurationMs >= 320L && rng.nextFloat() < holdThreshold

            if (shouldMakeHold) {
                val endMs = (t + holdDurationMs).coerceAtMost(durationMs - 450L)
                notes.add(
                    SekaiNote(
                        id = nextNoteId++,
                        lane = lane,
                        type = SekaiNoteType.HOLD,
                        startTimeMs = t,
                        endTimeMs = endMs,
                        isDouble = false
                    )
                )
                handHoldEndMs[chosenHand] = endMs
                handFreeAtMs[chosenHand] = endMs + HOLD_RELEASE_BUFFER_MS
                lastLane = lane
            } else {
                // Двойная клавиша СТРОГО только если ОБА пальца свободны и НИКТО не держит слайд!
                val canMakeDouble = difficulty.doubleChance > 0f &&
                        !anyHandHolding &&
                        leftFree &&
                        rightFree &&
                        onset.ratio > 2.05f &&
                        rng.nextFloat() < difficulty.doubleChance

                if (canMakeDouble) {
                    val secondLane = if (chosenHand == 0) {
                        if (rng.nextBoolean()) 2 else 3
                    } else {
                        if (rng.nextBoolean()) 0 else 1
                    }

                    notes.add(
                        SekaiNote(
                            id = nextNoteId++,
                            lane = lane,
                            type = SekaiNoteType.TAP,
                            startTimeMs = t,
                            endTimeMs = t,
                            isDouble = true
                        )
                    )
                    notes.add(
                        SekaiNote(
                            id = nextNoteId++,
                            lane = secondLane,
                            type = SekaiNoteType.TAP,
                            startTimeMs = t,
                            endTimeMs = t,
                            isDouble = true
                        )
                    )
                    handFreeAtMs[0] = t + difficulty.sameHandMinGapMs
                    handFreeAtMs[1] = t + difficulty.sameHandMinGapMs
                    lastLane = secondLane
                } else {
                    notes.add(
                        SekaiNote(
                            id = nextNoteId++,
                            lane = lane,
                            type = SekaiNoteType.TAP,
                            startTimeMs = t,
                            endTimeMs = t,
                            isDouble = false
                        )
                    )
                    handFreeAtMs[chosenHand] = t + difficulty.sameHandMinGapMs
                    lastLane = lane
                }
            }
        }

        return BuiltChartData(
            notes = notes.sortedWith(compareBy<SekaiNote> { it.startTimeMs }.thenBy { it.lane }),
            bpm = bpm,
            beatOffsetMs = beatOffsetMs
        )
    }

    /**
     * Жёсткий гарант эргономики под 2 больших пальца:
     * - На каждом пальце максимум 1 активный слайд (итого максимум 2 слайда одновременно).
     * - Пока палец держит слайд, на его дорожки не падает ни одной ноты.
     * - Пока хотя бы один палец держит слайд, двойные ноты запрещены.
     * - На один и тот же палец никогда не падают 2 ноты одновременно.
     */
    private fun enforceTwoThumbRules(
        inputNotes: List<SekaiNote>,
        difficulty: SekaiDifficulty
    ): List<SekaiNote> {
        val sorted = inputNotes.sortedWith(compareBy<SekaiNote> { it.startTimeMs }.thenBy { it.lane })
        val accepted = ArrayList<SekaiNote>(sorted.size)

        val handHoldEnd = LongArray(2) { 0L }
        val handFreeAt = LongArray(2) { 0L }

        var idx = 0
        while (idx < sorted.size) {
            val t = sorted[idx].startTimeMs
            var endIdx = idx + 1
            while (endIdx < sorted.size && sorted[endIdx].startTimeMs == t) {
                endIdx++
            }
            val group = sorted.subList(idx, endIdx)
            idx = endIdx

            val leftHolding = t < handHoldEnd[0] + HOLD_RELEASE_BUFFER_MS
            val rightHolding = t < handHoldEnd[1] + HOLD_RELEASE_BUFFER_MS
            val anyHolding = leftHolding || rightHolding

            if (!difficulty.allowTapDuringHold && anyHolding) continue

            val leftFree = !leftHolding && t >= handFreeAt[0]
            val rightFree = !rightHolding && t >= handFreeAt[1]
            if (!leftFree && !rightFree) continue

            // Фильтруем ноты текущей временной метки: только на свободные пальцы, максимум 1 нота на палец
            val leftNote = if (leftFree) group.firstOrNull { handOf(it.lane) == 0 } else null
            val rightNote = if (rightFree) group.firstOrNull { handOf(it.lane) == 1 } else null

            val chosen = ArrayList<SekaiNote>(2)
            if (leftNote != null && rightNote != null) {
                // Одновременно две ноты допустимы ТОЛЬКО если ни один палец сейчас не держит слайд
                if (!anyHolding && leftNote.type == SekaiNoteType.TAP && rightNote.type == SekaiNoteType.TAP) {
                    chosen.add(leftNote.copy(isDouble = true))
                    chosen.add(rightNote.copy(isDouble = true))
                } else {
                    chosen.add(leftNote.copy(isDouble = false))
                }
            } else {
                val single = leftNote ?: rightNote
                if (single != null) {
                    chosen.add(single.copy(isDouble = false))
                }
            }

            for (n in chosen) {
                val h = handOf(n.lane)
                accepted.add(n)
                if (n.type == SekaiNoteType.HOLD) {
                    handHoldEnd[h] = n.endTimeMs
                    handFreeAt[h] = n.endTimeMs + HOLD_RELEASE_BUFFER_MS
                } else {
                    handFreeAt[h] = n.startTimeMs + difficulty.sameHandMinGapMs
                }
            }
        }

        // Переназначаем чистые последовательные ID
        return accepted.mapIndexed { index, note -> note.copy(id = index + 1) }
    }

    private fun pickMusicalLane(
        onset: DetectedOnset,
        freeLanes: List<Int>,
        lastLane: Int,
        flowDir: Int,
        deltaFromPrevMs: Long,
        rng: Random
    ): Int {
        if (freeLanes.size == 1) return freeLanes.first()

        // Предпочитаем чередовать пальцы при быстрых сериях, чтобы паттерны ложились естественно
        val lastHand = handOf(lastLane)
        val oppositeHandLanes = freeLanes.filter { handOf(it) != lastHand }
        val candidates = if (deltaFromPrevMs < 240L && oppositeHandLanes.isNotEmpty()) {
            oppositeHandLanes
        } else if (deltaFromPrevMs < 240L) {
            freeLanes.filter { it != lastLane }.ifEmpty { freeLanes }
        } else {
            freeLanes
        }

        val spectralTarget = when {
            onset.bassShare > 0.56f -> if (lastLane <= 1) 0 else 3
            else -> ((onset.brightness * 3.8f).toInt()).coerceIn(0, 3)
        }

        if (deltaFromPrevMs < 260L && rng.nextFloat() < 0.45f) {
            val stepLane = (lastLane + flowDir).coerceIn(0, 3)
            if (stepLane in candidates && stepLane != lastLane) return stepLane
            val bounceLane = (lastLane - flowDir).coerceIn(0, 3)
            if (bounceLane in candidates && bounceLane != lastLane) return bounceLane
        }

        if (spectralTarget in candidates && rng.nextFloat() < 0.58f) {
            return spectralTarget
        }

        return candidates.minByOrNull { abs(it - spectralTarget) + rng.nextInt(0, 2) } ?: candidates.first()
    }

    private fun detectHoldDurationMs(
        frames: List<AudioFrame>,
        onset: DetectedOnset,
        maxAllowedEndMs: Long,
        nextOnsetTimeMs: Long,
        allowTapDuringHold: Boolean
    ): Long {
        val sustainThreshold = onset.rms * 0.50f
        var endFrame = onset.frameIndex
        var lowCount = 0

        val maxEndMs = if (allowTapDuringHold) {
            maxAllowedEndMs
        } else {
            minOf(maxAllowedEndMs, nextOnsetTimeMs - 140L)
        }

        var idx = onset.frameIndex + 1
        while (idx < frames.size && frames[idx].timeMs <= maxEndMs) {
            if (frames[idx].rms >= sustainThreshold) {
                endFrame = idx
                lowCount = 0
            } else {
                lowCount++
                if (lowCount >= 3) break
            }
            idx++
        }

        val dur = frames[endFrame].timeMs - onset.timeMs
        return if (dur >= 320L) dur else 0L
    }

    private fun buildFallbackBeatNotes(
        trackId: Long,
        difficulty: SekaiDifficulty,
        durationMs: Long
    ): List<SekaiNote> {
        val rng = Random(trackId + difficulty.ordinal * 71L)
        val stepMs = (difficulty.minIntervalMs * 1.45f).toLong().coerceAtLeast(220L)
        val notes = mutableListOf<SekaiNote>()
        var t = 1400L
        var id = 1
        var lane = 1
        while (t < durationMs - 1200L) {
            lane = (lane + if (rng.nextBoolean()) 1 else -1).coerceIn(0, 3)
            if (rng.nextFloat() < 0.2f && t + stepMs * 2 < durationMs - 1200L) {
                notes.add(SekaiNote(id++, lane, SekaiNoteType.HOLD, t, t + stepMs, false))
                t += stepMs * 2
            } else {
                notes.add(SekaiNote(id++, lane, SekaiNoteType.TAP, t, t, false))
                t += stepMs
            }
        }
        return notes
    }

    // ==================== Кэширование карт на диске ====================

    private fun cacheFile(context: Context, trackId: Long, difficulty: SekaiDifficulty): File {
        val dir = File(context.filesDir, CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "chart_${trackId}_${difficulty.name}.json")
    }

    private fun loadFromCache(context: Context, trackId: Long, difficulty: SekaiDifficulty): SekaiChart? {
        val file = cacheFile(context, trackId, difficulty)
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val durationMs = root.getLong("durationMs")
            val bpm = root.optDouble("bpm", 120.0).toFloat().coerceIn(60f, 220f)
            val beatOffsetMs = root.optLong("beatOffset", 0L).coerceAtLeast(0L)
            val arr = root.getJSONArray("notes")
            val notes = ArrayList<SekaiNote>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                notes.add(
                    SekaiNote(
                        id = o.getInt("id"),
                        lane = o.getInt("l").coerceIn(0, 3),
                        type = if (o.getInt("h") == 1) SekaiNoteType.HOLD else SekaiNoteType.TAP,
                        startTimeMs = o.getLong("s"),
                        endTimeMs = o.getLong("e"),
                        isDouble = o.optBoolean("d", false)
                    )
                )
            }
            SekaiChart(trackId, difficulty, durationMs, notes, bpm, beatOffsetMs)
        }.getOrNull()
    }

    private fun saveToCache(context: Context, chart: SekaiChart) {
        runCatching {
            val arr = JSONArray()
            for (note in chart.notes) {
                arr.put(
                    JSONObject().apply {
                        put("id", note.id)
                        put("l", note.lane)
                        put("h", if (note.type == SekaiNoteType.HOLD) 1 else 0)
                        put("s", note.startTimeMs)
                        put("e", note.endTimeMs)
                        if (note.isDouble) put("d", true)
                    }
                )
            }
            val root = JSONObject().apply {
                put("durationMs", chart.durationMs)
                put("bpm", chart.bpm.toDouble())
                put("beatOffset", chart.beatOffsetMs)
                put("notes", arr)
            }
            cacheFile(context, chart.trackId, chart.difficulty)
                .writeText(root.toString(), Charsets.UTF_8)
        }
    }
}
