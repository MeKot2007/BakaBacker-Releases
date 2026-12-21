package com.myplayer.app

import android.content.Context
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

object NamelessDeitySecret {
    private val WHITESPACE_REGEX = Regex("\\s+")

    fun matchesSearchQuery(query: String): Boolean {
        val normalized = query
            .trim()
            .lowercase(Locale.ROOT)
            .replace(WHITESPACE_REGEX, " ")
        return normalized == "безымянное хуйло" || normalized == "nameless deity"
    }
}

enum class NamelessDeityDifficulty(
    val title: String,
    val subtitle: String,
    val maxHp: Int,
    val damagePerOrb: Float
) {
    TRIAL("Испытание", "5 HP • короткая неуязвимость после удара", 5, 3.2f),
    ABSOLUTE("Абсолют (No-Hit)", "1 HP • ни единой ошибки", 1, 3.8f)
}

data class NamelessDeityStats(
    val attempts: Int = 0,
    val victories: Int = 0,
    val bestTimeSec: Float = 0f,
    val bestRank: String = "",
    val noHitCleared: Boolean = false,
    val introSeen: Boolean = false
)

object NamelessDeityStatsStore {
    private const val PREFS_NAME = "nameless_deity_stats"
    private const val KEY_ATTEMPTS = "attempts"
    private const val KEY_VICTORIES = "victories"
    private const val KEY_BEST_TIME = "best_time_sec"
    private const val KEY_BEST_RANK = "best_rank"
    private const val KEY_NO_HIT = "no_hit_cleared"
    private const val KEY_INTRO_SEEN = "intro_seen"

    fun load(context: Context): NamelessDeityStats {
        val p = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return NamelessDeityStats(
            attempts = p.getInt(KEY_ATTEMPTS, 0),
            victories = p.getInt(KEY_VICTORIES, 0),
            bestTimeSec = p.getFloat(KEY_BEST_TIME, 0f),
            bestRank = p.getString(KEY_BEST_RANK, "").orEmpty(),
            noHitCleared = p.getBoolean(KEY_NO_HIT, false),
            introSeen = p.getBoolean(KEY_INTRO_SEEN, false)
        )
    }

    fun markIntroSeen(context: Context): NamelessDeityStats {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_INTRO_SEEN, true)
            .apply()
        return load(context)
    }

    fun recordAttempt(context: Context): NamelessDeityStats {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val next = prefs.getInt(KEY_ATTEMPTS, 0) + 1
        prefs.edit().putInt(KEY_ATTEMPTS, next).apply()
        return load(context)
    }

    fun recordVictory(
        context: Context,
        difficulty: NamelessDeityDifficulty,
        elapsedSec: Float,
        hitsTaken: Int
    ): Pair<NamelessDeityStats, String> {
        val rank = computeRank(difficulty, hitsTaken, elapsedSec)
        val cur = load(context)
        val newBestTime = if (cur.bestTimeSec <= 0f) elapsedSec else min(cur.bestTimeSec, elapsedSec)
        val newBestRank = pickBetterRank(cur.bestRank, rank)
        val newNoHit = cur.noHitCleared || hitsTaken == 0 || difficulty == NamelessDeityDifficulty.ABSOLUTE

        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_VICTORIES, cur.victories + 1)
            .putFloat(KEY_BEST_TIME, newBestTime)
            .putString(KEY_BEST_RANK, newBestRank)
            .putBoolean(KEY_NO_HIT, newNoHit)
            .apply()

        AccountCloudSyncManager.markDirtyAndScheduleSync(context)
        return load(context) to rank
    }

    fun mergeFromCloud(
        context: Context,
        attempts: Int,
        victories: Int,
        bestTimeSec: Float,
        bestRank: String,
        noHitCleared: Boolean,
        introSeen: Boolean
    ): NamelessDeityStats {
        val cur = load(context)
        val mergedTime = when {
            cur.bestTimeSec > 0f && bestTimeSec > 0f -> min(cur.bestTimeSec, bestTimeSec)
            cur.bestTimeSec > 0f -> cur.bestTimeSec
            bestTimeSec > 0f -> bestTimeSec
            else -> 0f
        }
        val mergedRank = pickBetterRank(cur.bestRank, bestRank.trim().uppercase(Locale.ROOT))
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putInt(KEY_ATTEMPTS, max(cur.attempts, attempts))
            .putInt(KEY_VICTORIES, max(cur.victories, victories))
            .putFloat(KEY_BEST_TIME, mergedTime)
            .putString(KEY_BEST_RANK, mergedRank)
            .putBoolean(KEY_NO_HIT, cur.noHitCleared || noHitCleared)
            .putBoolean(KEY_INTRO_SEEN, cur.introSeen || introSeen)
            .apply()
        return load(context)
    }

    fun computeRank(
        difficulty: NamelessDeityDifficulty,
        hitsTaken: Int,
        elapsedSec: Float
    ): String = when {
        difficulty == NamelessDeityDifficulty.ABSOLUTE || hitsTaken == 0 -> "S"
        hitsTaken == 1 && elapsedSec <= 155f -> "S"
        hitsTaken <= 2 -> "A"
        else -> "B"
    }

    private fun pickBetterRank(existing: String, candidate: String): String {
        val order = mapOf("S" to 3, "A" to 2, "B" to 1, "" to 0)
        return if ((order[candidate] ?: 0) >= (order[existing] ?: 0)) candidate else existing
    }
}

enum class BattlePhaseStatus {
    MENU,
    INTRO_ANIMATION,
    PLAYING,
    PAUSED,
    DEATH_ANIMATION,
    VICTORY,
    DEFEAT
}

enum class EngineEvent {
    INTRO,
    SNAP,
    LASER,
    BIG_BEAM,
    CLOCK,
    BLACK_HOLE,
    SLASH,
    FAKE_CRASH,
    ORB_COLLECT,
    PLAYER_HIT,
    PHASE_SHIFT,
    VICTORY,
    WING_FLAP,
    MUMBLE,
    HEARTBEAT,
    GLITCH,
    TELEPORT_IN,
    TELEPORT_OUT,
    SCREAM,
    SUPERNOVA,
    PUNCH,
    SLICE_WARN
}

enum class NamelessAIType {
    ARCING_EYE_STARBURSTS,
    CONJURE_EXPLODING_STARS,
    REALITY_TEAR_DAGGERS,
    PERPENDICULAR_PORTAL_LASERBEAMS,
    SUN_BLENDER_BEAMS,
    CRUSH_STAR_INTO_QUASAR,
    VERGIL_SCREEN_SLICES,
    REALITY_TEAR_PUNCHES,
    BACKGROUND_STAR_JUMPSCARES,
    SWORD_CONSTELLATION,
    INWARD_STAR_PATTERNED_EXPLOSIONS,
    DARKNESS_WITH_LIGHT_SLASHES,
    CLOCK_CONSTELLATION,
    SUPER_COSMIC_LASERBEAM,
    MOMENT_OF_CREATION,
    ENTER_PHASE_2,
    ENTER_PHASE_3
}

/**
 * 3-stage wing curve from Wrath of the Gods (`NamelessDeityWingSet.cs`) scaled to an expansive ~175° sweep
 * (-150° downstroke bottom to +25° upstroke peak) with authentic 3D perspective squish (0f..0.70f).
 */
fun evaluateNamelessWingCurves(wingPhase: Float): Pair<Float, Float> {
    val u = (wingPhase - floor(wingPhase)).coerceIn(0f, 0.99999f)
    return when {
        u < 0.25f -> {
            // Upward rise: Cubic Out (-28° -> +25°, squish 0 -> 0.15)
            val t = u / 0.25f
            val ease = 1f - (1f - t).pow(3)
            val angle = -28f + 53f * ease
            val squish = 0.15f * ease
            angle to squish
        }
        u < 0.44f -> {
            // Powerful flap down: Quadratic In (+25° -> -150°), Quintic In (squish 0.15 -> 0.70)
            val t = (u - 0.25f) / 0.19f
            val angleEase = t * t
            val squishEase = t.pow(5)
            val angle = 25f - 175f * angleEase
            val squish = 0.15f + 0.55f * squishEase
            angle to squish
        }
        else -> {
            // Recovery: Poly(1.5) In (-150° -> -28°), Poly(1.3) InOut (squish 0.70 -> 0)
            val t = (u - 0.44f) / 0.56f
            val angleEase = t.pow(1.5f)
            val squishEase = if (t < 0.5f) {
                0.5f * (2f * t).pow(1.3f)
            } else {
                1f - 0.5f * (2f * (1f - t)).pow(1.3f)
            }
            val angle = -150f + 122f * angleEase
            val squish = 0.70f * (1f - squishEase)
            angle to squish
        }
    }
}

class NamelessDeityEngine(
    private val random: Random = Random(System.nanoTime())
) {
    companion object {
        /** Клавиатура и мышь (Desktop): скорости в долях ширины арены в секунду. */
        const val KEY_MOVE_SPEED = 0.62f
        const val KEY_DASH_SPEED = 2.4f
        const val KEY_DASH_DURATION_SEC = 0.14f
        const val KEY_DASH_COOLDOWN_SEC = 1.1f
        const val KEY_DASH_GRACE_SEC = 0.22f
        /** Выстрел взгляда: темп, скорость и урон в процентах здоровья божества. */
        const val GAZE_FIRE_INTERVAL_SEC = 0.18f
        const val GAZE_SPEED = 1.3f
        const val GAZE_DAMAGE = 0.6f
        const val GAZE_HIT_RADIUS = 0.11f

        val PHASE_1_CYCLE = listOf(
            NamelessAIType.ARCING_EYE_STARBURSTS,
            NamelessAIType.CONJURE_EXPLODING_STARS,
            NamelessAIType.REALITY_TEAR_DAGGERS,
            NamelessAIType.ARCING_EYE_STARBURSTS,
            NamelessAIType.SUN_BLENDER_BEAMS,
            NamelessAIType.CRUSH_STAR_INTO_QUASAR,
            NamelessAIType.REALITY_TEAR_DAGGERS,
            NamelessAIType.CONJURE_EXPLODING_STARS
        )

        val PHASE_2_CYCLE = listOf(
            NamelessAIType.VERGIL_SCREEN_SLICES,
            NamelessAIType.REALITY_TEAR_PUNCHES,
            NamelessAIType.BACKGROUND_STAR_JUMPSCARES,
            NamelessAIType.SWORD_CONSTELLATION,
            NamelessAIType.INWARD_STAR_PATTERNED_EXPLOSIONS,
            NamelessAIType.REALITY_TEAR_PUNCHES,
            NamelessAIType.BACKGROUND_STAR_JUMPSCARES,
            NamelessAIType.SUN_BLENDER_BEAMS,
            NamelessAIType.CRUSH_STAR_INTO_QUASAR,
            NamelessAIType.SWORD_CONSTELLATION,
            NamelessAIType.INWARD_STAR_PATTERNED_EXPLOSIONS
        )

        val PHASE_3_CYCLE = listOf(
            NamelessAIType.DARKNESS_WITH_LIGHT_SLASHES,
            NamelessAIType.CLOCK_CONSTELLATION,
            NamelessAIType.SWORD_CONSTELLATION,
            NamelessAIType.SUPER_COSMIC_LASERBEAM,
            NamelessAIType.MOMENT_OF_CREATION
        )
    }

    data class Projectile(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var radius: Float,
        var kind: Int, // 0 gold starburst, 1 feather/dagger/indigo, 2 crimson/cosmic, 3 black-hole plasma, 4 foreground light dagger (diamond hilt)
        var age: Float = 0f,
        var lockedDuringClock: Boolean = false,
        var accel: Float = 0f,
        var turnRate: Float = 0f,
        var convergeDelay: Float = 0f,
        var convergeTargetX: Float = 0.5f,
        var convergeTargetY: Float = 0.5f,
        var origVx: Float = vx,
        var origVy: Float = vy,
        var pulledIntoBlackHole: Boolean = false
    ) {
        val trailX: FloatArray = FloatArray(7)
        val trailY: FloatArray = FloatArray(7)
        var trailCount: Int = 0
    }

    data class DecorativeDagger(
        var x: Float,
        var y: Float,
        val vx: Float,
        val vy: Float,
        var age: Float = 0f,
        val maxLife: Float = 0.65f,
        val colorKind: Int // 0 white, 1 cyan, 2 pink/lavender
    )

    data class DaggerLineTelegraph(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val angle: Float,
        var timer: Float = 0f,
        val telegraphSec: Float = 0.56f,
        val lingerSec: Float = 0.34f,
        var fired: Boolean = false
    )

    data class BeamHazard(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        val widthNorm: Float,
        var timer: Float,
        val telegraphSec: Float,
        val activeSec: Float,
        val kind: Int, // 0 portal laser, 1 sun flare, 2 screen slice, 3 light slash / cosmic slice
        var crackSpawned: Boolean = false
    )

    data class SupernovaBlastState(
        val x: Float,
        val y: Float,
        var timer: Float = 0f,
        val duration: Float = 1.35f,
        val isRoseExplosion: Boolean = false
    )

    data class ScreenSplitCrack(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float,
        var life: Float,
        val maxLife: Float,
        val seed: Float
    )

    data class LightOrb(
        var x: Float,
        var y: Float,
        var age: Float = 0f,
        val lifeTime: Float = 10f
    )

    data class CounterBeam(
        val startX: Float,
        val startY: Float,
        var timer: Float = 0f,
        val duration: Float = 0.36f
    )

    data class Particle(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val maxLife: Float,
        val size: Float,
        val colorKind: Int // 0 gold, 1 theme/player, 2 crimson/white
    )

    data class GhostTrail(
        val x: Float,
        val y: Float,
        var life: Float,
        val scale: Float = 1f
    )

    data class FloatingHitText(
        var x: Float,
        var y: Float,
        val text: String,
        var life: Float,
        val maxLife: Float = 0.85f
    )

    data class HitRing(
        val x: Float,
        val y: Float,
        var timer: Float = 0f,
        val duration: Float = 0.42f
    )

    data class ControlledStarState(
        var x: Float = 0.5f,
        var y: Float = 0.38f,
        var scale: Float = 1f,
        var pressure: Float = 0f
    )

    data class BlackHoleState(
        var x: Float = 0.50f,
        var y: Float = 0.50f,
        var timer: Float = 0f,
        val duration: Float = 3.85f,
        var spiralAngle: Float = 0f,
        var spawnAccum: Float = 0f,
        var tiltDeg: Float = -14f
    )

    data class SolarNeedleWaveState(
        var cx: Float = 0.50f,
        var cy: Float = 0.46f,
        val needleCount: Int = 3,        // 3 -> 4 -> 5 огненных иголок
        var angle: Float = 0f,
        val spinSpeed: Float = 2.35f,
        var timer: Float = 0f,
        val spinDuration: Float = 0.90f, // Кручение иголок вокруг солнца
        val lockDuration: Float = 0.34f, // Замирание-прицеливание перед выстрелом
        val fireDuration: Float = 0.40f, // Выстрел солнечными лучами на весь экран
        var lockSoundPlayed: Boolean = false,
        var fireSoundPlayed: Boolean = false
    )

    data class SmashFistPair(
        var centerX: Float,
        var centerY: Float,
        var angle: Float,
        val strikeIndex: Int = 0,
        val speedScale: Float = 1f,
        var orbitRadiusNorm: Float = 0.28f,
        var timer: Float = 0f,
        val chaseSpinSec: Float = 0.62f * speedScale,
        val freezeSec: Float = 0.30f * speedScale.coerceAtLeast(0.74f),
        val slamSec: Float = 0.14f * speedScale.coerceAtLeast(0.65f),
        val lingerSec: Float = 0.15f * speedScale.coerceAtLeast(0.65f),
        var freezeSoundPlayed: Boolean = false,
        var impactTriggered: Boolean = false,
        var nextChainSpawned: Boolean = false
    ) {
        val telegraphSec: Float
            get() = chaseSpinSec + freezeSec
    }

    data class BackgroundStarHazard(
        val startX: Float,
        val startY: Float,
        val targetX: Float,
        val targetY: Float,
        var z: Float = 5.5f,
        var timer: Float = 0f,
        val approachDelay: Float = 0.70f,
        val approachSpeed: Float = 6.2f
    )

    data class SwordConstellationState(
        var active: Boolean = false,
        var angle: Float = 0f,
        var slashProgress: Float = 0f,
        var slashDir: Int = 1,
        var handX: Float = 0.5f,
        var handY: Float = 0.5f,
        var lungePhase: Int = 0, // 0: замах, 1: пауза-фиксация перед выпадом, 2: длинный выпад
        var lockAimAngle: Float = 0f
    )

    data class ClockState(
        val cx: Float = 0.5f,
        val cy: Float = 0.54f,
        val deathZoneRadius: Float = 0.43f,
        var timer: Float = 0f,
        var handAngle: Float = -PI.toFloat() / 2f,
        var minuteAngle: Float = -PI.toFloat() / 2f,
        var reversed: Boolean = false,
        var timeStopped: Boolean = false,
        var burstAccum: Float = 0f
    )

    data class SuperCosmicBeamState(
        var originX: Float = 0.50f,
        var originY: Float = 0.45f,
        var angle: Float = PI.toFloat() / 2f,
        var timer: Float = 0f,
        val chargeDuration: Float = 1.35f,
        val activeDuration: Float = 4.55f,
        val widthNorm: Float = 0.145f,
        var sweepDir: Float = 1f,
        var sweptRad: Float = 0f,
        var tearAccum: Float = 0f,
        var gridWaveIndex: Int = 0
    )

    data class DivineRoseState(
        var x: Float = 0.5f,
        var y: Float = 0.40f,
        var timer: Float = 0f,
        var exploded: Boolean = false,
        var scale: Float = 0f
    )

    data class FallingGalaxyHazard(
        val x: Float,
        var y: Float = -0.05f,
        val vy: Float = 1.42f,
        var telegraphTimer: Float = 0f,
        val telegraphSec: Float = 0.40f,
        var active: Boolean = false
    )

    data class LightSlashBurst(
        var flareX: Float = 0.5f,
        var flareY: Float = 0.5f,
        var telegraphTimer: Float = 0f,
        val telegraphSec: Float = 0.55f,
        var slashing: Boolean = false,
        var slashAccum: Float = 0f,
        var burstIndex: Int = 0
    )

    data class DeathChromaticBurst(
        val x: Float,
        val y: Float,
        var timer: Float = 0f,
        val duration: Float = 0.55f,
        val golden: Boolean = true
    )

    data class DeathSpiralHand(
        val index: Int,
        var x: Float,
        var y: Float,
        var scale: Float,
        var rotationDeg: Float,
        var alpha: Float = 0f,
        var spawnAge: Float = 0f,
        val relX: Float = 0f,
        val relY: Float = 0f,
        val baseScale: Float = 0.92f
    )

    data class ScreenShatterShard(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var rotDeg: Float,
        val vRotDeg: Float,
        val sizeNorm: Float,
        val v0x: Float,
        val v0y: Float,
        val v1x: Float,
        val v1y: Float,
        val v2x: Float,
        val v2y: Float,
        val tintKind: Int
    )

    data class DeathAnimationState(
        var timer: Float = 0f,
        val totalDuration: Float = 9.50f,
        var blackOverlayAlpha: Float = 0f,
        var congratulatoryTextVisible: Boolean = false,
        var congratulatoryAlpha: Float = 0f,
        var screenShattered: Boolean = false,
        var timeSinceShatter: Float = 0f,
        var chromaticAberration: Float = 0f,
        var whiteFlash: Float = 0f,
        var burstAccum: Float = 0f,
        var handSpawnAccum: Float = 0f,
        var pulseTriggered: Boolean = false,
        var textHideTriggered: Boolean = false,
        var heartbeatTriggered: Boolean = false,
        var shatterTriggered: Boolean = false,
        val bursts: ArrayList<DeathChromaticBurst> = ArrayList(20),
        val spiralHands: ArrayList<DeathSpiralHand> = ArrayList(96),
        val shards: ArrayList<ScreenShatterShard> = ArrayList(40)
    )

    data class IntroSeamHand(
        var x: Float,
        var y: Float,
        val leftSide: Boolean,
        val slotIndex: Int,
        var rotationDeg: Float = 0f,
        var alpha: Float = 0f,
        var scale: Float = 0.85f,
        var emergeProgress: Float = 0f,
        var forearmAngleDeg: Float = 0f,
        var strainAmp: Float = 0f
    )

    data class IntroAnimationState(
        var timer: Float = 0f,
        val totalDuration: Float = 9.20f,
        var stage: Int = 1, // 1: Ночное озеро + сигил -> сжатие в звезду -> взлёт, 2: Прорез звездой сверху вниз + оригинальные руки (2 рывка), 3: Выход + титры, 4: Отъезд в бой
        var panel: Int = 1,
        var cameraZoom: Float = 1f,
        var lakeAlpha: Float = 1f,
        var implosionProgress: Float = 0f,
        var slashArcProgress: Float = 0f,
        var slashArcAlpha: Float = 0f,
        var closeupProgress: Float = 0f,
        var portalGlowAlpha: Float = 0f,
        var sigilAlpha: Float = 0f,
        var sigilScale: Float = 0.80f,
        var sigilGlow: Float = 0f,
        var starCompressProgress: Float = 0f,
        var starFlareScale: Float = 0f,
        var starX: Float = 0.50f,
        var starY: Float = 0.27f,
        var seamCutProgress: Float = 0f,
        var forestAlpha: Float = 1f,
        var stormSkyAlpha: Float = 1f,
        var seamWidth: Float = 0f,
        var seamAlpha: Float = 0f,
        var seamAngleDeg: Float = -5.5f,
        var nebulaAlpha: Float = 0f,
        var lensFlareAlpha: Float = 0f,
        var letterboxProgress: Float = 0f,
        var titleCardAlpha: Float = 0f,
        var titleCardSlide: Float = 0f,
        var whiteFlash: Float = 0f,
        var chromaticSplit: Float = 0f,
        var shockwaveProgress: Float = 0f,
        var shockwaveAlpha: Float = 0f,
        var bgmStarted: Boolean = false,
        var heartbeatTriggered: Boolean = false,
        var sliceTriggered: Boolean = false,
        var grabSound1Triggered: Boolean = false,
        var grabSound2Triggered: Boolean = false,
        var heave1Triggered: Boolean = false,
        var ripTriggered: Boolean = false,
        var revealTriggered: Boolean = false,
        var burstAccum: Float = 0f,
        val seamHands: ArrayList<IntroSeamHand> = ArrayList(8),
        val bursts: ArrayList<DeathChromaticBurst> = ArrayList(12)
    )

    var status: BattlePhaseStatus = BattlePhaseStatus.MENU
        private set
    var difficulty: NamelessDeityDifficulty = NamelessDeityDifficulty.TRIAL
        private set

    var bossHp: Float = 100f
        private set
    var bossPhase: Int = 1
        private set
    var currentState: NamelessAIType = NamelessAIType.ARCING_EYE_STARBURSTS
        private set
    private var cycleIndex: Int = 0
    private var stateTimer: Float = 0f
    private var stateSubStep: Int = 0
    private var stateCounter: Int = 0
    private var stateAccum: Float = 0f
    private var postStateHoldTimer: Float = 0f

    var bossX: Float = 0.5f
        private set
    var bossY: Float = 0.22f
        private set
    var bossVx: Float = 0f
        private set
    var bossVy: Float = 0f
        private set
    var bossTiltDeg: Float = 0f
        private set
    var bossZPosition: Float = 0f
        private set
    var bossDepthScale: Float = 1f
        private set
    val bossInBackground: Boolean
        get() = bossZPosition >= 0.45f
    var bossOpacity: Float = 1f
        private set

    var censorX: Float = 0.5f
        private set
    var censorY: Float = 0.20f
        private set

    var wingPhase: Float = 0.1f
        private set
    var wingAngleDeg: Float = -28f
        private set
    var wingSquish: Float = 0f
        private set

    var teleportInterpolant: Float = 0f
        private set
    var teleportScaleX: Float = 1f
        private set
    var teleportScaleY: Float = 1f
        private set
    private var teleportActive: Boolean = false
    private var teleportTimer: Float = 0f
    private var teleportDuration: Float = 0.36f
    private var teleportDestX: Float = 0.5f
    private var teleportDestY: Float = 0.25f
    private var teleportSwapped: Boolean = false

    var handSpreadFactor: Float = 1f
        private set
    var handRaiseLeft: Float = 0f
        private set
    var handRaiseRight: Float = 0f
        private set
    var extraHandsVisible: Boolean = false
        private set
    var multiArmFanIntensity: Float = 0f
        private set

    var relativeDarkening: Float = 0f
        private set
    var darknessOverlay: Float = 0f
        private set
    var kaleidoscopeIntensity: Float = 0f
        private set

    private var hoverOffsetX: Float = 0.25f
    private var hoverOffsetY: Float = -0.18f
    private var hoverSwitchTimer: Float = 0f
    private var orbitDirection: Float = 1f
    private var swordSlashTimer: Float = 0f
    private var swordSlashCounter: Int = 0
    private var swordSlashDir: Int = 1

    var bossHitFlash: Float = 0f
        private set
    var attackPulse: Float = 0f
        private set

    var playerX: Float = 0.5f
        private set
    var playerY: Float = 0.79f
        private set
    var playerHp: Int = 5
        private set
    var hitsTaken: Int = 0
        private set
    var invulnTimer: Float = 0f
        private set

    var elapsedSec: Float = 0f
        private set
    var screenShake: Float = 0f
        private set
    var fakeCrashTimer: Float = 0f
        private set
    private var phase3CrashTriggered: Boolean = false
    var phaseTransitionFlash: Float = 0f
        private set
    var playerHitFlash: Float = 0f
        private set

    var activeQuote: String = ""
        private set
    var quoteTimer: Float = 0f
        private set

    val projectiles = ArrayList<Projectile>(220)
    val beams = ArrayList<BeamHazard>(32)
    val orbs = ArrayList<LightOrb>(4)
    val counterBeams = ArrayList<CounterBeam>(6)
    val particles = ArrayList<Particle>(140)
    val bossGhosts = ArrayList<GhostTrail>(16)
    val floatingTexts = ArrayList<FloatingHitText>(12)
    val hitRings = ArrayList<HitRing>(8)
    val smashFists = ArrayList<SmashFistPair>(6)
    val backgroundStars = ArrayList<BackgroundStarHazard>(16)
    val fallingGalaxies = ArrayList<FallingGalaxyHazard>(16)
    val screenCracks = ArrayList<ScreenSplitCrack>(20)
    val decorativeDaggers = ArrayList<DecorativeDagger>(120)
    val daggerTelegraphLines = ArrayList<DaggerLineTelegraph>(24)

    var controlledStarState: ControlledStarState? = null
        private set
    var supernovaBlastState: SupernovaBlastState? = null
        private set
    var blackHoleState: BlackHoleState? = null
        private set
    var solarNeedleWaveState: SolarNeedleWaveState? = null
        private set
    var swordState: SwordConstellationState? = null
        private set
    var clockState: ClockState? = null
        private set
    var superCosmicBeamState: SuperCosmicBeamState? = null
        private set
    var divineRoseState: DivineRoseState? = null
        private set
    var lightSlashBurst: LightSlashBurst? = null
        private set
    var introAnimationState: IntroAnimationState? = null
        private set
    var deathAnimationState: DeathAnimationState? = null
        private set

    private var orbSpawnTimer: Float = 1.2f
    private var aspectRatio: Float = 1.8f
    private var ghostSpawnAccum: Float = 0f
    private var glassShatterPendingTimer: Float = 0f
    private var lastDaggerWaveAngle: Float = -10f
    private var decorativeDaggerAccum: Float = 0f
    private var blackHolePostBlastTimer: Float = 0f

    val playerHitRadius: Float = 0.014f
    val orbPickupRadius: Float = 0.072f

    fun startRun(difficulty: NamelessDeityDifficulty, playIntro: Boolean = false): List<EngineEvent> {
        this.difficulty = difficulty
        bossHp = 100f
        bossPhase = 1
        cycleIndex = 0
        currentState = PHASE_1_CYCLE[0]
        stateTimer = 0f
        stateSubStep = 0
        stateCounter = 0
        stateAccum = 0f
        postStateHoldTimer = 0.45f

        bossVx = 0f
        bossVy = 0f
        bossTiltDeg = 0f
        bossZPosition = 0f

        wingPhase = 0.1f
        updateWingGeometry()

        teleportActive = false
        teleportInterpolant = 0f
        teleportScaleX = 1f
        teleportScaleY = 1f

        handSpreadFactor = 1f
        handRaiseLeft = 0f
        handRaiseRight = 0f
        extraHandsVisible = false
        multiArmFanIntensity = 0f
        lastDaggerWaveAngle = -10f
        decorativeDaggerAccum = 0f
        blackHolePostBlastTimer = 0f

        relativeDarkening = 0f
        darknessOverlay = 0f
        kaleidoscopeIntensity = 0f
        hoverOffsetX = 0.26f
        hoverOffsetY = -0.18f
        hoverSwitchTimer = 0f
        orbitDirection = 1f
        swordSlashTimer = 0f
        swordSlashCounter = 0
        swordSlashDir = 1

        bossHitFlash = 0f
        attackPulse = 0f

        playerX = 0.5f
        playerY = 0.79f
        playerHp = difficulty.maxHp
        hitsTaken = 0
        invulnTimer = 0f

        elapsedSec = 0f
        fakeCrashTimer = 0f
        phase3CrashTriggered = false
        playerHitFlash = 0f

        clearAllHazards()
        orbs.clear()
        counterBeams.clear()
        particles.clear()
        bossGhosts.clear()
        floatingTexts.clear()
        hitRings.clear()

        orbSpawnTimer = 1.2f
        ghostSpawnAccum = 0f

        if (playIntro) {
            status = BattlePhaseStatus.INTRO_ANIMATION
            bossX = 0.5f
            bossY = 0.44f
            bossZPosition = 3.2f
            bossDepthScale = 0.65f
            bossOpacity = 0f
            censorX = 0.5f
            censorY = 0.42f
            screenShake = 0.03f
            phaseTransitionFlash = 0f
            activeQuote = ""
            quoteTimer = 0f
            introAnimationState = IntroAnimationState(
                timer = 0f,
                stage = 1,
                forestAlpha = 1f,
                stormSkyAlpha = 1f
            )
            return listOf(EngineEvent.INTRO)
        }

        status = BattlePhaseStatus.PLAYING
        bossX = 0.5f
        bossY = 0.22f
        bossDepthScale = 1f
        bossOpacity = 1f
        censorX = 0.5f
        censorY = 0.20f
        screenShake = 0f
        phaseTransitionFlash = 0.45f
        showQuote("Смертный взор осмелился искать Моё имя...", 3.4f)
        return listOf(EngineEvent.INTRO)
    }

    fun pause() {
        if (status == BattlePhaseStatus.PLAYING) {
            status = BattlePhaseStatus.PAUSED
        }
    }

    fun resume() {
        if (status == BattlePhaseStatus.PAUSED) {
            status = BattlePhaseStatus.PLAYING
        }
    }

    fun moveBy(dxNorm: Float, dyNorm: Float) {
        if (status != BattlePhaseStatus.PLAYING || fakeCrashTimer > 0f) return
        playerX = (playerX + dxNorm).coerceIn(0.055f, 0.945f)
        playerY = (playerY + dyNorm).coerceIn(0.14f, 0.93f)
    }

    // ---- Клавиатура и мышь (Desktop) ----

    /** Выстрел взгляда: летит от игрока к курсору и ранит божество, пока то на арене. */
    class GazeShot(var x: Float, var y: Float, val vx: Float, val vy: Float, var life: Float)

    /** Направление движения клавишами (нормированный вектор) и угол прицела к курсору, радианы. */
    var moveInputX = 0f
        private set
    var moveInputY = 0f
        private set
    var aimAngle = 0f
        private set
    var firing = false
        private set
    val gazeShots = ArrayList<GazeShot>(16)
    var dashTimer = 0f
        private set
    var dashCooldownTimer = 0f
        private set
    private var gazeFireCooldown = 0f
    private var dashDirX = 0f
    private var dashDirY = 0f

    /** Куда идти клавишами: вектор нормируется, нули — стоять. */
    fun setMoveInput(dx: Float, dy: Float) {
        val len = sqrt(dx * dx + dy * dy)
        if (len < 0.001f) {
            moveInputX = 0f
            moveInputY = 0f
        } else {
            moveInputX = dx / len
            moveInputY = dy / len
        }
    }

    /** Куда смотрит игрок: угол от игрока к курсору, радианы. */
    fun setAimAngle(angle: Float) {
        aimAngle = angle
    }

    /** ЛКМ жата — взгляд стреляет в такт, пока кнопку держат. */
    fun setFiring(value: Boolean) {
        firing = value
    }

    /** Рывок в сторону движения, а стоя — к курсору; на время рывка игрок неуязвим. */
    fun triggerDash(): Boolean {
        if (status != BattlePhaseStatus.PLAYING || fakeCrashTimer > 0f) return false
        if (dashTimer > 0f || dashCooldownTimer > 0f) return false
        if (moveInputX != 0f || moveInputY != 0f) {
            dashDirX = moveInputX
            dashDirY = moveInputY
        } else {
            dashDirX = cos(aimAngle)
            dashDirY = sin(aimAngle)
        }
        dashTimer = KEY_DASH_DURATION_SEC
        dashCooldownTimer = KEY_DASH_COOLDOWN_SEC
        invulnTimer = max(invulnTimer, KEY_DASH_GRACE_SEC)
        spawnBurst(playerX, playerY, 10, colorKind = 1)
        return true
    }

    /** Игра не идёт — клавиши и выстрелы не висят над паузой. */
    private fun resetDirectControl() {
        moveInputX = 0f
        moveInputY = 0f
        firing = false
        dashTimer = 0f
        gazeShots.clear()
    }

    /** Божество на арене (не растворилось и не ушло вглубь) — по нему можно попасть. */
    private fun bossIsOnStage(): Boolean = bossOpacity >= 0.30f && bossZPosition < 2.2f

    /** Движение, рывок и выстрелы взгляда; пока экран ничего не передавал, здесь нули — как с пальцем. */
    private fun updateDirectControl(dt: Float, events: MutableList<EngineEvent>) {
        dashCooldownTimer = max(0f, dashCooldownTimer - dt)
        if (dashTimer > 0f) {
            dashTimer = max(0f, dashTimer - dt)
            moveBy(dashDirX * KEY_DASH_SPEED * dt, dashDirY * KEY_DASH_SPEED * dt)
        } else if (moveInputX != 0f || moveInputY != 0f) {
            moveBy(moveInputX * KEY_MOVE_SPEED * dt, moveInputY * KEY_MOVE_SPEED * dt)
        }

        gazeFireCooldown = max(0f, gazeFireCooldown - dt)
        if (firing && gazeFireCooldown == 0f) {
            gazeFireCooldown = GAZE_FIRE_INTERVAL_SEC
            gazeShots.add(GazeShot(playerX, playerY, cos(aimAngle) * GAZE_SPEED, sin(aimAngle) * GAZE_SPEED, 2f))
        }

        for (i in gazeShots.indices.reversed()) {
            val shot = gazeShots[i]
            shot.x += shot.vx * dt
            shot.y += shot.vy * dt
            shot.life -= dt
            val hitBoss = shot.life > 0f && bossIsOnStage() &&
                aspectDist(shot.x, shot.y, bossX, bossY) <= GAZE_HIT_RADIUS
            val gone = shot.life <= 0f || shot.x < -0.08f || shot.x > 1.08f || shot.y < -0.08f || shot.y > 1.08f
            if (!hitBoss && !gone) continue
            gazeShots.removeAt(i)
            if (!hitBoss) continue
            spawnBurst(shot.x, shot.y, 5, colorKind = 1)
            events.addAll(damageBoss(GAZE_DAMAGE, label = "-${GAZE_DAMAGE}%"))
            if (status != BattlePhaseStatus.PLAYING) {
                gazeShots.clear()
                return
            }
        }
    }

    private fun updateWingGeometry() {
        val (ang, sq) = evaluateNamelessWingCurves(wingPhase)
        wingAngleDeg = ang
        wingSquish = sq
    }

    private fun advanceWingCycle(dt: Float, periodSec: Float, events: MutableList<EngineEvent>, allowSound: Boolean) {
        val prevU = wingPhase - floor(wingPhase)
        wingPhase += dt / max(0.35f, periodSec)
        val currU = wingPhase - floor(wingPhase)
        updateWingGeometry()

        val wrappedAcrossStrike = (prevU < 0.44f && currU >= 0.44f) || (currU < prevU && prevU < 0.44f)
        if (allowSound && wrappedAcrossStrike && bossOpacity >= 0.30f && bossZPosition < 2.2f && currentState != NamelessAIType.CRUSH_STAR_INTO_QUASAR) {
            events.add(EngineEvent.WING_FLAP)
        }
    }

    fun skipIntroAnimation(): List<EngineEvent> {
        if (status != BattlePhaseStatus.INTRO_ANIMATION) return emptyList()
        val events = ArrayList<EngineEvent>(2)
        completeIntro(events, skipped = true)
        return events
    }

    private fun completeIntro(events: MutableList<EngineEvent>, skipped: Boolean) {
        status = BattlePhaseStatus.PLAYING
        introAnimationState = null
        elapsedSec = 0f
        stateTimer = 0f
        postStateHoldTimer = 0.45f
        bossX = 0.5f
        bossY = 0.22f
        bossVx = 0f
        bossVy = 0f
        bossTiltDeg = 0f
        bossZPosition = 0f
        bossDepthScale = 1f
        bossOpacity = 1f
        teleportScaleX = 1f
        teleportScaleY = 1f
        censorX = 0.5f
        censorY = 0.198f
        handSpreadFactor = 1f
        handRaiseLeft = 0f
        handRaiseRight = 0f
        relativeDarkening = 0f
        darknessOverlay = 0f
        phaseTransitionFlash = if (skipped) 0.40f else 0.55f
        screenShake = if (skipped) 0.14f else 0.22f
        showQuote("Смертный взор осмелился искать Моё имя...", 3.4f)
        events.add(EngineEvent.SNAP)
    }

    fun skipDeathAnimation(): List<EngineEvent> {
        if (status != BattlePhaseStatus.DEATH_ANIMATION) return emptyList()
        val events = ArrayList<EngineEvent>(2)
        completeVictory(events)
        return events
    }

    private fun completeVictory(events: MutableList<EngineEvent>) {
        status = BattlePhaseStatus.VICTORY
        deathAnimationState = null
        screenCracks.clear()
        bossZPosition = 0f
        bossDepthScale = 1f
        bossOpacity = 1f
        censorX = bossX
        censorY = bossY - 0.022f
        phaseTransitionFlash = 0.65f
        screenShake = 0.30f
        showQuote("Ты прошёл Моё испытание. Можешь гордиться собой.", 8f)
        events.add(EngineEvent.VICTORY)
    }

    fun step(rawDt: Float, arenaAspectRatio: Float = 1.8f): List<EngineEvent> {
        val dt = rawDt.coerceIn(0f, 0.05f)
        aspectRatio = arenaAspectRatio.coerceIn(1.1f, 2.6f)
        val events = ArrayList<EngineEvent>(6)
        if (status != BattlePhaseStatus.PLAYING) resetDirectControl()

        if (status == BattlePhaseStatus.MENU) {
            elapsedSec += dt
            advanceWingCycle(dt, 1.45f, events, allowSound = false)
            bossX = 0.5f + 0.030f * sin(elapsedSec * 0.75f)
            bossY = 0.27f + 0.012f * cos(elapsedSec * 1.15f)
            bossTiltDeg = cos(elapsedSec * 0.75f) * 2.8f
            bossZPosition = 0f
            bossDepthScale = 1f
            bossOpacity = 1f
            teleportScaleX = 1f
            teleportScaleY = 1f
            handSpreadFactor = 1f + 0.03f * sin(elapsedSec * 1.15f)
            handRaiseLeft = 0.04f * sin(elapsedSec * 1.15f)
            handRaiseRight = 0.04f * sin(elapsedSec * 1.15f + 0.35f)
            multiArmFanIntensity = 0f
            censorX = bossX
            censorY = bossY - 0.022f
            return events
        }

        if (status == BattlePhaseStatus.INTRO_ANIMATION) {
            screenShake = max(0f, screenShake - dt * 2.1f)
            phaseTransitionFlash = max(0f, phaseTransitionFlash - dt * 1.8f)
            updateParticles(dt)
            updateFeedbackEffects(dt)
            updateIntroAnimation(dt, events)
            return events
        }

        if (status == BattlePhaseStatus.DEATH_ANIMATION) {
            bossHitFlash = max(0f, bossHitFlash - dt * 3.8f)
            playerHitFlash = max(0f, playerHitFlash - dt * 2.8f)
            screenShake = max(0f, screenShake - dt * 2.1f)
            phaseTransitionFlash = max(0f, phaseTransitionFlash - dt * 1.6f)
            advanceWingCycle(dt, 0.90f, events, allowSound = false)
            updateParticles(dt)
            updateFeedbackEffects(dt)
            for (i in counterBeams.indices.reversed()) {
                counterBeams[i].timer += dt
                if (counterBeams[i].timer >= counterBeams[i].duration) counterBeams.removeAt(i)
            }
            for (i in screenCracks.indices.reversed()) {
                screenCracks[i].life -= dt
                if (screenCracks[i].life <= 0f) screenCracks.removeAt(i)
            }
            updateDeathAnimation(dt, events)
            return events
        }

        if (status != BattlePhaseStatus.PLAYING) {
            playerHitFlash = max(0f, playerHitFlash - dt * 2.8f)
            updateParticles(dt)
            updateFeedbackEffects(dt)
            return events
        }

        elapsedSec += dt
        bossHitFlash = max(0f, bossHitFlash - dt * 3.8f)
        attackPulse = max(0f, attackPulse - dt * 2.1f)
        playerHitFlash = max(0f, playerHitFlash - dt * 2.8f)
        screenShake = max(0f, screenShake - dt * 2.5f)
        phaseTransitionFlash = max(0f, phaseTransitionFlash - dt * 1.4f)
        if (quoteTimer > 0f) quoteTimer = max(0f, quoteTimer - dt)
        updateFeedbackEffects(dt)

        // Оверлей ложного глитч-вылета при переходе в 3-ю фазу
        if (fakeCrashTimer > 0f) {
            fakeCrashTimer = max(0f, fakeCrashTimer - dt)
            updateParticles(dt)
            if (fakeCrashTimer == 0f) {
                phaseTransitionFlash = 0.85f
                screenShake = 0.55f
                showQuote("ТЫ НЕ УЙДЁШЬ. ПОСМОТРИ НА СВЕТ.", 3.6f)
                events.add(EngineEvent.GLITCH)
                enterNextCycleState(events)
            }
            return events
        }

        invulnTimer = max(0f, invulnTimer - dt)

        updateDirectControl(dt, events)

        val oldBossX = bossX
        val oldBossY = bossY

        // Обновляем кинематографичный телепорт (если активен)
        updateTeleportVisuals(dt, events)

        // Софт-затухание затемнения, многорукого веера и калейдоскопа по умолчанию
        relativeDarkening = max(0f, relativeDarkening - dt * 0.35f)
        darknessOverlay = max(0f, darknessOverlay - dt * 0.90f)
        multiArmFanIntensity = max(0f, multiArmFanIntensity - dt * 2.4f)
        val targetKaleido = if (bossPhase == 2) 0.22f else 0f
        kaleidoscopeIntensity += (targetKaleido - kaleidoscopeIntensity) * min(1f, dt * 2.2f)

        // Обновляем AI State Machine
        stateTimer += dt
        if (postStateHoldTimer > 0f) {
            postStateHoldTimer = max(0f, postStateHoldTimer - dt)
        }
        runCurrentStateBehavior(dt, events)

        // Z-глубина (Перспектива и масштаб из BehaviorUtilities)
        bossDepthScale = 1f / (bossZPosition.coerceAtLeast(0f) + 1f)

        // Интеграция скорости полёта и мягкое удержание в границах арены
        integrateBossMovement(dt)

        // Прерывистое движение цензора (NamelessDeityBoss.cs lines 585-592)
        val frameMove = aspectDist(oldBossX, oldBossY, bossX, bossY)
        val idealCensorX = bossX
        val idealCensorY = bossY - 0.022f * bossDepthScale * teleportScaleY
        if (frameMove >= 0.030f || aspectDist(censorX, censorY, idealCensorX, idealCensorY) >= 0.020f || bossZPosition >= 1.8f || teleportActive) {
            censorX = idealCensorX
            censorY = idealCensorY
        }

        // Остаточные следы при высокой скорости или нахождении на заднем плане
        val bossSpeed = sqrt(bossVx * bossVx + (bossVy * aspectRatio) * (bossVy * aspectRatio))
        if (bossOpacity > 0.2f && (bossSpeed > 0.42f || bossZPosition > 0.5f)) {
            ghostSpawnAccum += dt
            if (ghostSpawnAccum >= 0.055f) {
                ghostSpawnAccum = 0f
                if (bossGhosts.size >= 14) bossGhosts.removeAt(0)
                bossGhosts.add(GhostTrail(bossX, bossY, 0.28f, scale = bossDepthScale))
            }
        } else {
            ghostSpawnAccum = 0f
        }
        for (i in bossGhosts.indices.reversed()) {
            bossGhosts[i].life -= dt
            if (bossGhosts[i].life <= 0f) bossGhosts.removeAt(i)
        }

        for (i in counterBeams.indices.reversed()) {
            counterBeams[i].timer += dt
            if (counterBeams[i].timer >= counterBeams[i].duration) counterBeams.removeAt(i)
        }
        updateParticles(dt)

        // Вспышка «расколотого стекла» при одновременном ударе Screen Slices
        if (glassShatterPendingTimer > 0f) {
            glassShatterPendingTimer = max(0f, glassShatterPendingTimer - dt)
            if (glassShatterPendingTimer == 0f) {
                phaseTransitionFlash = 0.55f
                screenShake = 0.6f
                events.add(EngineEvent.SLASH)
            }
        }

        // Обновление активных снарядов и опасных зон
        updateActiveHazards(dt, events)

        // Спавн и подбор световых сфер игрока
        orbSpawnTimer -= dt
        if (orbSpawnTimer <= 0f) {
            if (orbs.size < 2) {
                spawnLightOrb()
            }
            orbSpawnTimer = when (bossPhase) {
                1 -> 2.35f
                2 -> 2.20f
                else -> 2.00f
            }
        }

        for (i in orbs.indices.reversed()) {
            val orb = orbs[i]
            orb.age += dt
            if (orb.age >= orb.lifeTime) {
                orbs.removeAt(i)
                continue
            }
            if (aspectDist(playerX, playerY, orb.x, orb.y) <= orbPickupRadius) {
                orbs.removeAt(i)
                counterBeams.add(CounterBeam(orb.x, orb.y))
                spawnBurst(orb.x, orb.y, 12, colorKind = 1)
                spawnBurst(bossX, bossY, 10, colorKind = 0)
                events.add(EngineEvent.ORB_COLLECT)
                events.addAll(damageBoss(difficulty.damagePerOrb))
                if (status != BattlePhaseStatus.PLAYING) {
                    return events
                }
            }
        }

        // Проверка попаданий по игроку (корпус босса НЕ бьёт игрока!)
        if (invulnTimer <= 0f && checkPlayerCollision()) {
            applyPlayerHit(events)
            if (status != BattlePhaseStatus.PLAYING) {
                return events
            }
        }

        return events
    }

    private fun startTeleport(destX: Float, destY: Float, durationSec: Float, events: MutableList<EngineEvent>) {
        teleportActive = true
        teleportTimer = 0f
        teleportDuration = durationSec.coerceAtLeast(0.18f)
        teleportDestX = destX.coerceIn(0.14f, 0.86f)
        teleportDestY = destY.coerceIn(0.14f, 0.78f)
        teleportSwapped = false
        events.add(EngineEvent.TELEPORT_IN)
    }

    private fun updateTeleportVisuals(dt: Float, events: MutableList<EngineEvent>) {
        if (!teleportActive) {
            teleportInterpolant = 0f
            teleportScaleX = 1f
            teleportScaleY = 1f
            return
        }
        teleportTimer += dt
        val p = (teleportTimer / teleportDuration).coerceIn(0f, 1f)
        teleportInterpolant = p

        if (p >= 0.5f && !teleportSwapped) {
            teleportSwapped = true
            spawnBurst(bossX, bossY, 14, colorKind = 0)
            bossX = teleportDestX
            bossY = teleportDestY
            bossVx = 0f
            bossVy = 0f
            censorX = bossX
            censorY = bossY - 0.022f * bossDepthScale
            spawnBurst(bossX, bossY, 16, colorKind = 0)
            events.add(EngineEvent.TELEPORT_OUT)
        }

        when {
            p <= 0.25f -> {
                val t = p / 0.25f
                val bump = sin(t * PI.toFloat())
                teleportScaleX = 1f + 0.4f * bump
                teleportScaleY = 1f - 0.9f * (t * t)
            }
            p <= 0.5f -> {
                val t = ((0.5f - p) / 0.25f).coerceIn(0f, 1f).pow(1.02f)
                teleportScaleX = t
                teleportScaleY = t * 0.1f
            }
            else -> {
                val t = ((p - 0.5f) / 0.42f).coerceIn(0f, 1f)
                val verticalOvershoot = sin(t * 1.96f).pow(6) * 1.594424f
                teleportScaleX = t
                teleportScaleY = verticalOvershoot.coerceIn(0.01f, 1.6f)
            }
        }

        if (p >= 1f) {
            teleportActive = false
            teleportInterpolant = 0f
            teleportScaleX = 1f
            teleportScaleY = 1f
        }
    }

    private fun smoothFlyNear(destX: Float, destY: Float, accel: Float, drag: Float, dt: Float) {
        val stepFrames = dt * 60f
        val dx = destX.coerceIn(0.12f, 0.88f) - bossX
        val dy = destY.coerceIn(0.13f, 0.85f) - bossY
        val dragPow = drag.coerceIn(0.6f, 0.98f).pow(stepFrames)
        bossVx = bossVx * dragPow + dx * accel * 60f * dt
        bossVy = bossVy * dragPow + dy * accel * 60f * dt
    }

    private fun integrateBossMovement(dt: Float) {
        val aspectSpd = sqrt(bossVx * bossVx + (bossVy * aspectRatio) * (bossVy * aspectRatio))
        val maxSpd = if (bossPhase >= 3) 1.55f else if (bossPhase == 2) 1.32f else 1.15f
        if (aspectSpd > maxSpd && aspectSpd > 0.001f) {
            val k = maxSpd / aspectSpd
            bossVx *= k
            bossVy *= k
        }
        val rawX = bossX + bossVx * dt
        val rawY = bossY + bossVy * dt
        bossX = rawX.coerceIn(0.12f, 0.88f)
        bossY = rawY.coerceIn(0.13f, 0.85f)
        if (rawX != bossX) bossVx *= 0.35f
        if (rawY != bossY) bossVy *= 0.35f

        val idealTilt = (bossVx * 17f).coerceIn(-12f, 12f)
        bossTiltDeg += (idealTilt - bossTiltDeg) * min(1f, dt * 8f)
    }

    private fun currentPhaseCycle(): List<NamelessAIType> = when (bossPhase) {
        1 -> PHASE_1_CYCLE
        2 -> PHASE_2_CYCLE
        else -> PHASE_3_CYCLE
    }

    private fun enterNextCycleState(events: MutableList<EngineEvent>) {
        val cycle = currentPhaseCycle()
        val nextType = cycle[cycleIndex % cycle.size]
        cycleIndex = (cycleIndex + 1) % cycle.size
        transitionToState(nextType, events)
    }

    private fun transitionToState(next: NamelessAIType, events: MutableList<EngineEvent>) {
        currentState = next
        stateTimer = 0f
        stateSubStep = 0
        stateCounter = 0
        stateAccum = 0f
        attackPulse = 0.8f
        handSpreadFactor = 1f
        handRaiseLeft = 0f
        handRaiseRight = 0f
        extraHandsVisible = false
        multiArmFanIntensity = 0f
        lastDaggerWaveAngle = -10f
        decorativeDaggerAccum = 0f
        blackHolePostBlastTimer = 0f
        bossOpacity = 1f
        swordState = null
        if (next != NamelessAIType.CRUSH_STAR_INTO_QUASAR) {
            controlledStarState = null
            solarNeedleWaveState = null
        } else {
            solarNeedleWaveState = null
        }
        if (next != NamelessAIType.REALITY_TEAR_DAGGERS) {
            daggerTelegraphLines.clear()
        }
        blackHolePostBlastTimer = 0f
        decorativeDaggerAccum = 0f
        if (next != NamelessAIType.CLOCK_CONSTELLATION) {
            clockState = null
        }
        if (next != NamelessAIType.SUPER_COSMIC_LASERBEAM) {
            superCosmicBeamState = null
        }
        if (next != NamelessAIType.MOMENT_OF_CREATION) {
            divineRoseState = null
        }
        if (next != NamelessAIType.DARKNESS_WITH_LIGHT_SLASHES) {
            lightSlashBurst = null
        }
    }

    private fun runCurrentStateBehavior(dt: Float, events: MutableList<EngineEvent>) {
        when (currentState) {
            NamelessAIType.ENTER_PHASE_2 -> {
                advanceWingCycle(dt, 1.15f, events, allowSound = true)
                bossZPosition += (0f - bossZPosition) * min(1f, dt * 5f)
                bossOpacity = 1f
                kaleidoscopeIntensity = min(0.35f, stateTimer / 1.2f)
                smoothFlyNear(0.5f, 0.25f, accel = 0.08f, drag = 0.90f, dt = dt)
                if (stateTimer >= 1.35f) {
                    enterNextCycleState(events)
                }
            }

            NamelessAIType.ENTER_PHASE_3 -> {
                advanceWingCycle(dt, 0.95f, events, allowSound = false)
                bossZPosition = 0f
                if (stateTimer >= 0.2f) {
                    enterNextCycleState(events)
                }
            }

            // 1. ArcingEyeStarbursts (Фаза 1): быстрый облёт игрока, затем веер дуговых звёзд из глаза + кольцо всплеска
            NamelessAIType.ARCING_EYE_STARBURSTS -> {
                advanceWingCycle(dt, 1.10f, events, allowSound = true)
                bossZPosition += (0f - bossZPosition) * min(1f, dt * 6f)
                val shootDelay = 1.05f
                val burstSpan = 0.72f
                val totalDur = shootDelay + burstSpan + 1.05f

                hoverSwitchTimer += dt
                if (hoverSwitchTimer >= 0.45f) {
                    hoverSwitchTimer = 0f
                    orbitDirection = -orbitDirection
                    hoverOffsetX = orbitDirection * (0.24f + random.nextFloat() * 0.14f)
                    hoverOffsetY = -(0.22f + random.nextFloat() * 0.18f)
                }
                val destX = (playerX + hoverOffsetX).coerceIn(0.14f, 0.86f)
                val destY = (playerY + hoverOffsetY).coerceIn(0.15f, 0.78f)
                smoothFlyNear(destX, destY, accel = 0.14f, drag = 0.88f, dt = dt)

                if (stateSubStep == 0 && stateTimer >= shootDelay) {
                    stateSubStep = 1
                    attackPulse = 1f
                    screenShake = 0.40f
                    events.add(EngineEvent.SUPERNOVA)
                    val radialCount = 12
                    val aim = atan2((playerY - bossY) * aspectRatio, playerX - bossX)
                    for (i in 0 until radialCount) {
                        val a = aim + i * (2f * PI.toFloat() / radialCount)
                        val spd = 0.24f
                        addProjectile(Projectile(bossX, bossY, cos(a) * spd, sin(a) * (spd / aspectRatio), 0.016f, kind = 0))
                    }
                }
                if (stateTimer >= shootDelay && stateTimer <= shootDelay + burstSpan) {
                    stateAccum += dt
                    val rate = 0.068f
                    if (stateAccum >= rate && stateCounter < 11) {
                        stateAccum -= rate
                        val frac = (stateCounter / 10f) - 0.5f
                        val aim = atan2((playerY - bossY) * aspectRatio, playerX - bossX)
                        val a = aim + frac * 2.4f
                        val spd = 0.42f
                        addProjectile(
                            Projectile(
                                x = bossX,
                                y = bossY,
                                vx = cos(a) * spd,
                                vy = sin(a) * (spd / aspectRatio),
                                radius = 0.017f,
                                kind = 0,
                                turnRate = -frac * 0.85f
                            )
                        )
                        if (stateCounter % 3 == 0) events.add(EngineEvent.SNAP)
                        stateCounter++
                    }
                }
                if (stateTimer >= totalDur) {
                    enterNextCycleState(events)
                }
            }

            // 2. ConjureExplodingStars (Фаза 1): подлёт над игроком, щелчок пальцами и сходящееся кольцо огненных звёзд с окнами
            NamelessAIType.CONJURE_EXPLODING_STARS -> {
                advanceWingCycle(dt, 1.25f, events, allowSound = true)
                bossZPosition += (0f - bossZPosition) * min(1f, dt * 6f)
                smoothFlyNear(playerX.coerceIn(0.18f, 0.82f), (playerY - 0.34f).coerceIn(0.14f, 0.54f), accel = 0.14f, drag = 0.88f, dt = dt)

                handSpreadFactor = 0.82f
                if (stateSubStep == 0 && stateTimer >= 0.48f) {
                    stateSubStep = 1
                    handRaiseRight = 1f
                    events.add(EngineEvent.SNAP)
                    screenShake = 0.32f
                    val total = 11
                    val skipA = random.nextInt(total)
                    val skipB = (skipA + 1) % total
                    val skipC = (skipA + 2) % total
                    val rStart = 0.36f
                    val spd = 0.22f
                    for (i in 0 until total) {
                        if (i == skipA || i == skipB || i == skipC) continue
                        val a = i * (2f * PI.toFloat() / total)
                        val px = (playerX + cos(a) * rStart).coerceIn(0.03f, 0.97f)
                        val py = (playerY + sin(a) * (rStart / aspectRatio)).coerceIn(0.16f, 0.96f)
                        val dx = playerX - px
                        val dy = (playerY - py) * aspectRatio
                        val d = max(0.05f, sqrt(dx * dx + dy * dy))
                        addProjectile(Projectile(px, py, (dx / d) * spd, (dy / d) * (spd / aspectRatio), 0.017f, kind = 0))
                    }
                }
                if (stateTimer >= 2.25f) {
                    enterNextCycleState(events)
                }
            }

            // 3. RealityTearDaggers (Фаза 1): отлёт на задний план, 8 рук веером, сотни визуальных клинков + волны полос под любыми углами
            NamelessAIType.REALITY_TEAR_DAGGERS -> {
                advanceWingCycle(dt, 1.12f, events, allowSound = true)
                val riseSec = 0.52f
                val totalWaves = 4
                val waveInterval = 0.88f

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    events.add(EngineEvent.MUMBLE)
                }

                if (stateCounter < totalWaves) {
                    val targetZ = 1.85f
                    bossZPosition += (targetZ - bossZPosition) * min(1f, dt * 4.8f)
                    multiArmFanIntensity = min(1f, multiArmFanIntensity + dt * 5.2f)
                } else {
                    bossZPosition += (0f - bossZPosition) * min(1f, dt * 4.5f)
                    multiArmFanIntensity = max(0f, multiArmFanIntensity - dt * 3.5f)
                }

                val destX = 0.50f + sin(elapsedSec * 1.9f) * 0.14f
                val destY = 0.26f + cos(elapsedSec * 1.5f) * 0.035f
                smoothFlyNear(destX, destY, accel = 0.09f, drag = 0.90f, dt = dt)

                // Сотни чисто визуальных клинков, вылетающих веером от многорукого босса на заднем плане (БЕЗ ХИТБОКСА!)
                if (stateTimer >= 0.30f && stateCounter < totalWaves) {
                    decorativeDaggerAccum += dt
                    if (decorativeDaggerAccum >= 0.035f) {
                        decorativeDaggerAccum -= 0.035f
                        val sweep = elapsedSec * 5.4f
                        for (k in 0 until 4) {
                            if (decorativeDaggers.size >= 115) decorativeDaggers.removeAt(0)
                            val side = if (k % 2 == 0) -1f else 1f
                            val baseAng = if (side < 0f) PI.toFloat() else 0f
                            val fanOffset = sin(sweep + k * 1.55f) * 1.15f + (random.nextFloat() - 0.5f) * 0.42f
                            val ang = baseAng + fanOffset
                            val spd = 0.95f + random.nextFloat() * 0.55f
                            val originX = bossX + side * (0.08f + random.nextFloat() * 0.06f)
                            val originY = bossY + (random.nextFloat() - 0.5f) * 0.08f
                            decorativeDaggers.add(
                                DecorativeDagger(
                                    x = originX,
                                    y = originY,
                                    vx = cos(ang) * spd,
                                    vy = sin(ang) * (spd / aspectRatio),
                                    maxLife = 0.55f + random.nextFloat() * 0.22f,
                                    colorKind = (k + (elapsedSec * 10f).toInt()) % 3
                                )
                            )
                        }
                    }
                }

                // Боевые волны параллельных полос клинков под абсолютно любым случайным углом
                if (stateTimer >= riseSec && stateCounter < totalWaves) {
                    stateAccum += dt
                    val shouldSpawn = (stateCounter == 0 && stateAccum >= 0.05f) || stateAccum >= waveInterval
                    if (shouldSpawn) {
                        stateAccum = 0f
                        handRaiseLeft = 0.75f
                        handRaiseRight = 0.75f
                        events.add(EngineEvent.SLICE_WARN)

                        var waveAngle = random.nextFloat() * 2f * PI.toFloat()
                        if (lastDaggerWaveAngle > -5f) {
                            var delta = abs(waveAngle - lastDaggerWaveAngle)
                            while (delta > PI.toFloat()) delta = abs(delta - 2f * PI.toFloat())
                            if (delta < 0.62f) {
                                waveAngle = (lastDaggerWaveAngle + 0.85f + random.nextFloat() * 1.4f) % (2f * PI.toFloat())
                            }
                        }
                        lastDaggerWaveAngle = waveAngle

                        val ux = cos(waveAngle)
                        val uy = sin(waveAngle)
                        val nx = -uy
                        val ny = ux
                        val spacing = 0.19f
                        val laneCount = 5
                        val laneJitter = (random.nextFloat() - 0.5f) * 0.08f
                        val halfSpan = 0.84f

                        for (lane in 0 until laneCount) {
                            val offset = (lane - (laneCount - 1) * 0.5f) * spacing + laneJitter
                            val midX = 0.50f + nx * offset
                            val midY = 0.52f + (ny / aspectRatio) * offset
                            val startX = midX - ux * halfSpan
                            val startY = midY - (uy / aspectRatio) * halfSpan
                            val endX = midX + ux * halfSpan
                            val endY = midY + (uy / aspectRatio) * halfSpan
                            daggerTelegraphLines.add(
                                DaggerLineTelegraph(
                                    startX = startX,
                                    startY = startY,
                                    endX = endX,
                                    endY = endY,
                                    angle = waveAngle,
                                    telegraphSec = 0.56f,
                                    lingerSec = 0.34f
                                )
                            )
                        }
                        stateCounter++
                    }
                }

                if (stateCounter >= totalWaves && stateTimer >= riseSec + totalWaves * waveInterval + 0.55f) {
                    multiArmFanIntensity = 0f
                    bossZPosition = 0f
                    enterNextCycleState(events)
                }
            }

            // 4. PerpendicularPortalLaserbeams (убрана из Фазы 1, перенаправляется на RealityTearDaggers)
            NamelessAIType.PERPENDICULAR_PORTAL_LASERBEAMS -> {
                transitionToState(NamelessAIType.REALITY_TEAR_DAGGERS, events)
            }

            // 5. SunBlenderBeams (Фаза 1/2): Солнце в центре над головой босса -> 3, затем 4, затем 5 крутящихся иголок-лучей!
            NamelessAIType.SUN_BLENDER_BEAMS -> {
                advanceWingCycle(dt, 1.08f, events, allowSound = true)
                bossZPosition += (0f - bossZPosition) * min(1f, dt * 6f)
                relativeDarkening = min(0.55f, relativeDarkening + dt * 1.4f)

                val sunTargetX = 0.50f
                val sunTargetY = 0.46f
                val bossHoldX = 0.50f
                val bossHoldY = 0.62f

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    startTeleport(bossHoldX, bossHoldY, 0.34f, events)
                    events.add(EngineEvent.MUMBLE)
                    controlledStarState = ControlledStarState(x = sunTargetX, y = sunTargetY, scale = 0.18f, pressure = 0f)
                }

                // Босс стоит строго в центре под Солнцем и держит его двумя поднятыми над головой руками
                smoothFlyNear(bossHoldX, bossHoldY, accel = 0.14f, drag = 0.86f, dt = dt)
                handRaiseLeft = 1.05f
                handRaiseRight = 1.05f
                handSpreadFactor = 0.78f

                controlledStarState?.let { st ->
                    // Увеличенное массивное Солнце над головой босса (масштаб 1.50x)
                    st.scale = min(1.50f, st.scale + dt * 2.15f)
                    st.x += (sunTargetX - st.x) * min(1f, dt * 10f)
                    st.y += (sunTargetY - st.y) * min(1f, dt * 10f)
                    solarNeedleWaveState?.let { snw ->
                        snw.cx = st.x
                        snw.cy = st.y
                    }
                }

                // 3 последовательные волны иголок: сначала 3, потом 4, потом 5 иголок (кручение -> остановка -> выстрел лучом)
                if (stateTimer >= 0.52f && solarNeedleWaveState == null) {
                    if (stateCounter < 3) {
                        val needles = 3 + stateCounter // 3, 4, 5
                        val baseAngle = random.nextFloat() * (2f * PI.toFloat())
                        val spinDir = if (stateCounter % 2 == 0) 1f else -1f
                        solarNeedleWaveState = SolarNeedleWaveState(
                            cx = sunTargetX,
                            cy = sunTargetY,
                            needleCount = needles,
                            angle = baseAngle,
                            spinSpeed = spinDir * (if (bossPhase >= 2) 2.65f else 2.25f),
                            spinDuration = if (bossPhase >= 2) 0.84f else 0.92f,
                            lockDuration = 0.34f,
                            fireDuration = 0.40f
                        )
                        events.add(EngineEvent.SNAP)
                        stateCounter++
                    } else {
                        // Все 3 волны (3 -> 4 -> 5) завершены — переходим прямо к сжатию Солнца в Чёрную дыру!
                        enterNextCycleState(events)
                    }
                }

                // Редкие огненные искры-кометы от солнца во время кручения иголок (как на 1-м скрине)
                solarNeedleWaveState?.let { snw ->
                    if (snw.timer < snw.spinDuration) {
                        stateAccum += dt
                        val sparkGap = if (bossPhase >= 2) 0.44f else 0.56f
                        if (stateAccum >= sparkGap) {
                            stateAccum = 0f
                            val a = atan2((playerY - snw.cy) * aspectRatio, playerX - snw.cx) + (random.nextFloat() - 0.5f) * 0.9f
                            val spd = 0.28f
                            addProjectile(Projectile(snw.cx, snw.cy, cos(a) * spd, sin(a) * (spd / aspectRatio), 0.015f, kind = 1))
                        }
                    }
                }
            }

            // 6. CrushStarIntoQuasar (Фаза 1/2): босс сверху центра сжимает солнце ПОД собой -> стационарная Чёрная дыра -> мега-взрыв!
            NamelessAIType.CRUSH_STAR_INTO_QUASAR -> {
                advanceWingCycle(dt, 1.0f, events, allowSound = false)
                relativeDarkening = min(0.84f, relativeDarkening + dt * 1.5f)

                val crushDur = 1.35f
                val centerX = 0.50f
                val centerY = 0.50f
                if (stateSubStep == 0) {
                    val star = controlledStarState ?: ControlledStarState(
                        x = centerX,
                        y = centerY,
                        scale = 1.50f,
                        pressure = 0f
                    ).also {
                        controlledStarState = it
                    }
                    if (stateTimer < crushDur) {
                        // Босс поднимается выше центра и сжимает солнце ПОД собой ровно в центре карты (0.50, 0.50)
                        smoothFlyNear(centerX, 0.28f, accel = 0.14f, drag = 0.85f, dt = dt)
                        val p = (stateTimer / crushDur).coerceIn(0f, 1f)
                        star.x += (centerX - star.x) * min(1f, dt * 8f)
                        star.y += (centerY - star.y) * min(1f, dt * 8f)
                        star.pressure = p
                        star.scale = if (p < 0.85f) {
                            1.50f - 0.72f * (p / 0.85f)
                        } else {
                            val collapseT = ((p - 0.85f) / 0.15f).coerceIn(0f, 1f)
                            0.78f * (1f - collapseT * collapseT)
                        }
                        extraHandsVisible = true
                        handRaiseLeft = -0.55f
                        handRaiseRight = -0.55f
                        handSpreadFactor = 1.18f - 0.56f * p
                    } else {
                        stateSubStep = 1
                        controlledStarState = null
                        solarNeedleWaveState = null
                        extraHandsVisible = false
                        events.add(EngineEvent.SUPERNOVA)
                        events.add(EngineEvent.BLACK_HOLE)
                        screenShake = 0.88f
                        phaseTransitionFlash = 0.65f
                        spawnBurst(centerX, centerY, 36, colorKind = 0)
                        spawnBurst(centerX, centerY, 18, colorKind = 2)
                        supernovaBlastState = SupernovaBlastState(x = centerX, y = centerY, duration = 1.35f)
                        blackHoleState = BlackHoleState(x = centerX, y = centerY, duration = 3.85f)
                        bossOpacity = 0.20f
                    }
                } else {
                    controlledStarState = null
                    smoothFlyNear(0.50f + sin(elapsedSec * 1.2f) * 0.12f, 0.20f, accel = 0.06f, drag = 0.92f, dt = dt)
                    if (blackHoleState == null) {
                        bossOpacity = min(1f, bossOpacity + dt * 3.0f)
                        blackHolePostBlastTimer += dt
                        if (blackHolePostBlastTimer >= 0.60f) {
                            bossOpacity = 1f
                            enterNextCycleState(events)
                        }
                    }
                }
            }

            // 7. VergilScreenSlices (Фаза 2): телепорт в сторону + десятки полос-разрезов вокруг игрока + раскол экрана
            NamelessAIType.VERGIL_SCREEN_SLICES -> {
                advanceWingCycle(dt, 1.15f, events, allowSound = true)
                bossZPosition *= 0.85f
                darknessOverlay = min(0.45f, darknessOverlay + dt * 1.2f)

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    events.add(EngineEvent.MUMBLE)
                }
                if (stateTimer < 0.45f) {
                    smoothFlyNear(playerX.coerceIn(0.20f, 0.80f), (playerY - 0.34f).coerceIn(0.15f, 0.46f), accel = 0.14f, drag = 0.88f, dt = dt)
                } else if (stateSubStep == 1) {
                    stateSubStep = 2
                    bossOpacity = 0.15f
                    events.add(EngineEvent.TELEPORT_IN)
                }

                if (stateSubStep >= 2 && stateCounter < 8) {
                    stateAccum += dt
                    if (stateAccum >= 0.13f) {
                        stateAccum -= 0.13f
                        events.add(EngineEvent.SLICE_WARN)
                        val cx = if (stateCounter == 0) playerX else (playerX + (random.nextFloat() - 0.5f) * 0.55f).coerceIn(0.12f, 0.88f)
                        val cy = if (stateCounter == 0) playerY else (playerY + (random.nextFloat() - 0.5f) * 0.46f).coerceIn(0.24f, 0.90f)
                        val ang = random.nextFloat() * PI.toFloat()
                        val len = 1.45f
                        val dx = cos(ang) * len
                        val dy = sin(ang) * (len / aspectRatio)
                        val remaining = (1.65f - stateTimer).coerceAtLeast(0.45f)
                        beams.add(
                            BeamHazard(
                                x1 = cx - dx,
                                y1 = cy - dy,
                                x2 = cx + dx,
                                y2 = cy + dy,
                                widthNorm = 0.022f,
                                timer = 0f,
                                telegraphSec = remaining,
                                activeSec = 0.22f,
                                kind = 2
                            )
                        )
                        if (stateCounter == 7) {
                            glassShatterPendingTimer = remaining
                        }
                        stateCounter++
                    }
                }

                if (stateTimer >= 2.25f) {
                    bossOpacity = min(1f, bossOpacity + dt * 4f)
                }
                if (stateTimer >= 2.65f) {
                    bossOpacity = 1f
                    enterNextCycleState(events)
                }
            }

            // 8. RealityTearPunches (Фаза 2): серия из 4 ускоряющихся орбитальных ударов кулачков вокруг игрока
            NamelessAIType.REALITY_TEAR_PUNCHES -> {
                advanceWingCycle(dt, 1.12f, events, allowSound = true)
                bossZPosition *= 0.85f
                smoothFlyNear(if (playerX > 0.5f) 0.24f else 0.76f, 0.24f, accel = 0.10f, drag = 0.90f, dt = dt)

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    stateCounter = 1
                    val initAngle = random.nextFloat() * PI.toFloat()
                    smashFists.add(
                        SmashFistPair(
                            centerX = playerX.coerceIn(0.16f, 0.84f),
                            centerY = playerY.coerceIn(0.28f, 0.88f),
                            angle = initAngle,
                            strikeIndex = 0,
                            speedScale = 1.0f
                        )
                    )
                    events.add(EngineEvent.TELEPORT_IN)
                }

                if (stateCounter >= 4 && smashFists.isEmpty() && stateTimer >= 2.10f) {
                    enterNextCycleState(events)
                }
            }

            // 9. BackgroundStarJumpscares (Фаза 2): 3D-звёзды летят с глубокого заднего плана прямо на игрока
            NamelessAIType.BACKGROUND_STAR_JUMPSCARES -> {
                advanceWingCycle(dt, 1.12f, events, allowSound = true)
                bossZPosition += (3.8f - bossZPosition) * min(1f, dt * 4.5f)
                smoothFlyNear(0.5f, 0.22f, accel = 0.08f, drag = 0.92f, dt = dt)
                relativeDarkening = min(0.45f, relativeDarkening + dt)

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    events.add(EngineEvent.MUMBLE)
                    handSpreadFactor = 1.35f
                    for (i in 0 until 8) {
                        val side = if (i % 2 == 0) -1f else 1f
                        val row = i / 2
                        val tx = (playerX + side * (0.14f + row * 0.08f) + (random.nextFloat() - 0.5f) * 0.10f).coerceIn(0.10f, 0.90f)
                        val ty = (playerY + (row - 1.5f) * 0.14f).coerceIn(0.26f, 0.88f)
                        backgroundStars.add(
                            BackgroundStarHazard(
                                startX = 0.5f,
                                startY = 0.34f,
                                targetX = tx,
                                targetY = ty,
                                z = 5.5f,
                                approachDelay = 0.45f + i * 0.14f
                            )
                        )
                    }
                }

                if (stateTimer >= 2.75f && backgroundStars.isEmpty()) {
                    bossZPosition = 0f
                    enterNextCycleState(events)
                }
            }

            // 10. SwordConstellation (Фаза 2/3): гигантский меч-созвездие, замах -> пауза-блик -> мощный длинный выпад через всю арену
            NamelessAIType.SWORD_CONSTELLATION -> {
                advanceWingCycle(dt, 0.88f, events, allowSound = true)
                bossZPosition = 0.10f

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    val offsetSign = if (playerX > 0.5f) -1f else 1f
                    startTeleport(
                        (playerX + offsetSign * 0.42f).coerceIn(0.12f, 0.88f),
                        (playerY - 0.20f).coerceIn(0.16f, 0.68f),
                        0.32f,
                        events
                    )
                    events.add(EngineEvent.MUMBLE)
                    swordSlashCounter = 0
                    swordSlashTimer = 0f
                    swordSlashDir = if (bossX <= playerX) 1 else -1
                    swordState = SwordConstellationState(
                        active = true,
                        angle = 0f,
                        slashProgress = 0f,
                        slashDir = swordSlashDir
                    )
                }

                val maxSlashes = if (bossPhase >= 3) 4 else 3
                swordSlashTimer += dt
                val windupEnd = 0.44f
                val lockPauseEnd = 0.58f // Увеличенная пауза-фиксация перед выпадом (+140 мс)
                val slashCycle = 1.12f   // Длинный стремительный пролёт и завершение дуги

                if (swordSlashTimer <= windupEnd) {
                    // Этап 1: Глубокий отвод меча назад за плечо и прицеливание
                    val p = (swordSlashTimer / windupEnd).coerceIn(0f, 1f)
                    val ease = p * p * (3f - 2f * p)
                    smoothFlyNear(
                        (playerX - swordSlashDir * 0.42f).coerceIn(0.11f, 0.89f),
                        (playerY - 0.12f).coerceIn(0.15f, 0.78f),
                        accel = 0.17f,
                        drag = 0.85f,
                        dt = dt
                    )
                    val aimAngle = atan2((playerY - bossY) * aspectRatio, playerX - bossX)
                    bossTiltDeg = -swordSlashDir * 13f * ease
                    handRaiseLeft = if (swordSlashDir < 0) 0.55f * ease else 0.15f * ease
                    handRaiseRight = if (swordSlashDir > 0) 0.55f * ease else 0.15f * ease
                    swordState?.let { sw ->
                        sw.lungePhase = 0
                        sw.lockAimAngle = aimAngle
                        sw.angle = aimAngle - swordSlashDir * 1.28f * ease
                        sw.slashProgress = ease * 0.45f
                        sw.handX = bossX - cos(aimAngle) * 0.04f * ease + swordSlashDir * 0.09f
                        sw.handY = bossY - (sin(aimAngle) / aspectRatio) * 0.04f * ease
                    }
                } else if (swordSlashTimer <= lockPauseEnd) {
                    // Этап 2: Напряжённая задержка-замирание перед выпадом с бликом на гарде
                    val lockP = ((swordSlashTimer - windupEnd) / (lockPauseEnd - windupEnd)).coerceIn(0f, 1f)
                    swordState?.let { sw ->
                        if (sw.lungePhase == 0) {
                            sw.lungePhase = 1
                            sw.lockAimAngle = atan2((playerY - bossY) * aspectRatio, playerX - bossX)
                            events.add(EngineEvent.SLICE_WARN)
                        }
                        val recoil = 0.14f * (1f - lockP)
                        bossVx = -cos(sw.lockAimAngle) * recoil
                        bossVy = -(sin(sw.lockAimAngle) * recoil) / aspectRatio
                        bossX = (bossX + bossVx * dt).coerceIn(0.09f, 0.91f)
                        bossY = (bossY + bossVy * dt).coerceIn(0.12f, 0.86f)
                        sw.angle = sw.lockAimAngle - swordSlashDir * (1.28f + 0.10f * lockP)
                        sw.slashProgress = 0.45f + 0.10f * lockP
                        sw.handX = bossX + swordSlashDir * 0.095f
                        sw.handY = bossY
                    }
                } else if (swordSlashTimer < slashCycle) {
                    // Этап 3: Мощнейший удлинённый выпад через всю карту с широкой дугой меча и шлейфом!
                    val lungeP = ((swordSlashTimer - lockPauseEnd) / (slashCycle - lockPauseEnd)).coerceIn(0f, 1f)
                    val lungeEase = 1f - (1f - lungeP).pow(3)
                    val lockedAim = swordState?.lockAimAngle ?: atan2((playerY - bossY) * aspectRatio, playerX - bossX)

                    if (stateCounter == swordSlashCounter) {
                        stateCounter++
                        events.add(EngineEvent.SLASH)
                        screenShake = 0.56f
                        val dirX = cos(lockedAim)
                        val dirY = sin(lockedAim)
                        // Значительно более длинный и стремительный рывок босса вперёд
                        bossVx = dirX * 2.15f
                        bossVy = (dirY * 2.15f) / aspectRatio

                        val sliceDx = dirX * 1.85f
                        val sliceDy = (dirY * 1.85f) / aspectRatio
                        beams.add(
                            BeamHazard(
                                x1 = bossX - sliceDx * 0.18f,
                                y1 = bossY - sliceDy * 0.18f,
                                x2 = bossX + sliceDx,
                                y2 = bossY + sliceDy,
                                widthNorm = 0.028f,
                                timer = 0f,
                                telegraphSec = 0.22f,
                                activeSec = 0.24f,
                                kind = 2
                            )
                        )
                        val starCount = if (bossPhase >= 3) 5 else 4
                        for (k in 0 until starCount) {
                            val spread = lockedAim + (k - (starCount - 1) * 0.5f) * 0.20f
                            val spd = 0.42f + k * 0.03f
                            addProjectile(
                                Projectile(
                                    bossX,
                                    bossY,
                                    cos(spread) * spd,
                                    sin(spread) * (spd / aspectRatio),
                                    0.016f,
                                    kind = 1
                                )
                            )
                        }
                    }

                    // Продвигаем самого босса в длинном выпаде с плавным аэродинамическим торможением в конце дуги
                    bossVx *= (1f - 2.6f * dt).coerceIn(0.75f, 1f)
                    bossVy *= (1f - 2.6f * dt).coerceIn(0.75f, 1f)
                    bossX = (bossX + bossVx * dt).coerceIn(0.10f, 0.90f)
                    bossY = (bossY + bossVy * dt).coerceIn(0.14f, 0.84f)
                    bossTiltDeg = swordSlashDir * 15f * (1f - lungeP * 0.5f)
                    censorX = bossX
                    censorY = bossY - 0.022f

                    swordState?.let { sw ->
                        sw.lungePhase = 2
                        sw.angle = lockedAim + swordSlashDir * (-1.38f + 2.52f * lungeEase)
                        sw.slashProgress = 0.55f + 0.45f * lungeEase
                        val reachOut = 0.13f * sin(lungeEase * PI.toFloat())
                        sw.handX = bossX + cos(lockedAim) * reachOut + swordSlashDir * 0.09f
                        sw.handY = bossY + (sin(lockedAim) / aspectRatio) * reachOut
                    }
                } else {
                    swordSlashCounter++
                    swordSlashTimer = 0f
                    swordSlashDir = -swordSlashDir
                }

                if (swordSlashCounter >= maxSlashes) {
                    swordState = null
                    bossTiltDeg = 0f
                    handRaiseLeft = 0f
                    handRaiseRight = 0f
                    enterNextCycleState(events)
                }
            }

            // 11. InwardStarPatternedExplosions (Фаза 2): спиральное вращение вокруг игрока, затем схождение узоров внутрь
            NamelessAIType.INWARD_STAR_PATTERNED_EXPLOSIONS -> {
                advanceWingCycle(dt, 1.12f, events, allowSound = true)
                val spinDur = 1.95f
                if (stateTimer <= spinDur) {
                    val comp = (stateTimer / spinDur).coerceIn(0f, 1f)
                    bossZPosition = comp.pow(1.7f) * 3.5f
                    val ang = -PI.toFloat() / 2f + comp * 2f * PI.toFloat()
                    val r = 0.34f
                    val destX = (playerX + cos(ang) * r).coerceIn(0.14f, 0.86f)
                    val destY = (playerY + sin(ang) * (r / aspectRatio)).coerceIn(0.14f, 0.82f)
                    smoothFlyNear(destX, destY, accel = 0.20f, drag = 0.82f, dt = dt)

                    stateAccum += dt
                    if (stateAccum >= 0.19f) {
                        stateAccum -= 0.19f
                        events.add(EngineEvent.SNAP)
                        val outAngle = comp * 2f * PI.toFloat() * 2f
                        for (ring in 0 until 2) {
                            val a = outAngle + ring * (PI.toFloat() / 5f)
                            val spd = 0.24f + ring * 0.08f
                            addProjectile(
                                Projectile(
                                    x = bossX,
                                    y = bossY,
                                    vx = cos(a) * spd,
                                    vy = sin(a) * (spd / aspectRatio),
                                    radius = 0.016f,
                                    kind = 0,
                                    convergeDelay = 0.55f,
                                    convergeTargetX = playerX,
                                    convergeTargetY = playerY
                                )
                            )
                        }
                    }
                } else {
                    if (stateSubStep == 0) {
                        stateSubStep = 1
                        events.add(EngineEvent.SUPERNOVA)
                    }
                    bossZPosition += (0f - bossZPosition) * min(1f, dt * 4f)
                    if (stateTimer >= 3.10f) {
                        bossZPosition = 0f
                        enterNextCycleState(events)
                    }
                }
            }

            // 12. DarknessWithLightSlashes (Фаза 3): темнота на экране, сердцебиение и 3 серии световых вспышек-слешей с криком
            NamelessAIType.DARKNESS_WITH_LIGHT_SLASHES -> {
                advanceWingCycle(dt, 1.10f, events, allowSound = false)
                bossZPosition = min(5.5f, bossZPosition + dt * 6f)
                bossOpacity = max(0f, bossOpacity - dt * 2.5f)
                darknessOverlay = min(0.86f, darknessOverlay + dt * 2.4f)

                val activeBurst = lightSlashBurst ?: LightSlashBurst(
                    flareX = (playerX + (random.nextFloat() - 0.5f) * 0.34f).coerceIn(0.18f, 0.82f),
                    flareY = (playerY - 0.16f).coerceIn(0.24f, 0.82f)
                ).also {
                    lightSlashBurst = it
                    events.add(EngineEvent.HEARTBEAT)
                }

                activeBurst.telegraphTimer += dt
                if (!activeBurst.slashing && activeBurst.telegraphTimer >= activeBurst.telegraphSec) {
                    activeBurst.slashing = true
                    activeBurst.slashAccum = 0.08f
                    events.add(EngineEvent.SCREAM)
                    screenShake = 0.42f
                }

                if (activeBurst.slashing) {
                    // Вспышка преследует игрока во время серии размашистых ало-белых дуговых разрезов (как на Фото 1)
                    activeBurst.flareX += (playerX - activeBurst.flareX) * min(1f, dt * 2.1f)
                    activeBurst.flareY += (playerY - activeBurst.flareY) * min(1f, dt * 2.1f)
                    activeBurst.slashAccum += dt
                    if (activeBurst.slashAccum >= 0.088f) {
                        activeBurst.slashAccum = 0f
                        events.add(EngineEvent.SLICE_WARN)
                        val ang = atan2((playerY - activeBurst.flareY) * aspectRatio, playerX - activeBurst.flareX) + (random.nextFloat() - 0.5f) * 1.55f
                        val len = 0.62f
                        val dx = cos(ang) * len
                        val dy = sin(ang) * (len / aspectRatio)
                        val sx = (activeBurst.flareX + (random.nextFloat() - 0.5f) * 0.16f).coerceIn(0.10f, 0.90f)
                        val sy = (activeBurst.flareY + (random.nextFloat() - 0.5f) * 0.16f).coerceIn(0.22f, 0.90f)
                        beams.add(
                            BeamHazard(
                                x1 = sx - dx,
                                y1 = sy - dy,
                                x2 = sx + dx,
                                y2 = sy + dy,
                                widthNorm = 0.026f,
                                timer = 0f,
                                telegraphSec = 0.34f,
                                activeSec = 0.26f,
                                kind = 3
                            )
                        )
                    }
                    if (activeBurst.telegraphTimer >= activeBurst.telegraphSec + 0.65f) {
                        stateCounter++
                        if (stateCounter < 3) {
                            lightSlashBurst = LightSlashBurst(
                                flareX = (playerX + (random.nextFloat() - 0.5f) * 0.36f).coerceIn(0.18f, 0.82f),
                                flareY = (playerY + (random.nextFloat() - 0.5f) * 0.30f).coerceIn(0.26f, 0.82f),
                                burstIndex = stateCounter
                            )
                            events.add(EngineEvent.HEARTBEAT)
                        } else {
                            lightSlashBurst = null
                            bossZPosition = 0f
                            bossOpacity = 1f
                            bossX = 0.5f
                            bossY = 0.24f
                            enterNextCycleState(events)
                        }
                    }
                }
            }

            // 13. ClockConstellation (Фаза 3): огромный небесный циферблат с перемоткой времени вспять
            NamelessAIType.CLOCK_CONSTELLATION -> {
                advanceWingCycle(dt, 1.05f, events, allowSound = true)
                bossZPosition = 0f
                relativeDarkening = min(0.65f, relativeDarkening + dt * 1.2f)

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    startTeleport(0.5f, 0.19f, 0.34f, events)
                    clockState = ClockState(cx = 0.5f, cy = 0.54f)
                    events.add(EngineEvent.CLOCK)
                }

                val clk = clockState
                if (clk != null) {
                    smoothFlyNear(0.5f, 0.19f, accel = 0.12f, drag = 0.88f, dt = dt)
                    clk.timer += dt
                    if (clk.timer < 4.20f) {
                        clk.reversed = false
                        clk.handAngle += dt * 1.65f
                        clk.minuteAngle += dt * 5.6f
                        clk.burstAccum += dt
                        if (clk.burstAccum >= 0.24f) {
                            clk.burstAccum = 0f
                            val n = 10
                            val waveAlt = ((clk.timer / 0.24f).toInt() % 2)
                            for (k in 0 until n) {
                                val a = clk.minuteAngle + k * (2f * PI.toFloat() / n) + waveAlt * (PI.toFloat() / n)
                                val spd = if (waveAlt == 0) 0.24f else 0.29f
                                addProjectile(Projectile(clk.cx, clk.cy, cos(a) * spd, sin(a) * (spd / aspectRatio), 0.015f, kind = 0))
                            }
                        }
                    } else if (clk.timer < 7.00f) {
                        if (!clk.reversed) {
                            clk.reversed = true
                            clk.burstAccum = 0f
                            events.add(EngineEvent.CLOCK)
                            screenShake = 0.52f
                            for (p in projectiles) {
                                val distFromCenter = aspectDist(p.x, p.y, clk.cx, clk.cy)
                                if (distFromCenter < 0.72f) {
                                    p.vx = -p.vx * 1.38f
                                    p.vy = -p.vy * 1.38f
                                }
                            }
                        }
                        clk.handAngle -= dt * 3.9f
                        clk.minuteAngle -= dt * 11.2f
                        clk.burstAccum += dt
                        if (clk.burstAccum >= 0.52f && clk.timer < 6.20f) {
                            clk.burstAccum = 0f
                            val n = 8
                            for (k in 0 until n) {
                                val a = clk.minuteAngle + k * (2f * PI.toFloat() / n)
                                val spd = 0.27f
                                addProjectile(Projectile(clk.cx, clk.cy, cos(a) * spd, sin(a) * (spd / aspectRatio), 0.014f, kind = 0))
                            }
                        }
                    } else {
                        clockState = null
                        enterNextCycleState(events)
                    }
                } else {
                    enterNextCycleState(events)
                }
            }

            // 14. SuperCosmicLaserbeam (Фаза 3): Божество В ЦЕНТРЕ, луч бьёт ИЗ вращающейся пентаграммы и делает ПОЛНЫЙ круг 360° + 4 волны сетки клинков!
            NamelessAIType.SUPER_COSMIC_LASERBEAM -> {
                advanceWingCycle(dt, 1.05f, events, allowSound = true)
                bossZPosition = 0f
                relativeDarkening = min(0.62f, relativeDarkening + dt * 1.2f)

                val centerBossX = 0.50f
                val centerBossY = 0.45f

                if (stateSubStep == 0) {
                    stateSubStep = 1
                    startTeleport(centerBossX, centerBossY, 0.34f, events)
                    events.add(EngineEvent.MUMBLE)
                    val initAng = atan2((playerY - (centerBossY + 0.03f)) * aspectRatio, playerX - centerBossX)
                    superCosmicBeamState = SuperCosmicBeamState(
                        originX = centerBossX,
                        originY = centerBossY + 0.03f,
                        angle = initAng
                    )
                }

                smoothFlyNear(centerBossX, centerBossY, accel = 0.14f, drag = 0.86f, dt = dt)
                handSpreadFactor = 1.26f
                handRaiseLeft = 0.22f
                handRaiseRight = 0.22f

                val scb = superCosmicBeamState
                if (scb != null) {
                    scb.originX = bossX
                    scb.originY = bossY + 0.03f
                    scb.timer += dt
                    val idealAng = atan2((playerY - scb.originY) * aspectRatio, playerX - scb.originX)
                    var diff = idealAng - scb.angle
                    while (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
                    while (diff < -PI.toFloat()) diff += 2f * PI.toFloat()

                    if (scb.timer < scb.chargeDuration) {
                        // Во время зарядки пентаграмма и прицельный луч плавно наводятся на игрока
                        scb.angle += diff.coerceIn(-2.05f * dt, 2.05f * dt)
                    } else {
                        if (stateSubStep == 1) {
                            stateSubStep = 2
                            scb.sweepDir = if (diff >= 0f) 1f else -1f
                            scb.sweptRad = 0f
                            events.add(EngineEvent.BIG_BEAM)
                            screenShake = 0.78f
                            phaseTransitionFlash = 0.38f
                            scb.tearAccum = 0.96f // Первая сетка клинков сразу с запуском луча
                        }
                        // Полный оборот 360° (2*PI) за ~4.50s в выбранном направлении — луч останавливается только завершив круг!
                        val sweepSpeed = (2f * PI.toFloat()) / 4.50f
                        val step = sweepSpeed * dt
                        scb.angle += step * scb.sweepDir
                        scb.sweptRad += step

                        scb.tearAccum += dt
                        if (scb.tearAccum >= 1.05f && scb.gridWaveIndex < 4) {
                            scb.tearAccum = 0f
                            events.add(EngineEvent.SLICE_WARN)
                            val baseAngle = 0.56f + scb.gridWaveIndex * 0.44f + (random.nextFloat() - 0.5f) * 0.14f
                            val gridAngles = floatArrayOf(baseAngle, baseAngle + (PI.toFloat() * 0.5f))
                            val spacing = 0.24f
                            val lanesPerAxis = 4
                            val halfSpan = 0.92f
                            val jitter = (random.nextFloat() - 0.5f) * 0.07f

                            for (axisIdx in gridAngles.indices) {
                                val ang = gridAngles[axisIdx]
                                val ux = cos(ang)
                                val uy = sin(ang)
                                val nx = -uy
                                val ny = ux
                                val dirSign = if ((scb.gridWaveIndex + axisIdx) % 2 == 0) 1f else -1f
                                val launchAngle = if (dirSign > 0f) ang else ang + PI.toFloat()

                                for (lane in 0 until lanesPerAxis) {
                                    val offset = (lane - (lanesPerAxis - 1) * 0.5f) * spacing + jitter
                                    val midX = 0.50f + nx * offset
                                    val midY = 0.50f + (ny / aspectRatio) * offset
                                    val sx = midX - ux * halfSpan * dirSign
                                    val sy = midY - (uy / aspectRatio) * halfSpan * dirSign
                                    val ex = midX + ux * halfSpan * dirSign
                                    val ey = midY + (uy / aspectRatio) * halfSpan * dirSign
                                    daggerTelegraphLines.add(
                                        DaggerLineTelegraph(
                                            startX = sx,
                                            startY = sy,
                                            endX = ex,
                                            endY = ey,
                                            angle = launchAngle,
                                            telegraphSec = 0.62f,
                                            lingerSec = 0.34f
                                        )
                                    )
                                }
                            }
                            scb.gridWaveIndex++
                        }

                        if (scb.sweptRad >= 2f * PI.toFloat()) {
                            superCosmicBeamState = null
                            handSpreadFactor = 1f
                            handRaiseLeft = 0f
                            handRaiseRight = 0f
                            enterNextCycleState(events)
                        }
                    }
                } else {
                    enterNextCycleState(events)
                }
            }

            // 15. MomentOfCreation (Фаза 3): Божественная Роза, взрыв сверхновой и стремительный дождь из 12 галактик!
            NamelessAIType.MOMENT_OF_CREATION -> {
                advanceWingCycle(dt, 1.08f, events, allowSound = true)
                extraHandsVisible = true
                relativeDarkening = min(0.85f, relativeDarkening + dt * 1.1f)
                bossZPosition += (2.8f - bossZPosition) * min(1f, dt * 3.5f)
                smoothFlyNear(0.5f + sin(elapsedSec * 1.8f) * 0.14f, 0.26f, accel = 0.10f, drag = 0.88f, dt = dt)

                val rose = divineRoseState ?: DivineRoseState(x = 0.5f, y = 0.38f).also {
                    divineRoseState = it
                    events.add(EngineEvent.MUMBLE)
                }
                rose.timer += dt
                if (!rose.exploded) {
                    rose.scale = min(1f, rose.timer / 0.85f)
                    if (rose.timer >= 0.95f) {
                        rose.exploded = true
                        events.add(EngineEvent.VICTORY)
                        events.add(EngineEvent.SUPERNOVA)
                        screenShake = 0.75f
                        phaseTransitionFlash = 0.55f
                        spawnBurst(rose.x, rose.y, 30, colorKind = 0)
                        supernovaBlastState = SupernovaBlastState(
                            x = rose.x,
                            y = rose.y,
                            duration = 1.45f,
                            isRoseExplosion = true
                        )
                    }
                } else if (stateTimer < 4.15f) {
                    stateAccum += dt
                    if (stateAccum >= 0.22f && stateCounter < 12) {
                        stateAccum = 0f
                        events.add(EngineEvent.SLICE_WARN)
                        val gx = (playerX + (random.nextFloat() - 0.5f) * 0.56f).coerceIn(0.10f, 0.90f)
                        fallingGalaxies.add(FallingGalaxyHazard(x = gx))
                        stateCounter++
                    }
                }

                if (stateTimer >= 4.45f && fallingGalaxies.isEmpty()) {
                    divineRoseState = null
                    extraHandsVisible = false
                    bossZPosition = 0f
                    enterNextCycleState(events)
                }
            }
        }
    }

    private fun updateActiveHazards(dt: Float, events: MutableList<EngineEvent>) {
        // 0. Взрыв сверхновой и ударная волна
        supernovaBlastState?.let { sn ->
            sn.timer += dt
            if (sn.timer >= sn.duration) {
                supernovaBlastState = null
            }
        }

        // Остаточные трещины пространства после разрезов
        for (i in screenCracks.indices.reversed()) {
            screenCracks[i].life -= dt
            if (screenCracks[i].life <= 0f) {
                screenCracks.removeAt(i)
            }
        }

        // 1. Стационарная Чёрная дыра в центре (0.50, 0.50): тянет игрока и снаряды из-за экрана -> взрывается в финале!
        blackHoleState?.let { bh ->
            bh.timer += dt
            bh.spiralAngle += dt * 5.8f
            bh.x = 0.50f
            bh.y = 0.50f
            bh.tiltDeg = -14f + sin(bh.timer * 2.6f) * 5.5f

            // Притяжение игрока к центру (плавное, но ощутимое)
            val pullDx = bh.x - playerX
            val pullDy = (bh.y - playerY) * aspectRatio
            val pullDist = max(0.08f, sqrt(pullDx * pullDx + pullDy * pullDy))
            val pull = 0.145f
            playerX = (playerX + (pullDx / pullDist) * pull * dt).coerceIn(0.055f, 0.945f)
            playerY = (playerY + (pullDy / pullDist) * (pull / aspectRatio) * dt).coerceIn(0.14f, 0.93f)

            // Притягиваемые снаряды, появляющиеся за границами экрана (с 4 сторон)
            if (bh.timer < bh.duration - 0.55f) {
                bh.spawnAccum += dt
                if (bh.spawnAccum >= 0.20f) {
                    bh.spawnAccum = 0f
                    for (pair in 0 until 2) {
                        val edge = random.nextInt(4)
                        val sx: Float
                        val sy: Float
                        when (edge) {
                            0 -> { sx = random.nextFloat(); sy = -0.10f }
                            1 -> { sx = random.nextFloat(); sy = 1.10f }
                            2 -> { sx = -0.10f; sy = random.nextFloat() }
                            else -> { sx = 1.10f; sy = random.nextFloat() }
                        }
                        val dx = bh.x - sx
                        val dy = (bh.y - sy) * aspectRatio
                        val d = max(0.05f, sqrt(dx * dx + dy * dy))
                        val initSpd = 0.24f
                        addProjectile(
                            Projectile(
                                x = sx,
                                y = sy,
                                vx = (dx / d) * initSpd,
                                vy = (dy / d) * (initSpd / aspectRatio),
                                radius = 0.015f,
                                kind = 3,
                                pulledIntoBlackHole = true
                            )
                        )
                    }
                }
            }

            // Нарастающая вибрация нестабильности перед финальным взрывом
            if (bh.timer >= bh.duration - 0.45f) {
                screenShake = max(screenShake, 0.22f + ((bh.timer - (bh.duration - 0.45f)) / 0.45f) * 0.25f)
            }

            if (bh.timer >= bh.duration) {
                val bx = bh.x
                val by = bh.y
                blackHoleState = null
                projectiles.removeAll { it.pulledIntoBlackHole }
                events.add(EngineEvent.SUPERNOVA)
                events.add(EngineEvent.BIG_BEAM)
                screenShake = 0.95f
                phaseTransitionFlash = 0.78f
                supernovaBlastState = SupernovaBlastState(x = bx, y = by, duration = 1.50f)
                spawnBurst(bx, by, 38, colorKind = 0)
                spawnBurst(bx, by, 20, colorKind = 2)
                for (k in 0 until 8) {
                    val a = k * (2f * PI.toFloat() / 8f) + (random.nextFloat() - 0.5f) * 0.25f
                    val len = 0.65f + random.nextFloat() * 0.25f
                    if (screenCracks.size >= 18) screenCracks.removeAt(0)
                    screenCracks.add(
                        ScreenSplitCrack(
                            x1 = bx,
                            y1 = by,
                            x2 = bx + cos(a) * len,
                            y2 = by + sin(a) * (len / aspectRatio),
                            life = 0.85f,
                            maxLife = 0.85f,
                            seed = random.nextFloat()
                        )
                    )
                }
                val burstCount = 14
                val baseA = random.nextFloat() * 2f * PI.toFloat()
                val ringSpd = 0.29f
                for (i in 0 until burstCount) {
                    val a = baseA + i * (2f * PI.toFloat() / burstCount)
                    addProjectile(Projectile(bx, by, cos(a) * ringSpd, sin(a) * (ringSpd / aspectRatio), 0.016f, kind = 2))
                }
            }
        }

        // 2. Волны солнечных иголок 3 -> 4 -> 5 (кручение -> замирание -> выстрел лучами)
        solarNeedleWaveState?.let { snw ->
            snw.timer += dt
            if (snw.timer < snw.spinDuration) {
                val spinFrac = (snw.timer / snw.spinDuration).coerceIn(0f, 1f)
                val decel = if (spinFrac > 0.72f) {
                    val u = ((spinFrac - 0.72f) / 0.28f).coerceIn(0f, 1f)
                    (1f - u * u).coerceAtLeast(0.05f)
                } else 1f
                snw.angle += snw.spinSpeed * decel * dt
            } else if (snw.timer < snw.spinDuration + snw.lockDuration) {
                if (!snw.lockSoundPlayed) {
                    snw.lockSoundPlayed = true
                    events.add(EngineEvent.SLICE_WARN)
                }
            } else {
                if (!snw.fireSoundPlayed) {
                    snw.fireSoundPlayed = true
                    events.add(EngineEvent.LASER)
                    events.add(EngineEvent.SNAP)
                    screenShake = max(screenShake, 0.38f)
                    attackPulse = 1f
                }
            }
            if (snw.timer >= snw.spinDuration + snw.lockDuration + snw.fireDuration) {
                solarNeedleWaveState = null
            }
        }

        // 2b. Декоративные визуальные клинки на заднем плане (БЕЗ коллизии!)
        for (i in decorativeDaggers.indices.reversed()) {
            val dd = decorativeDaggers[i]
            dd.age += dt
            dd.x += dd.vx * dt
            dd.y += dd.vy * dt
            if (dd.age >= dd.maxLife || dd.x < -0.35f || dd.x > 1.35f || dd.y < -0.35f || dd.y > 1.35f) {
                decorativeDaggers.removeAt(i)
            }
        }

        // 2c. Полосы-телеграфы клинков под произвольными углами -> запуск физических клинков света (kind = 4)
        var firedDaggerThisFrame = false
        for (i in daggerTelegraphLines.indices.reversed()) {
            val line = daggerTelegraphLines[i]
            line.timer += dt
            if (!line.fired && line.timer >= line.telegraphSec) {
                line.fired = true
                if (!firedDaggerThisFrame) {
                    firedDaggerThisFrame = true
                    events.add(EngineEvent.SLASH)
                    screenShake = max(screenShake, 0.16f)
                }
                val daggerSpd = 1.42f
                addProjectile(
                    Projectile(
                        x = line.startX,
                        y = line.startY,
                        vx = cos(line.angle) * daggerSpd,
                        vy = sin(line.angle) * (daggerSpd / aspectRatio),
                        radius = 0.015f,
                        kind = 4
                    )
                )
            }
            if (line.timer >= line.telegraphSec + line.lingerSec) {
                daggerTelegraphLines.removeAt(i)
            }
        }

        // 3. Гигантские удары кулаков (RealityTearPunches): раскрутка вокруг игрока -> замирание -> удар (1-й со снарядами в стороны, дальше цепные с ускорением!)
        val newlyChainedFists = ArrayList<SmashFistPair>(2)
        for (i in smashFists.indices.reversed()) {
            val sf = smashFists[i]
            sf.timer += dt

            if (sf.timer < sf.chaseSpinSec) {
                // Преследование игрока с ускоряющимся орбитальным раскручиванием вокруг него
                val p = (sf.timer / sf.chaseSpinSec.coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                val chaseRate = (9.5f / sf.speedScale.coerceAtLeast(0.4f)) * dt
                sf.centerX = (sf.centerX + (playerX - sf.centerX) * min(1f, chaseRate)).coerceIn(0.12f, 0.88f)
                sf.centerY = (sf.centerY + (playerY - sf.centerY) * min(1f, chaseRate)).coerceIn(0.22f, 0.90f)
                val spinVel = (5.8f + 9.2f * p) / sf.speedScale.coerceAtLeast(0.4f)
                sf.angle += spinVel * dt
                sf.orbitRadiusNorm = 0.29f - 0.05f * p
            } else if (sf.timer < sf.telegraphSec) {
                // Короткое замирание на пару миллисекунд перед самым ударом (отвод кулаков назад)
                if (!sf.freezeSoundPlayed) {
                    sf.freezeSoundPlayed = true
                    events.add(EngineEvent.SLICE_WARN)
                }
                val freezeP = ((sf.timer - sf.chaseSpinSec) / sf.freezeSec.coerceAtLeast(0.03f)).coerceIn(0f, 1f)
                sf.orbitRadiusNorm = 0.24f + 0.08f * freezeP
            } else {
                // Схлопывание кулаков внутрь!
                val slamP = ((sf.timer - sf.telegraphSec) / sf.slamSec.coerceAtLeast(0.03f)).coerceIn(0f, 1f)
                sf.orbitRadiusNorm = 0.32f * (1f - slamP) + 0.035f

                if (!sf.impactTriggered) {
                    sf.impactTriggered = true
                    screenShake = max(screenShake, 0.58f)
                    events.add(EngineEvent.PUNCH)
                    spawnBurst(sf.centerX, sf.centerY, 18, colorKind = 2)

                    // Первый удар кулачков выстреливает веером снарядов В СТОРОНЫ (перпендикулярно оси удара)!
                    if (sf.strikeIndex == 0) {
                        val perpBase = sf.angle + (PI.toFloat() * 0.5f)
                        for (side in -1..1 step 2) {
                            val sideCenter = if (side > 0) perpBase else perpBase + PI.toFloat()
                            for (k in -2..2) {
                                val a = sideCenter + k * 0.24f
                                val spd = 0.32f + abs(k) * 0.02f
                                addProjectile(
                                    Projectile(
                                        x = sf.centerX,
                                        y = sf.centerY,
                                        vx = cos(a) * spd,
                                        vy = sin(a) * (spd / aspectRatio),
                                        radius = 0.015f,
                                        kind = 2
                                    )
                                )
                            }
                        }
                    }
                }

                // Сразу следом запускаем следующий удар серии — каждый быстрее предыдущего!
                if (!sf.nextChainSpawned && sf.timer >= sf.telegraphSec + sf.slamSec * 0.85f) {
                    sf.nextChainSpawned = true
                    if (currentState == NamelessAIType.REALITY_TEAR_PUNCHES && sf.strikeIndex < 3) {
                        val nextIdx = sf.strikeIndex + 1
                        val nextScale = when (nextIdx) {
                            1 -> 0.76f
                            2 -> 0.58f
                            else -> 0.45f
                        }
                        stateCounter = max(stateCounter, nextIdx + 1)
                        newlyChainedFists.add(
                            SmashFistPair(
                                centerX = sf.centerX,
                                centerY = sf.centerY,
                                angle = sf.angle + 0.88f,
                                strikeIndex = nextIdx,
                                speedScale = nextScale
                            )
                        )
                    }
                }
            }

            if (sf.timer >= sf.telegraphSec + sf.slamSec + sf.lingerSec) {
                smashFists.removeAt(i)
            }
        }
        if (newlyChainedFists.isNotEmpty()) {
            smashFists.addAll(newlyChainedFists)
        }

        // 4. 3D звёзды с заднего плана (BackgroundStarJumpscares)
        for (i in backgroundStars.indices.reversed()) {
            val bs = backgroundStars[i]
            bs.timer += dt
            if (bs.timer >= bs.approachDelay) {
                bs.z -= bs.approachSpeed * dt
                if (bs.z <= 0.15f) {
                    backgroundStars.removeAt(i)
                    events.add(EngineEvent.SUPERNOVA)
                    screenShake = max(screenShake, 0.32f)
                    spawnBurst(bs.targetX, bs.targetY, 12, colorKind = 1)
                    for (k in 0 until 4) {
                        val a = k * (PI.toFloat() / 2f) + 0.35f
                        val spd = 0.28f
                        addProjectile(Projectile(bs.targetX, bs.targetY, cos(a) * spd, sin(a) * (spd / aspectRatio), 0.015f, kind = 1))
                    }
                }
            }
        }

        // 5. Падающие галактики (MomentOfCreation)
        for (i in fallingGalaxies.indices.reversed()) {
            val fg = fallingGalaxies[i]
            fg.telegraphTimer += dt
            if (!fg.active && fg.telegraphTimer >= fg.telegraphSec) {
                fg.active = true
                fg.y = -0.06f
            }
            if (fg.active) {
                fg.y += fg.vy * dt
                if (fg.y > 1.12f) {
                    fallingGalaxies.removeAt(i)
                }
            }
        }

        // 6. Движение снарядов (включая дуговой изгиб, схождение и спиральное втягивание в Чёрную дыру)
        val clockFrozen = clockState?.timeStopped == true
        val activeBh = blackHoleState
        for (i in projectiles.indices.reversed()) {
            val p = projectiles[i]
            p.age += dt
            if (!(clockFrozen && p.lockedDuringClock)) {
                if (p.pulledIntoBlackHole && activeBh != null) {
                    val dx = activeBh.x - p.x
                    val dy = (activeBh.y - p.y) * aspectRatio
                    val d = max(0.02f, sqrt(dx * dx + dy * dy))
                    if (d <= 0.055f) {
                        spawnBurst(p.x, p.y, 2, colorKind = 0)
                        projectiles.removeAt(i)
                        continue
                    }
                    val nx = dx / d
                    val ny = dy / d
                    // Спиральное ускорение внутрь горизонта событий
                    val pullAccel = 0.52f + (1f - d.coerceIn(0f, 1f)) * 0.45f
                    val swirl = 0.16f
                    val tx = -ny
                    val ty = nx
                    p.vx += (nx * pullAccel + tx * swirl) * dt
                    p.vy += ((ny * pullAccel + ty * swirl) / aspectRatio) * dt
                    val spd = sqrt(p.vx * p.vx + (p.vy * aspectRatio) * (p.vy * aspectRatio))
                    if (spd > 0.62f) {
                        val k = 0.62f / spd
                        p.vx *= k
                        p.vy *= k
                    }
                }
                if (p.turnRate != 0f) {
                    val c = cos(p.turnRate * dt)
                    val s = sin(p.turnRate * dt)
                    val vyScaled = p.vy * aspectRatio
                    val nx = p.vx * c - vyScaled * s
                    val ny = p.vx * s + vyScaled * c
                    p.vx = nx
                    p.vy = ny / aspectRatio
                }
                if (p.convergeDelay > 0f && p.age >= p.convergeDelay) {
                    p.convergeDelay = 0f
                    val dx = p.convergeTargetX - p.x
                    val dy = (p.convergeTargetY - p.y) * aspectRatio
                    val d = max(0.02f, sqrt(dx * dx + dy * dy))
                    val spd = 0.34f
                    p.vx = (dx / d) * spd
                    p.vy = (dy / d) * (spd / aspectRatio)
                }
                for (tIdx in 5 downTo 0) {
                    p.trailX[tIdx + 1] = p.trailX[tIdx]
                    p.trailY[tIdx + 1] = p.trailY[tIdx]
                }
                p.trailX[0] = p.x
                p.trailY[0] = p.y
                if (p.trailCount < 7) p.trailCount++
                p.x += p.vx * dt
                p.y += p.vy * dt
            }
            if (p.x < -0.45f || p.x > 1.45f || p.y < -0.45f || p.y > 1.45f) {
                projectiles.removeAt(i)
            }
        }

        // 7. Обновление лучей и разрезов
        for (i in beams.indices.reversed()) {
            val b = beams[i]
            b.timer += dt
            if (!b.crackSpawned && b.timer >= b.telegraphSec && (b.kind == 2 || b.kind == 3)) {
                b.crackSpawned = true
                if (screenCracks.size >= 18) screenCracks.removeAt(0)
                screenCracks.add(
                    ScreenSplitCrack(
                        x1 = b.x1,
                        y1 = b.y1,
                        x2 = b.x2,
                        y2 = b.y2,
                        life = 0.52f,
                        maxLife = 0.52f,
                        seed = random.nextFloat()
                    )
                )
            }
            if (b.timer >= b.telegraphSec + b.activeSec) {
                beams.removeAt(i)
            }
        }
    }

    /** [label] — текст всплывающего числа; по умолчанию целый процент, как у сфер. */
    fun damageBoss(amount: Float, label: String? = null): List<EngineEvent> {
        if (status != BattlePhaseStatus.PLAYING) return emptyList()
        val events = ArrayList<EngineEvent>(4)
        bossHp = max(0f, bossHp - amount)
        bossHitFlash = 1f
        floatingTexts.add(
            FloatingHitText(
                x = (bossX + (random.nextFloat() - 0.5f) * 0.10f).coerceIn(0.15f, 0.85f),
                y = (bossY - 0.05f).coerceIn(0.08f, 0.82f),
                text = label ?: "-${max(1, amount.roundToInt())}%",
                life = 0.85f,
                maxLife = 0.85f
            )
        )
        hitRings.add(HitRing(bossX, bossY))

        if (bossHp <= 0f) {
            status = BattlePhaseStatus.DEATH_ANIMATION
            clearAllHazards()
            orbs.clear()
            bossGhosts.clear()
            bossZPosition = 0f
            bossDepthScale = 1f
            bossOpacity = 1f
            bossVx = 0f
            bossVy = 0f
            bossTiltDeg = 0f
            teleportActive = false
            teleportScaleX = 1f
            teleportScaleY = 1f
            darknessOverlay = 0f
            relativeDarkening = 0f
            handSpreadFactor = 1.25f
            handRaiseLeft = 0.8f
            handRaiseRight = 0.8f
            extraHandsVisible = false
            phaseTransitionFlash = 0.45f
            screenShake = 0.70f
            quoteTimer = 0f
            activeQuote = ""
            deathAnimationState = DeathAnimationState()
            spawnBurst(bossX, bossY, 28, colorKind = 0)
            events.add(EngineEvent.SCREAM)
            return events
        }

        if (bossPhase == 1 && bossHp <= 65f) {
            bossPhase = 2
            clearAllHazards()
            cycleIndex = 0
            transitionToState(NamelessAIType.ENTER_PHASE_2, events)
            phaseTransitionFlash = 0.7f
            screenShake = 0.45f
            showQuote("Время и пустота склоняются перед единым взором.", 3.6f)
            events.add(EngineEvent.PHASE_SHIFT)
            events.add(EngineEvent.MUMBLE)
        } else if (bossPhase == 2 && bossHp <= 30f) {
            bossPhase = 3
            clearAllHazards()
            cycleIndex = 0
            transitionToState(NamelessAIType.ENTER_PHASE_3, events)
            if (!phase3CrashTriggered) {
                phase3CrashTriggered = true
                fakeCrashTimer = 1.45f
                events.add(EngineEvent.FAKE_CRASH)
            }
            events.add(EngineEvent.PHASE_SHIFT)
        }

        return events
    }

    private fun clearAllHazards() {
        projectiles.clear()
        beams.clear()
        smashFists.clear()
        backgroundStars.clear()
        fallingGalaxies.clear()
        screenCracks.clear()
        decorativeDaggers.clear()
        daggerTelegraphLines.clear()
        controlledStarState = null
        supernovaBlastState = null
        blackHoleState = null
        solarNeedleWaveState = null
        swordState = null
        clockState = null
        superCosmicBeamState = null
        divineRoseState = null
        lightSlashBurst = null
        introAnimationState = null
        deathAnimationState = null
        glassShatterPendingTimer = 0f
    }

    private fun smoothQuintic(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        return t * t * t * (t * (t * 6f - 15f) + 10f)
    }

    private fun updateIntroAnimation(dt: Float, events: MutableList<EngineEvent>) {
        val ia = introAnimationState ?: run {
            completeIntro(events, skipped = false)
            return
        }
        ia.timer += dt
        val t = ia.timer

        for (i in ia.bursts.indices.reversed()) {
            val b = ia.bursts[i]
            b.timer += dt
            if (b.timer >= b.duration) ia.bursts.removeAt(i)
        }

        ia.chromaticSplit = max(0f, ia.chromaticSplit - dt * 2.2f)
        if (ia.shockwaveAlpha > 0f) {
            ia.shockwaveProgress = min(1f, ia.shockwaveProgress + dt * 1.85f)
            ia.shockwaveAlpha = max(0f, ia.shockwaveAlpha - dt * 1.55f)
        }

        val slopeFactor = -0.095f

        // Акт 1 (0.00..3.00s): Сигил над ночным озером с отражением -> плавное сжатие в звезду -> взлёт звезды вверх для разреза
        if (t < 3.00f) {
            ia.stage = 1
            bossOpacity = 0f
            ia.stormSkyAlpha = 1f
            ia.forestAlpha = 1f
            ia.lakeAlpha = 1f
            ia.seamCutProgress = 0f
            ia.seamAlpha = 0f
            ia.seamWidth = 0f
            ia.slashArcProgress = 0f
            ia.slashArcAlpha = 0f
            ia.portalGlowAlpha = 0f
            ia.closeupProgress = 0f

            if (t < 2.10f) {
                ia.panel = 1
                val p = (t / 2.10f).coerceIn(0f, 1f)
                ia.cameraZoom = 1f + 0.04f * smoothQuintic(p)
                ia.sigilAlpha = smoothQuintic((t / 0.85f).coerceIn(0f, 1f))
                ia.sigilScale = 0.78f + 0.26f * smoothQuintic(p) + 0.014f * sin(t * 4.2f)
                ia.sigilGlow = 0.45f + 0.55f * smoothQuintic(p)
                ia.implosionProgress = 0f
                ia.starCompressProgress = 0f
                ia.starFlareScale = 0f
                ia.starX = 0.50f
                ia.starY = 0.27f
                screenShake = max(screenShake, 0.02f + 0.11f * p * p)
                if (t >= 1.15f && !ia.heartbeatTriggered) {
                    ia.heartbeatTriggered = true
                    events.add(EngineEvent.HEARTBEAT)
                }
            } else if (t < 2.65f) {
                // Плавная имплозия сигила в ослепительную звезду + ударная волна сжатия
                ia.panel = 2
                val comp = ((t - 2.10f) / 0.55f).coerceIn(0f, 1f)
                val compEase = smoothQuintic(comp)
                ia.cameraZoom = 1.04f + 0.10f * compEase
                ia.implosionProgress = comp
                ia.starCompressProgress = compEase
                ia.sigilScale = (1.04f * (1f - compEase * 0.94f)).coerceAtLeast(0.05f)
                ia.sigilAlpha = (1f - smoothQuintic(((comp - 0.12f) / 0.72f).coerceIn(0f, 1f)))
                ia.starFlareScale = smoothQuintic(comp) * 1.42f
                ia.starX = 0.50f
                ia.starY = 0.27f
                ia.chromaticSplit = max(ia.chromaticSplit, 0.55f * compEase)
                if (comp >= 0.82f && ia.shockwaveAlpha <= 0.05f) {
                    ia.shockwaveProgress = 0.05f
                    ia.shockwaveAlpha = 0.85f
                }
                screenShake = max(screenShake, 0.12f + 0.16f * compEase)
            } else {
                // Звезда плавно взлетает к верхнему краю неба, набирая заряд перед стремительным росчерком вниз
                ia.panel = 2
                val rise = ((t - 2.65f) / 0.35f).coerceIn(0f, 1f)
                val riseEase = smoothQuintic(rise)
                ia.cameraZoom = 1.14f - 0.14f * riseEase
                ia.sigilAlpha = 0f
                ia.implosionProgress = 0f
                ia.starCompressProgress = 1f
                ia.starFlareScale = 1.32f + 0.24f * sin(rise * PI.toFloat())
                ia.starY = 0.27f + (-0.02f - 0.27f) * riseEase
                ia.starX = 0.50f + (ia.starY - 0.50f) * slopeFactor
                screenShake = max(screenShake, 0.16f + 0.08f * riseEase)
            }
            return
        }

        // Акт 2 (3.00..5.75s): Звезда прорезает экран сверху вниз -> 8 оригинальных рук (forearm + hand) высовываются из шва и рвут в 2 рывка
        if (t < 5.75f) {
            ia.stage = 2
            ia.sigilAlpha = 0f
            ia.cameraZoom = 1f
            ia.implosionProgress = 0f
            ia.starCompressProgress = 1f

            if (!ia.sliceTriggered) {
                ia.sliceTriggered = true
                events.add(EngineEvent.SLASH)
                screenShake = max(screenShake, 0.34f)
                ia.seamHands.clear()
                for (i in 0 until 8) {
                    val leftSide = i % 2 == 0
                    val row = i / 2
                    val handY = (0.17f + row * 0.21f + (if (leftSide) -0.03f else 0.03f)).coerceIn(0.11f, 0.87f)
                    val seamX = 0.50f + (handY - 0.50f) * slopeFactor
                    ia.seamHands.add(
                        IntroSeamHand(
                            x = seamX,
                            y = handY,
                            leftSide = leftSide,
                            slotIndex = i,
                            rotationDeg = if (leftSide) 52f else -52f,
                            alpha = 0f,
                            scale = 0.96f,
                            emergeProgress = 0f,
                            forearmAngleDeg = if (leftSide) 25f else -25f,
                            strainAmp = 0f
                        )
                    )
                }
            }

            // 2a (3.00..3.68s): Звезда физически пролетает сверху вниз, прочерчивая светящийся шов в реальном времени
            if (t < 3.68f) {
                ia.panel = 3
                val cut = ((t - 3.00f) / 0.68f).coerceIn(0f, 1f)
                val cutEase = cut * cut * (3f - 2f * cut)
                ia.seamCutProgress = cutEase
                ia.starY = -0.04f + 1.12f * cutEase
                ia.starX = 0.50f + (ia.starY - 0.50f) * slopeFactor
                ia.starFlareScale = 1.40f * (1f - ((cut - 0.72f) / 0.28f).coerceIn(0f, 1f))
                ia.seamAlpha = (cut * 2.2f).coerceIn(0f, 1f)
                ia.seamWidth = 0.012f + 0.015f * cutEase
                ia.stormSkyAlpha = 1f
                ia.forestAlpha = 1f
                ia.lakeAlpha = 1f
                bossOpacity = 0f
                screenShake = max(screenShake, 0.22f + 0.14f * sin(cut * PI.toFloat()))
                if (particles.size < 95) {
                    spawnBurst(ia.starX, ia.starY.coerceIn(0.02f, 0.98f), 2, colorKind = if ((t * 40f).toInt() % 2 == 0) 0 else 2)
                }
            } else {
                ia.seamCutProgress = 1f
                ia.starFlareScale = 0f
            }

            // 2b (3.62..4.28s): 8 оригинальных рук (предплечье + кисть) по очереди высовываются ИЗНУТРИ светящегося шва и хватают края
            if (t in 3.62f..4.28f) {
                ia.panel = 4
                ia.seamAlpha = 1f
                ia.seamWidth = 0.027f + 0.022f * smoothQuintic(((t - 3.62f) / 0.66f).coerceIn(0f, 1f))
                bossOpacity = 0f
                for (h in ia.seamHands) {
                    val stagger = h.slotIndex * 0.055f
                    val em = ((t - 3.62f - stagger) / 0.30f).coerceIn(0f, 1f)
                    val emEase = smoothQuintic(em)
                    h.emergeProgress = emEase
                    val seamCenterX = 0.50f + (h.y - 0.50f) * slopeFactor
                    val gripDist = 0.015f + 0.056f * emEase
                    h.x = seamCenterX + (if (h.leftSide) -gripDist else gripDist)
                    h.alpha = (emEase * 1.4f).coerceIn(0f, 1f)
                    h.rotationDeg = (if (h.leftSide) 1f else -1f) * (54f - 40f * emEase)
                    h.forearmAngleDeg = (if (h.leftSide) 1f else -1f) * (24f - 18f * emEase)
                    h.strainAmp = 0.28f * emEase
                }
            } else if (t in 4.28f..4.92f) {
                // Рывок 1 (4.28..4.92s): Руки с напряжением разводят шов (упругая отдача 0.25 -> 0.215), внутри проглядывает Божество!
                ia.panel = 5
                if (!ia.heave1Triggered) {
                    ia.heave1Triggered = true
                    events.add(EngineEvent.PUNCH)
                    screenShake = max(screenShake, 0.50f)
                    ia.chromaticSplit = 0.85f
                    ia.shockwaveProgress = 0.04f
                    ia.shockwaveAlpha = 0.90f
                    ia.bursts.add(DeathChromaticBurst(x = 0.50f, y = 0.48f, duration = 0.55f, golden = false))
                    spawnBurst(0.50f, 0.48f, 18, colorKind = 2)
                }
                val h1 = ((t - 4.28f) / 0.64f).coerceIn(0f, 1f)
                val heaveCurve = if (h1 < 0.72f) {
                    val u = smoothQuintic(h1 / 0.72f)
                    0.049f + 0.205f * u
                } else {
                    val u = smoothQuintic((h1 - 0.72f) / 0.28f)
                    0.254f - 0.035f * u
                }
                ia.seamWidth = heaveCurve
                ia.seamAlpha = 1f
                ia.nebulaAlpha = smoothQuintic((h1 * 1.25f).coerceIn(0f, 1f)) * 0.85f
                ia.portalGlowAlpha = smoothQuintic(h1) * 0.55f
                ia.stormSkyAlpha = 1f
                ia.forestAlpha = 1f
                ia.lakeAlpha = 1f

                bossOpacity = smoothQuintic(((h1 - 0.15f) / 0.65f).coerceIn(0f, 1f)) * 0.62f
                bossZPosition = 3.2f - 1.4f * smoothQuintic(h1)
                bossDepthScale = 0.65f + 0.25f * smoothQuintic(h1)
                bossX = 0.50f
                bossY = 0.45f
                censorX = bossX
                censorY = bossY - 0.022f * bossDepthScale
                advanceWingCycle(dt, 1.05f, events, allowSound = false)

                val edgeOffset = 0.055f + ia.seamWidth * 0.46f
                for (h in ia.seamHands) {
                    val seamCenterX = 0.50f + (h.y - 0.50f) * slopeFactor
                    val strainShake = sin(t * 58f + h.slotIndex * 2.1f) * 0.0055f
                    h.emergeProgress = 1f
                    h.x = seamCenterX + (if (h.leftSide) -edgeOffset else edgeOffset) + strainShake
                    h.alpha = 1f
                    h.rotationDeg = (if (h.leftSide) 1f else -1f) * (14f - 18f * smoothQuintic(h1))
                    h.forearmAngleDeg = (if (h.leftSide) 1f else -1f) * (6f - 14f * smoothQuintic(h1))
                    h.strainAmp = 0.85f
                }
                screenShake = max(screenShake, 0.22f + 0.16f * sin(h1 * PI.toFloat()))
            } else if (t >= 4.92f) {
                // Рывок 2 (4.92..5.75s): Финальный мощный разрыв экрана настежь + бесшовный наезд Божества из глубины!
                ia.panel = 5
                if (!ia.ripTriggered) {
                    ia.ripTriggered = true
                    events.add(EngineEvent.SNAP)
                    screenShake = max(screenShake, 0.64f)
                    ia.chromaticSplit = 1.0f
                    ia.shockwaveProgress = 0.02f
                    ia.shockwaveAlpha = 1.0f
                    ia.bursts.add(DeathChromaticBurst(x = 0.50f, y = 0.48f, duration = 0.65f, golden = true))
                    spawnBurst(0.50f, 0.48f, 26, colorKind = 0)
                }
                val h2 = ((t - 4.92f) / 0.83f).coerceIn(0f, 1f)
                val ripEase = smoothQuintic(h2)
                ia.seamWidth = 0.219f + 1.32f * ripEase
                ia.nebulaAlpha = (0.85f + 0.15f * ripEase).coerceIn(0f, 1f)
                ia.portalGlowAlpha = (0.55f * (1f - smoothQuintic(((h2 - 0.45f) / 0.55f).coerceIn(0f, 1f))))
                ia.stormSkyAlpha = (1f - smoothQuintic(((h2 - 0.35f) / 0.65f).coerceIn(0f, 1f)))
                ia.forestAlpha = ia.stormSkyAlpha
                ia.lakeAlpha = ia.stormSkyAlpha
                ia.seamAlpha = (1f - smoothQuintic(((h2 - 0.62f) / 0.38f).coerceIn(0f, 1f)))

                bossOpacity = (0.62f + 0.38f * ripEase).coerceIn(0f, 1f)
                bossZPosition = (1.8f * (1f - ripEase)).coerceAtLeast(0f)
                bossDepthScale = 0.90f + 1.02f * ripEase
                bossX = 0.50f
                bossY = 0.45f + 0.04f * ripEase
                censorX = bossX
                censorY = bossY - 0.022f * bossDepthScale
                advanceWingCycle(dt, 0.82f, events, allowSound = false)

                val edgeOffset = 0.055f + ia.seamWidth * 0.46f
                for (h in ia.seamHands) {
                    val seamCenterX = 0.50f + (h.y - 0.50f) * slopeFactor
                    val strainShake = sin(t * 64f + h.slotIndex * 1.7f) * 0.006f
                    h.x = seamCenterX + (if (h.leftSide) -edgeOffset else edgeOffset) + strainShake
                    h.alpha = (1f - smoothQuintic(((h2 - 0.52f) / 0.48f).coerceIn(0f, 1f)))
                    h.rotationDeg = (if (h.leftSide) 1f else -1f) * (-4f - 28f * ripEase)
                    h.forearmAngleDeg = (if (h.leftSide) 1f else -1f) * (-8f - 20f * ripEase)
                    h.strainAmp = 1f
                }
                ia.lensFlareAlpha = smoothQuintic(((h2 - 0.55f) / 0.45f).coerceIn(0f, 1f)) * 0.78f
                ia.whiteFlash = smoothQuintic(((h2 - 0.72f) / 0.28f).coerceIn(0f, 1f)) * 0.68f
                screenShake = max(screenShake, 0.28f + 0.26f * ripEase)

                // Ровно на 5.70s — дроп TWISTED GARDEN + крик без жёсткой склейки!
                if (t >= 5.70f && !ia.revealTriggered) {
                    ia.revealTriggered = true
                    ia.bgmStarted = true
                    ia.whiteFlash = 0.78f
                    screenShake = 0.62f
                    events.add(EngineEvent.SUPERNOVA)
                    events.add(EngineEvent.SCREAM)
                    ia.bursts.add(DeathChromaticBurst(x = 0.5f, y = 0.49f, duration = 0.65f, golden = true))
                    spawnBurst(0.5f, 0.49f, 28, colorKind = 0)
                }
            }
            return
        }

        // Акт 3 (5.75..8.10s): Крупный план Божества, гармоническая вибрация крика, наклонные кино-полосы и титры
        if (t < 8.10f) {
            ia.stage = 3
            ia.panel = 6
            ia.seamHands.clear()
            ia.seamAlpha = 0f
            ia.forestAlpha = 0f
            ia.lakeAlpha = 0f
            ia.stormSkyAlpha = 0f
            ia.portalGlowAlpha = 0f
            ia.nebulaAlpha = 1f
            ia.starFlareScale = 0f

            if (!ia.revealTriggered) {
                ia.revealTriggered = true
                ia.bgmStarted = true
                ia.whiteFlash = 0.78f
                screenShake = 0.62f
                events.add(EngineEvent.SUPERNOVA)
                events.add(EngineEvent.SCREAM)
                ia.bursts.add(DeathChromaticBurst(x = 0.5f, y = 0.49f, duration = 0.65f, golden = true))
                spawnBurst(0.5f, 0.49f, 28, colorKind = 0)
            }

            ia.whiteFlash = max(0f, ia.whiteFlash - dt * 2.1f)
            advanceWingCycle(dt, 0.74f, events, allowSound = false)

            val p3 = ((t - 5.75f) / 2.35f).coerceIn(0f, 1f)
            bossOpacity = 1f
            bossZPosition = 0f
            val zoomEase = smoothQuintic((p3 * 1.35f).coerceIn(0f, 1f))
            bossDepthScale = 1.92f + 0.34f * zoomEase

            val screamEnvelope = (1f - smoothQuintic(((t - 5.75f) / 1.65f).coerceIn(0f, 1f)))
            val vibAmp = 0.0068f * screamEnvelope
            bossX = 0.50f + sin(t * 67f) * vibAmp
            bossY = 0.49f + cos(t * 79f) * vibAmp
            censorX = bossX
            censorY = bossY - 0.022f * bossDepthScale
            handSpreadFactor = 0.92f + 0.14f * sin(p3 * PI.toFloat())
            handRaiseLeft = 0.22f * sin(p3 * PI.toFloat())
            handRaiseRight = 0.22f * sin(p3 * PI.toFloat())
            attackPulse = (1f - p3 * 0.5f).coerceIn(0.35f, 1f)

            if (t < 7.35f) {
                ia.burstAccum += dt
                if (ia.burstAccum >= 0.28f) {
                    ia.burstAccum = 0f
                    ia.bursts.add(
                        DeathChromaticBurst(
                            x = bossX,
                            y = bossY,
                            duration = 0.55f,
                            golden = (ia.bursts.size % 2 == 0)
                        )
                    )
                    screenShake = max(screenShake, 0.24f)
                }
            }

            ia.lensFlareAlpha = (0.86f + 0.14f * sin(t * 11f)).coerceIn(0f, 1f)
            ia.letterboxProgress = smoothQuintic(((t - 5.75f) / 0.45f).coerceIn(0f, 1f))
            ia.titleCardAlpha = smoothQuintic(((t - 5.84f) / 0.36f).coerceIn(0f, 1f))
            ia.titleCardSlide = smoothQuintic(((t - 5.80f) / 0.48f).coerceIn(0f, 1f))
            return
        }

        // Акт 4 (8.10..9.20s): Ультра-плавный квинтик-отъезд кино-полос и Божества на боевую позицию
        ia.stage = 4
        ia.panel = 6
        ia.whiteFlash = max(0f, ia.whiteFlash - dt * 2.5f)
        val p4 = ((t - 8.10f) / (ia.totalDuration - 8.10f).coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        val ease4 = smoothQuintic(p4)
        val outP = smoothQuintic((p4 / 0.48f).coerceIn(0f, 1f))
        ia.letterboxProgress = (1f - outP).coerceIn(0f, 1f)
        ia.titleCardAlpha = (1f - outP).coerceIn(0f, 1f)
        ia.titleCardSlide = 1f + outP
        ia.nebulaAlpha = (1f - ease4).coerceIn(0f, 1f)
        ia.lensFlareAlpha = (1f - ease4).coerceIn(0f, 1f)

        bossX = 0.50f
        bossY = 0.49f + (0.22f - 0.49f) * ease4
        bossDepthScale = 2.26f + (1.0f - 2.26f) * ease4
        bossOpacity = 1f
        censorX = bossX
        censorY = bossY - 0.022f * bossDepthScale
        handSpreadFactor = 1f
        handRaiseLeft = 0f
        handRaiseRight = 0f
        attackPulse = 0.35f * (1f - ease4)
        advanceWingCycle(dt, 1.05f, events, allowSound = false)

        if (t >= ia.totalDuration) {
            completeIntro(events, skipped = false)
        }
    }

    private fun updateDeathAnimation(dt: Float, events: MutableList<EngineEvent>) {
        val da = deathAnimationState ?: run {
            completeVictory(events)
            return
        }
        da.timer += dt
        val t = da.timer

        // Stage timeline (DeathAnimations.cs: затемнение -> текст -> расцвет ладоней -> отход далеко вдаль -> сокрушительный удар в экран!)
        val blackStart = 1.40f
        val blackFull = 2.40f
        val textShowTime = 2.40f
        val textEndTime = 4.70f
        val spiralEndTime = 6.35f
        val chargeStartTime = 7.40f
        val totalEndTime = da.totalDuration

        // Обновление хроматических вспышек этапа 1
        for (i in da.bursts.indices.reversed()) {
            val b = da.bursts[i]
            b.timer += dt
            if (b.timer >= b.duration) da.bursts.removeAt(i)
        }

        // Этап 1 (0..2.40s): долгий крик, хроматические кольца и погружение экрана в чёрную пустоту
        if (t <= blackFull) {
            bossZPosition = min(4.2f, t * 2.4f)
            val jitter = sin(t * 71f) * 0.008f
            val destX = 0.5f + jitter
            val destY = (0.28f - bossZPosition * 0.015f).coerceIn(0.18f, 0.36f)
            bossX += (destX - bossX) * min(1f, dt * 6f)
            bossY += (destY - bossY) * min(1f, dt * 6f)
            bossTiltDeg = sin(t * 17f) * 5.5f
            bossOpacity = 1f
            handSpreadFactor = 1.25f + 0.12f * sin(t * 9f)
            handRaiseLeft = 0.85f
            handRaiseRight = 0.85f

            if (t < blackStart + 0.4f) {
                screenShake = max(screenShake, 0.36f)
                da.burstAccum += dt
                if (da.burstAccum >= 0.16f) {
                    da.burstAccum = 0f
                    da.bursts.add(
                        DeathChromaticBurst(
                            x = bossX,
                            y = bossY - 0.02f,
                            duration = 0.55f,
                            golden = (da.bursts.size % 2 == 0)
                        )
                    )
                    spawnBurst(bossX, bossY, 8, colorKind = if (da.bursts.size % 2 == 0) 0 else 2)
                }
            }

            if (t >= blackStart) {
                da.blackOverlayAlpha = ((t - blackStart) / (blackFull - blackStart)).coerceIn(0f, 1f)
            }
        } else {
            da.blackOverlayAlpha = 1f
        }

        // Этап 2 (2.40..4.70s): абсолютная тьма + «ТЫ ПРОШЁЛ ИСПЫТАНИЕ.»
        if (t in textShowTime..textEndTime) {
            if (!da.pulseTriggered) {
                da.pulseTriggered = true
                da.congratulatoryTextVisible = true
                events.add(EngineEvent.PHASE_SHIFT)
            }
            val inFade = ((t - textShowTime) / 0.25f).coerceIn(0f, 1f)
            val outFade = ((textEndTime - t) / 0.25f).coerceIn(0f, 1f)
            da.congratulatoryAlpha = min(inFade, outFade)
            bossZPosition = 0f
            bossX = 0.5f
            bossY = 0.28f
            bossTiltDeg = 0f
            bossOpacity = 0f
        } else if (t > textEndTime && !da.textHideTriggered) {
            da.textHideTriggered = true
            da.congratulatoryTextVisible = false
            da.congratulatoryAlpha = 0f
            events.add(EngineEvent.GLITCH)
        }

        // Этап 3 (4.70..7.40s): от центра расцветают 78 белых ладоней с огнём -> затем ВСЕ ВМЕСТЕ уходят далеко вдаль в перспективе (замах перед ударом!)
        if (t in textEndTime..chargeStartTime) {
            bossX = 0.5f
            bossY = 0.50f
            bossOpacity = 0f

            if (t <= spiralEndTime) {
                val spiralFrac = ((t - textEndTime) / (spiralEndTime - textEndTime)).coerceIn(0f, 1f)
                val targetHandCount = (spiralFrac * 78f).roundToInt().coerceIn(0, 78)
                val goldenRatio = 1.6180339f
                while (da.spiralHands.size < targetHandCount) {
                    val idx = da.spiralHands.size
                    val ang = 2f * PI.toFloat() * goldenRatio * idx
                    val radiusNorm = 0.032f + sqrt(idx.toFloat()) * 0.064f
                    val rx = cos(ang) * radiusNorm
                    val ry = sin(ang) * (radiusNorm / aspectRatio)
                    val bScale = 0.86f + (idx % 4) * 0.07f
                    da.spiralHands.add(
                        DeathSpiralHand(
                            index = idx,
                            x = 0.50f + rx,
                            y = 0.50f + ry,
                            scale = bScale,
                            rotationDeg = sin(idx * 2.13f) * 22f,
                            alpha = 0f,
                            spawnAge = 0f,
                            relX = rx,
                            relY = ry,
                            baseScale = bScale
                        )
                    )
                    if (idx % 9 == 0) {
                        screenShake = max(screenShake, 0.16f)
                    }
                }
                bossZPosition = 0f
            } else {
                // Отход всего роя ладоней ДАЛЕКО ВДАЛЬ (Z: 0 -> 11.5) с коротким напряжённым замиранием перед броском!
                if (!da.heartbeatTriggered) {
                    da.heartbeatTriggered = true
                    events.add(EngineEvent.HEARTBEAT)
                }
                val recedeP = ((t - spiralEndTime) / 0.82f).coerceIn(0f, 1f)
                val recedeEase = smoothQuintic(recedeP)
                bossZPosition = 11.5f * recedeEase
                screenShake = max(screenShake, 0.08f + 0.14f * recedeEase)
            }

            val perspScale = 1f / (1f + bossZPosition * 0.24f)
            val tensionShake = if (t > spiralEndTime + 0.68f) sin(t * 62f) * 0.004f else 0f
            for (hand in da.spiralHands) {
                hand.spawnAge += dt
                hand.alpha = min(1f, hand.alpha + dt * 7.5f)
                hand.x = 0.50f + hand.relX * perspScale + tensionShake
                hand.y = 0.50f + hand.relY * perspScale
                hand.scale = hand.baseScale * perspScale
            }
        }

        // Этап 4 (7.40..9.50s): СОКРУШИТЕЛЬНЫЙ БРОСОК ВСЕХ ЛАДОНЕЙ ИЗДАЛЕКА ПРЯМО В ЭКРАН -> ВДРЕБЕЗГИ ЛОМАЮТ СТЕКЛО!
        if (t >= chargeStartTime) {
            if (!da.shatterTriggered) {
                val slamDur = 0.30f
                val p = ((t - chargeStartTime) / slamDur).coerceIn(0f, 1f)
                val easeIn = p * p * p
                bossZPosition = 11.5f * (1f - easeIn) - 3.30f * easeIn
                val perspScale = (1f / (1f + bossZPosition * 0.24f).coerceAtLeast(0.18f)).coerceAtMost(5.2f)
                bossOpacity = 0f
                screenShake = max(screenShake, 0.30f + 0.65f * easeIn)

                for (hand in da.spiralHands) {
                    hand.spawnAge += dt
                    hand.x = 0.50f + hand.relX * perspScale
                    hand.y = 0.50f + hand.relY * perspScale
                    hand.scale = hand.baseScale * perspScale
                }

                if (p >= 1f) {
                    da.shatterTriggered = true
                    da.screenShattered = true
                    da.timeSinceShatter = 0f
                    da.whiteFlash = 0.98f
                    da.chromaticAberration = 1.0f
                    screenShake = 1.0f
                    bossOpacity = 0f
                    da.spiralHands.clear()
                    events.add(EngineEvent.PUNCH)
                    events.add(EngineEvent.SUPERNOVA)
                    events.add(EngineEvent.SLASH)

                    // Лучевые трещины расколотого экрана (20 глубоких разломов реальности)
                    for (k in 0 until 20) {
                        val a = k * (2f * PI.toFloat() / 20f) + (random.nextFloat() - 0.5f) * 0.18f
                        val len = 0.78f + random.nextFloat() * 0.38f
                        screenCracks.add(
                            ScreenSplitCrack(
                                x1 = 0.5f,
                                y1 = 0.48f,
                                x2 = 0.5f + cos(a) * len,
                                y2 = 0.48f + sin(a) * (len / aspectRatio),
                                life = 1.95f,
                                maxLife = 1.95f,
                                seed = random.nextFloat()
                            )
                        )
                    }

                    // Ударные волны финального импакта
                    supernovaBlastState = SupernovaBlastState(x = 0.5f, y = 0.48f, duration = 1.65f, isRoseExplosion = true)
                    da.bursts.add(DeathChromaticBurst(x = 0.5f, y = 0.48f, duration = 0.85f, golden = true))
                    da.bursts.add(DeathChromaticBurst(x = 0.5f, y = 0.48f, duration = 1.15f, golden = false))

                    // 52 полигональных осколка экрана с мощным разлётом (ScreenShatterSystem.CreateShatterEffect)
                    for (s in 0 until 52) {
                        val ringAng = s * (2f * PI.toFloat() / 52f) + (random.nextFloat() - 0.5f) * 0.22f
                        val startDist = 0.03f + random.nextFloat() * 0.32f
                        val spd = 0.24f + random.nextFloat() * 0.78f
                        val sx = 0.5f + cos(ringAng) * startDist
                        val sy = 0.48f + sin(ringAng) * (startDist / aspectRatio)
                        val vx = cos(ringAng) * spd
                        val vy = sin(ringAng) * (spd / aspectRatio) - 0.15f * random.nextFloat()
                        val a0 = random.nextFloat() * 2f * PI.toFloat()
                        val a1 = a0 + 1.6f + random.nextFloat() * 0.9f
                        val a2 = a1 + 1.6f + random.nextFloat() * 0.9f
                        da.shards.add(
                            ScreenShatterShard(
                                x = sx,
                                y = sy,
                                vx = vx,
                                vy = vy,
                                rotDeg = random.nextFloat() * 360f,
                                vRotDeg = (random.nextFloat() - 0.5f) * 460f,
                                sizeNorm = 0.045f + random.nextFloat() * 0.075f,
                                v0x = cos(a0),
                                v0y = sin(a0),
                                v1x = cos(a1) * (0.75f + random.nextFloat() * 0.45f),
                                v1y = sin(a1) * (0.75f + random.nextFloat() * 0.45f),
                                v2x = cos(a2) * (0.75f + random.nextFloat() * 0.45f),
                                v2y = sin(a2) * (0.75f + random.nextFloat() * 0.45f),
                                tintKind = s % 3
                            )
                        )
                    }
                    spawnBurst(0.5f, 0.48f, 32, colorKind = 0)
                }
            } else {
                da.timeSinceShatter += dt
                da.whiteFlash = max(0f, da.whiteFlash - dt * 2.1f)
                da.chromaticAberration = max(0f, da.chromaticAberration - dt * 0.65f)
                for (sh in da.shards) {
                    sh.vy += 0.68f * dt
                    sh.x += sh.vx * dt
                    sh.y += sh.vy * dt
                    sh.rotDeg += sh.vRotDeg * dt
                }
            }
        }

        // Обновление масштаба глубины и прерывистого цензора при зуме вплотную
        bossDepthScale = (1f / (bossZPosition + 1f).coerceAtLeast(0.18f)).coerceAtMost(5.5f)
        censorX = bossX
        censorY = bossY - 0.022f * bossDepthScale

        if (t >= totalEndTime) {
            completeVictory(events)
        }
    }

    private fun applyPlayerHit(events: MutableList<EngineEvent>) {
        playerHp = max(0, playerHp - 1)
        hitsTaken++
        invulnTimer = 1.45f
        playerHitFlash = 1f
        screenShake = 0.65f
        spawnBurst(playerX, playerY, 16, colorKind = 2)
        events.add(EngineEvent.PLAYER_HIT)

        if (playerHp <= 0) {
            status = BattlePhaseStatus.DEFEAT
            clearAllHazards()
            bossZPosition = 0f
            bossDepthScale = 1f
            bossOpacity = 1f
            showQuote("Твой свет угас, не выдержав испытания.", 6f)
        }
    }

    private fun checkPlayerCollision(): Boolean {
        for (p in projectiles) {
            if (aspectDist(playerX, playerY, p.x, p.y) <= (playerHitRadius + p.radius * 0.72f)) {
                return true
            }
        }

        for (b in beams) {
            if (b.timer >= b.telegraphSec && b.timer < b.telegraphSec + b.activeSec) {
                val dist = pointToSegmentAspectDist(playerX, playerY, b.x1, b.y1, b.x2, b.y2)
                if (dist <= (playerHitRadius + b.widthNorm * 0.45f)) {
                    return true
                }
            }
        }

        for (sf in smashFists) {
            if (sf.timer >= sf.telegraphSec && sf.timer <= sf.telegraphSec + sf.slamSec) {
                val ux = cos(sf.angle)
                val uy = sin(sf.angle) / aspectRatio
                val dist = pointToSegmentAspectDist(
                    playerX, playerY,
                    sf.centerX - ux * 0.45f, sf.centerY - uy * 0.45f,
                    sf.centerX + ux * 0.45f, sf.centerY + uy * 0.45f
                )
                if (dist <= 0.044f) return true
            }
        }

        solarNeedleWaveState?.let { snw ->
            if (snw.timer >= snw.spinDuration + snw.lockDuration) {
                val len = 1.45f
                val arms = max(3, snw.needleCount)
                for (arm in 0 until arms) {
                    val a = snw.angle + arm * (2f * PI.toFloat() / arms)
                    val ex = snw.cx + cos(a) * len
                    val ey = snw.cy + sin(a) * (len / aspectRatio)
                    val dist = pointToSegmentAspectDist(playerX, playerY, snw.cx, snw.cy, ex, ey)
                    if (dist <= (playerHitRadius + 0.042f)) return true
                }
            }
        }

        superCosmicBeamState?.let { scb ->
            if (scb.timer >= scb.chargeDuration && scb.timer < scb.chargeDuration + scb.activeDuration) {
                val len = 1.55f
                val ex = scb.originX + cos(scb.angle) * len
                val ey = scb.originY + sin(scb.angle) * (len / aspectRatio)
                val dist = pointToSegmentAspectDist(playerX, playerY, scb.originX, scb.originY, ex, ey)
                if (dist <= (playerHitRadius + scb.widthNorm * 0.42f)) return true
            }
        }

        clockState?.let { clk ->
            if (clk.timer >= 1.1f && aspectDist(playerX, playerY, clk.cx, clk.cy) > clk.deathZoneRadius) {
                return true
            }
        }

        for (fg in fallingGalaxies) {
            if (fg.active && aspectDist(playerX, playerY, fg.x, fg.y) <= (playerHitRadius + 0.055f)) {
                return true
            }
        }

        blackHoleState?.let { bh ->
            if (aspectDist(playerX, playerY, bh.x, bh.y) <= 0.055f) {
                return true
            }
        }

        return false
    }

    private fun spawnLightOrb() {
        for (attempt in 0 until 8) {
            val ox = 0.14f + random.nextFloat() * 0.72f
            val oy = 0.34f + random.nextFloat() * 0.50f
            val safeFromHole = blackHoleState?.let { aspectDist(ox, oy, it.x, it.y) > 0.14f } ?: true
            val safeFromClock = clockState?.let { aspectDist(ox, oy, it.cx, it.cy) < it.deathZoneRadius - 0.08f } ?: true
            val awayFromPlayer = aspectDist(ox, oy, playerX, playerY) > 0.14f
            if (safeFromHole && safeFromClock && (awayFromPlayer || attempt == 7)) {
                orbs.add(LightOrb(ox, oy))
                return
            }
        }
    }

    private fun addProjectile(p: Projectile) {
        if (projectiles.size >= 220) {
            projectiles.removeAt(0)
        }
        projectiles.add(p)
    }

    private fun spawnBurst(x: Float, y: Float, count: Int, colorKind: Int) {
        for (i in 0 until count) {
            if (particles.size >= 130) particles.removeAt(0)
            val ang = random.nextFloat() * (2f * PI.toFloat())
            val spd = 0.10f + random.nextFloat() * 0.38f
            val maxL = 0.28f + random.nextFloat() * 0.32f
            particles.add(
                Particle(
                    x = x,
                    y = y,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * (spd / aspectRatio),
                    life = maxL,
                    maxLife = maxL,
                    size = 0.008f + random.nextFloat() * 0.010f,
                    colorKind = colorKind
                )
            )
        }
    }

    private fun updateParticles(dt: Float) {
        for (i in particles.indices.reversed()) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
            }
        }
    }

    private fun updateFeedbackEffects(dt: Float) {
        for (i in floatingTexts.indices.reversed()) {
            val ft = floatingTexts[i]
            ft.life -= dt
            if (ft.life <= 0f) {
                floatingTexts.removeAt(i)
            } else {
                ft.y -= 0.085f * dt
            }
        }
        for (i in hitRings.indices.reversed()) {
            val ring = hitRings[i]
            ring.timer += dt
            if (ring.timer >= ring.duration) {
                hitRings.removeAt(i)
            }
        }
    }

    private fun showQuote(text: String, durationSec: Float) {
        activeQuote = text
        quoteTimer = durationSec
    }

    private fun aspectDist(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = (y1 - y2) * aspectRatio
        return sqrt(dx * dx + dy * dy)
    }

    private fun pointToSegmentAspectDist(
        px: Float,
        py: Float,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float
    ): Float {
        val ax = x1
        val ay = y1 * aspectRatio
        val bx = x2
        val by = y2 * aspectRatio
        val qx = px
        val qy = py * aspectRatio
        val vx = bx - ax
        val vy = by - ay
        val lenSq = vx * vx + vy * vy
        if (lenSq <= 0.000001f) {
            val dx = qx - ax
            val dy = qy - ay
            return sqrt(dx * dx + dy * dy)
        }
        val t = (((qx - ax) * vx + (qy - ay) * vy) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * vx
        val cy = ay + t * vy
        val dx = qx - cx
        val dy = qy - cy
        return sqrt(dx * dx + dy * dy)
    }
}
