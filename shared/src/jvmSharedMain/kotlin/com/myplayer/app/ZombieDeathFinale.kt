package com.myplayer.app

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ==================== Причина гибели и компактный снимок финала ====================

enum class ZombieDeathCause {
    MELEE,
    PROJECTILE,
    ACID_HAZARD,
    EXPLOSION,
    BLEEDOUT,
    UNKNOWN
}

enum class ZombieDeathFinaleMode {
    DUAL_TUG_OF_WAR,
    SOLO_FEAST,
    COLLAPSE_ONLY
}

enum class ZombieDeathFinalePhase {
    COLLAPSE,
    GRAB_AND_TEAR,
    TUG_OF_WAR,
    SNAP_AND_FEAST,
    FINISHED
}

data class FallenHeroSnapshot(
    val peerId: String,
    val name: String,
    val isLocal: Boolean,
    val cls: ZombieClass,
    val weapon: ZombieWeaponDef,
    val weaponTier: ZombieItemTier,
    val x: Float,
    val y: Float,
    val angle: Float,
    val walkPhase: Float,
    val impulseDirX: Float,
    val impulseDirY: Float,
    val cause: ZombieDeathCause,
    val killerZombieId: Int
)

data class FinaleZombieSnapshot(
    val id: Int,
    val kind: ZombieKind,
    val bossType: ZombieBossType?,
    val eliteMod: ZombieEliteMod,
    val x: Float,
    val y: Float,
    val angle: Float,
    val radius: Float,
    val walkPhase: Float,
    val hp: Float,
    val maxHp: Float,
    val attackPhase: ZombieAttackPhase,
    val attackKind: ZombieAttackKind,
    val attackSide: Int,
    val attackProgress: Float,
    val cryoTimer: Float,
    val burnTimer: Float
) {
    val isBoss: Boolean get() = bossType != null
    val isElite: Boolean get() = eliteMod != ZombieEliteMod.NONE
}

data class ZombieDeathFinaleSnapshot(
    val runId: Long,
    val eventSeed: Long,
    val location: ZombieLocation,
    val hero: FallenHeroSnapshot,
    val initialCamera: ZombieShooterEngine.CameraRect,
    val nearbyZombies: List<FinaleZombieSnapshot>,
    val isCoopMatch: Boolean
)

// ==================== Состояние актёров финала (без покадровых аллокаций) ====================

internal class FinaleArmIkState {
    var active: Boolean = false
    var shX: Float = 0f
    var shY: Float = 0f
    var elX: Float = 0f
    var elY: Float = 0f
    var haX: Float = 0f
    var haY: Float = 0f
    var gripWorldX: Float = 0f
    var gripWorldY: Float = 0f
    var isNearLayer: Boolean = true
    var tension: Float = 0f
}

internal class FinaleActorState(
    val snap: FinaleZombieSnapshot,
    val roleSlot: Int, // 0 = первый захватчик (A), 1 = соперник (B), 2..4 = фоновые поедатели
    val isWinner: Boolean
) {
    var x: Float = snap.x
    var y: Float = snap.y
    var angle: Float = snap.angle
    var walkPhase: Float = snap.walkPhase
    var bodyOffX: Float = 0f
    var bodyOffY: Float = 0f
    var torsoTwistDeg: Float = 0f
    var headOffX: Float = 0.14f
    var headOffY: Float = 0f
    var headYawDeg: Float = 0f
    var shieldOffX: Float = 0f
    var jawOpen: Float = 0f
    var crouchScale: Float = 1f
    var stepBrace: Float = 0f // -1..+1 упор ногами / отшагивание
    var holdingArm: Boolean = false
    var grabbingGripIndex: Int = -1 // 0 = gripA (предплечье), 1 = gripB (запястье/перчатка), 2 = обе руки (победитель)
    val leftArmIk = FinaleArmIkState()
    val rightArmIk = FinaleArmIkState()
}

internal class FinaleHeroPoseState {
    var x: Float = 0f
    var y: Float = 0f
    var angle: Float = 0f
    var collapseFrac: Float = 0f // 0 = стоит в момент последнего удара, 1 = лежит на земле
    var legBuckle: Float = 0f
    var armDetached: Boolean = false
    var missingArmSide: Int = 1 // -1 левая, +1 правая
    var intactArmMidX: Float = 0f
    var intactArmMidY: Float = 0f
    var intactArmAngle: Float = 0f
    var intactArmShoulderX: Float = 0f
    var intactArmShoulderY: Float = 0f
    var intactArmHandX: Float = 0f
    var intactArmHandY: Float = 0f
    // Отскочившее визуальное оружие (инвентарь не меняется)
    var weaponDropped: Boolean = false
    var weaponX: Float = 0f
    var weaponY: Float = 0f
    var weaponAngle: Float = 0f
}

internal class FinaleSeveredArmState {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var angle: Float = 0f
    var halfLen: Float = ZombieDeathFinalePlayer.ARM_HALF_LEN
    var gripAX: Float = 0f
    var gripAY: Float = 0f
    var gripBX: Float = 0f
    var gripBY: Float = 0f
    var tensionFrac: Float = 0f
    var side: Int = 1 // -1 левая, +1 правая
}

internal class FinaleDroplet {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var vx: Float = 0f
    var vy: Float = 0f
    var life: Float = 0f
    var maxLife: Float = 0.45f
    var radius: Float = 2.5f
    var color: Color = Color(0xFF991B1B)
}

internal class FinaleStain {
    var active: Boolean = false
    var x: Float = 0f
    var y: Float = 0f
    var radius: Float = 12f
    var alpha: Float = 0f
    var color: Color = Color(0xFF5C0E18)
}

// ==================== Решатель двухзвенной кинематики (IK) ====================

internal fun solveTwoBoneIk2D(
    shX: Float,
    shY: Float,
    targetX: Float,
    targetY: Float,
    l1: Float,
    l2: Float,
    bendSide: Float, // -1f = наружу влево, +1f = наружу вправо
    out: FinaleArmIkState
) {
    val dx = targetX - shX
    val dy = targetY - shY
    val rawDist = hypot(dx, dy)
    val maxReach = (l1 + l2) * 0.985f
    val minReach = (abs(l1 - l2) + 1.5f).coerceAtMost(maxReach * 0.6f)
    val d = rawDist.coerceIn(minReach, maxReach)

    val ux = if (rawDist > 0.001f) dx / rawDist else 1f
    val uy = if (rawDist > 0.001f) dy / rawDist else 0f

    val cosA = ((l1 * l1 + d * d - l2 * l2) / (2f * l1 * d)).coerceIn(-1f, 1f)
    val sinA = sqrt((1f - cosA * cosA).coerceAtLeast(0f))

    // Перпендикуляр к линии плечо->кисть в сторону анатомического сгиба локтя
    val perpX = -uy * bendSide
    val perpY = ux * bendSide

    out.active = true
    out.shX = shX
    out.shY = shY
    out.elX = shX + (ux * cosA + perpX * sinA) * l1
    out.elY = shY + (uy * cosA + perpY * sinA) * l1
    out.haX = shX + ux * d
    out.haY = shY + uy * d
    out.gripWorldX = targetX
    out.gripWorldY = targetY
    out.tension = (rawDist / (l1 + l2).coerceAtLeast(1f)).coerceIn(0f, 1.15f)
}

// ==================== Хореограф и проигрыватель сцены гибели ====================

class ZombieDeathFinalePlayer(
    val snapshot: ZombieDeathFinaleSnapshot,
    private val obstacles: List<ZombieMapObstacle>
) {
    companion object {
        const val DUAL_DURATION_SEC = 4.35f
        const val SOLO_DURATION_SEC = 3.20f
        const val COLLAPSE_ONLY_DURATION_SEC = 1.75f

        const val DUAL_TEAR_TIME_SEC = 0.84f
        const val DUAL_RIVAL_GRAB_SEC = 1.28f
        const val DUAL_SNAP_TIME_SEC = 2.92f
        const val SOLO_TEAR_TIME_SEC = 0.90f

        const val ARM_HALF_LEN = 14.8f
        const val GRIP_A_LOCAL_X = -ARM_HALF_LEN * 0.62f // ближний к плечу край рукава
        const val GRIP_B_LOCAL_X = ARM_HALF_LEN * 0.34f  // запястье перед крупной светлой перчаткой

        private const val CUE_WEAPON_DROP = 1 shl 0
        private const val CUE_ARM_TEAR = 1 shl 1
        private const val CUE_TUG_STRAIN_1 = 1 shl 2
        private const val CUE_TUG_STRAIN_2 = 1 shl 3
        private const val CUE_GRIP_SNAP = 1 shl 4
        private const val CUE_FEAST_BITE_1 = 1 shl 5
        private const val CUE_FEAST_BITE_2 = 1 shl 6
        private const val CUE_FEAST_BITE_3 = 1 shl 7

        private val CANDIDATE_ANGLES = floatArrayOf(
            0f, 0.52f, -0.52f, 1.05f, -1.05f, 1.57f, -1.57f, 2.09f, -2.09f, 2.62f, -2.62f, 3.14159f
        )

        private fun mixSeed(seed: Long, salt: Long): Long {
            var z = seed xor salt
            z = (z xor (z ushr 30)) * -4658895280553007687L
            z = (z xor (z ushr 27)) * -7723592293110705685L
            return z xor (z ushr 31)
        }

        private fun seedFloat(seed: Long, salt: Long): Float {
            val bits = (mixSeed(seed, salt) ushr 40) and 0xFFFFFFL
            return bits.toFloat() / 0x1000000.toFloat()
        }

        private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)
        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0).coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun easeOutCubic(t: Float): Float {
            val inv = 1f - t.coerceIn(0f, 1f)
            return 1f - inv * inv * inv
        }

        private fun easeInOutCubic(t: Float): Float {
            val c = t.coerceIn(0f, 1f)
            return if (c < 0.5f) 4f * c * c * c else {
                val f = -2f * c + 2f
                1f - f * f * f * 0.5f
            }
        }

        private fun lerpAngle(a: Float, b: Float, t: Float): Float {
            var diff = (b - a) % (2f * PI.toFloat())
            if (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
            if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
            return a + diff * t.coerceIn(0f, 1f)
        }
    }

    val mode: ZombieDeathFinaleMode
    val durationSec: Float
    val winnerIndex: Int // 0 = первый захватчик (A), 1 = соперник (B), -1 = нет дуэли
    val armSide: Int // -1 = левая, +1 = правая
    val tearTimeSec: Float

    internal val primaryA: FinaleActorState?
    internal val primaryB: FinaleActorState?
    internal val feeders: List<FinaleActorState>
    internal val allActors: List<FinaleActorState>
    val participatingZombieIds: Set<Int>

    internal val heroPose = FinaleHeroPoseState()
    internal val severedArm = FinaleSeveredArmState()
    internal val droplets = Array(28) { FinaleDroplet() }
    internal val stains = Array(4) { FinaleStain() }
    private val cueOutScratch = ArrayList<ZombieFinaleSoundCue>(4)

    var elapsedSec: Float = 0f
        private set
    var skipped: Boolean = false
        private set

    val isFinished: Boolean
        get() = skipped || elapsedSec >= durationSec

    val isActive: Boolean
        get() = !isFinished

    val hudFadeAlpha: Float
        get() = (1f - easeOutCubic(elapsedSec / 0.42f)).coerceIn(0f, 1f)

    val outroFadeAlpha: Float
        get() {
            val start = (durationSec - 0.34f).coerceAtLeast(0.4f)
            return smoothstep(start, durationSec, elapsedSec)
        }

    val currentPhase: ZombieDeathFinalePhase
        get() = when {
            isFinished -> ZombieDeathFinalePhase.FINISHED
            mode == ZombieDeathFinaleMode.COLLAPSE_ONLY -> ZombieDeathFinalePhase.COLLAPSE
            elapsedSec < 0.45f -> ZombieDeathFinalePhase.COLLAPSE
            mode == ZombieDeathFinaleMode.SOLO_FEAST ->
                if (elapsedSec < SOLO_TEAR_TIME_SEC + 0.30f) ZombieDeathFinalePhase.GRAB_AND_TEAR
                else ZombieDeathFinalePhase.SNAP_AND_FEAST
            elapsedSec < 1.35f -> ZombieDeathFinalePhase.GRAB_AND_TEAR
            elapsedSec < 2.95f -> ZombieDeathFinalePhase.TUG_OF_WAR
            else -> ZombieDeathFinalePhase.SNAP_AND_FEAST
        }

    // Расчётная геометрия сцены (неизменная после конструктора)
    private val heroStartX = snapshot.hero.x
    private val heroStartY = snapshot.hero.y
    private val heroStartAngle = snapshot.hero.angle
    private val heroRestX: Float
    private val heroRestY: Float
    private val heroRestAngle: Float
    private val weaponStartX: Float
    private val weaponStartY: Float
    private val weaponRestX: Float
    private val weaponRestY: Float
    private val weaponRestAngle: Float

    private val tugAxisX: Float
    private val tugAxisY: Float
    private val tugCenterX: Float
    private val tugCenterY: Float
    private val tugSpanA: Float
    private val tugSpanB: Float
    private val tearArmX: Float
    private val tearArmY: Float
    private val tearArmAngle: Float
    private val aGrabSpotX: Float
    private val aGrabSpotY: Float
    private val aBaseHoldX: Float
    private val aBaseHoldY: Float
    private val bBaseHoldX: Float
    private val bBaseHoldY: Float
    private val feederTargetsX = FloatArray(3)
    private val feederTargetsY = FloatArray(3)
    private val feederAngles = FloatArray(3)

    private var emittedCueMask = 0
    private var dropletBurstMask = 0
    private var dropletCursor = 0
    private var lastParticleT = 0f

    var cameraRect: ZombieShooterEngine.CameraRect = snapshot.initialCamera
        private set

    init {
        val h = snapshot.hero
        val seed = snapshot.eventSeed

        // 1. Вектор падения героя (в сторону импульса последнего удара, с проверкой стен!)
        val impLen = hypot(h.impulseDirX, h.impulseDirY)
        val rawImpX = if (impLen > 0.1f) h.impulseDirX / impLen else -cos(h.angle)
        val rawImpY = if (impLen > 0.1f) h.impulseDirY / impLen else -sin(h.angle)
        val fallDist = 15f
        val (rx, ry) = resolvePoint(heroStartX + rawImpX * fallDist, heroStartY + rawImpY * fallDist, ZombieShooterEngine.PLAYER_RADIUS)
        heroRestX = rx
        heroRestY = ry
        val fallTwist = if (seedFloat(seed, 11L) < 0.5f) 0.28f else -0.28f
        heroRestAngle = h.angle + fallTwist

        // 2. Выскальзывающее оружие (визуальный объект, скользит в сторону от тела, не входит в стену)
        val wOutX = cos(h.angle)
        val wOutY = sin(h.angle)
        val wPerpX = -wOutY * (if (seedFloat(seed, 17L) < 0.5f) 1f else -1f)
        val wPerpY = wOutX * (if (seedFloat(seed, 17L) < 0.5f) 1f else -1f)
        weaponStartX = heroStartX + wOutX * 15f
        weaponStartY = heroStartY + wOutY * 15f
        val slideDirX = wOutX * 0.72f + wPerpX * 0.69f
        val slideDirY = wOutY * 0.72f + wPerpY * 0.69f
        val (wx, wy) = resolvePoint(weaponStartX + slideDirX * 36f, weaponStartY + slideDirY * 36f, 10f)
        weaponRestX = wx
        weaponRestY = wy
        weaponRestAngle = h.angle + (if (seedFloat(seed, 23L) < 0.5f) 0.95f else -0.95f)

        // 3. Отбор реально живых ближайших врагов с прямой видимостью (без телепортации сквозь стены)
        val eligible = ArrayList<FinaleZombieSnapshot>(snapshot.nearbyZombies.size)
        for (z in snapshot.nearbyZombies) {
            if (z.hp <= 0f) continue
            val d = hypot(z.x - heroRestX, z.y - heroRestY)
            if (d > 330f) continue
            if (!isSegmentClear(z.x, z.y, heroRestX, heroRestY, 2f)) continue
            eligible.add(z)
        }

        // Приоритет A: нанёсший последний удар вблизи, иначе ближайший доступный
        val chosenA = eligible.firstOrNull {
            it.id == h.killerZombieId && hypot(it.x - heroRestX, it.y - heroRestY) <= 220f
        } ?: eligible.minByOrNull { hypot(it.x - heroRestX, it.y - heroRestY) }

        // Приоритет B: соперник с другого угла (чтобы не накладывались друг на друга)
        var chosenB: FinaleZombieSnapshot? = null
        if (chosenA != null) {
            val angA = atan2(chosenA.y - heroRestY, chosenA.x - heroRestX)
            var bestScore = Float.MAX_VALUE
            for (cand in eligible) {
                if (cand.id == chosenA.id) continue
                val d = hypot(cand.x - heroRestX, cand.y - heroRestY)
                if (d > 310f) continue
                val angC = atan2(cand.y - heroRestY, cand.x - heroRestX)
                val cosDiff = cos(angC - angA)
                // Штраф за подход с того же самого угла; бонус за разнообразие архетипа
                val sameSidePenalty = if (cosDiff > 0.65f) 115f else if (cosDiff > 0.25f) 45f else 0f
                val varietyBonus = if (cand.kind != chosenA.kind) -26f else 0f
                val score = d + sameSidePenalty + varietyBonus
                if (score < bestScore) {
                    bestScore = score
                    chosenB = cand
                }
            }
        }

        // 4. Оценка свободного коридора для перетягивания (у тесной стены зеркалим/поворачиваем ось вдоль стены!)
        val rA = chosenA?.radius ?: 15f
        val rB = chosenB?.radius ?: 15f
        val minDualSideA = rA + ARM_HALF_LEN + 20f
        val minDualSideB = rB + ARM_HALF_LEN + 20f

        var plannedMode: ZombieDeathFinaleMode
        var bestAxisX = 1f
        var bestAxisY = 0f
        var bestCenterX = heroRestX
        var bestCenterY = heroRestY
        var bestSpanA = 26f
        var bestSpanB = 26f

        if (chosenA != null && chosenB != null) {
            val prefAng = atan2(chosenB.y - chosenA.y, chosenB.x - chosenA.x)
            var bestClearScore = -1f
            for (offset in CANDIDATE_ANGLES) {
                val candAng = prefAng + offset
                val ax = cos(candAng)
                val ay = sin(candAng)
                val perpX = -ay
                val perpY = ax
                // Проверяем обе стороны перпендикуляра от корпуса героя (зеркалирование у стены!)
                for (sideSign in intArrayOf(1, -1)) {
                    val shiftDist = ZombieShooterEngine.PLAYER_RADIUS + 20f + max(rA, rB) * 0.25f
                    val cx = heroRestX + perpX * sideSign * shiftDist
                    val cy = heroRestY + perpY * sideSign * shiftDist
                    if (!isPointClear(cx, cy, 14f)) continue
                    if (!isSegmentClear(heroRestX, heroRestY, cx, cy, 4f)) continue

                    val clearNeg = rayClearance(cx, cy, -ax, -ay, minDualSideA + 44f, rA * 0.85f)
                    val clearPos = rayClearance(cx, cy, ax, ay, minDualSideB + 44f, rB * 0.85f)
                    if (clearNeg < minDualSideA || clearPos < minDualSideB) continue

                    val alignBonus = max(0f, cos(offset)) * 22f
                    val clearScore = min(clearNeg - minDualSideA, clearPos - minDualSideB) + alignBonus
                    if (clearScore > bestClearScore) {
                        bestClearScore = clearScore
                        bestAxisX = ax
                        bestAxisY = ay
                        bestCenterX = cx
                        bestCenterY = cy
                        bestSpanA = min(28f, (clearNeg - minDualSideA) * 0.65f + 16f)
                        bestSpanB = min(28f, (clearPos - minDualSideB) * 0.65f + 16f)
                    }
                }
            }
            if (bestClearScore >= 0f) {
                plannedMode = ZombieDeathFinaleMode.DUAL_TUG_OF_WAR
            } else {
                // Очень тесный тупик: упрощаем до одиночного захвата, чтобы никто не ушёл в стену
                plannedMode = ZombieDeathFinaleMode.SOLO_FEAST
            }
        } else if (chosenA != null) {
            plannedMode = ZombieDeathFinaleMode.SOLO_FEAST
        } else {
            plannedMode = ZombieDeathFinaleMode.COLLAPSE_ONLY
        }

        if (plannedMode == ZombieDeathFinaleMode.SOLO_FEAST && chosenA != null) {
            val prefAng = atan2(chosenA.y - heroRestY, chosenA.x - heroRestX)
            var bestSoloClear = -1f
            for (offset in CANDIDATE_ANGLES) {
                val a = prefAng + offset
                val ax = cos(a)
                val ay = sin(a)
                val clr = rayClearance(heroRestX, heroRestY, ax, ay, rA + 58f, rA * 0.85f)
                val sc = clr + max(0f, cos(offset)) * 18f
                if (sc > bestSoloClear) {
                    bestSoloClear = sc
                    bestAxisX = -ax
                    bestAxisY = -ay
                }
            }
            val (scx, scy) = resolvePoint(
                heroRestX - bestAxisX * (ZombieShooterEngine.PLAYER_RADIUS + 18f),
                heroRestY - bestAxisY * (ZombieShooterEngine.PLAYER_RADIUS + 18f),
                12f
            )
            bestCenterX = scx
            bestCenterY = scy
            bestSpanA = 20f
            bestSpanB = 18f
        }

        mode = plannedMode
        tugAxisX = bestAxisX
        tugAxisY = bestAxisY
        tugCenterX = bestCenterX
        tugCenterY = bestCenterY
        tugSpanA = bestSpanA
        tugSpanB = bestSpanB

        durationSec = when (mode) {
            ZombieDeathFinaleMode.DUAL_TUG_OF_WAR -> DUAL_DURATION_SEC
            ZombieDeathFinaleMode.SOLO_FEAST -> SOLO_DURATION_SEC
            ZombieDeathFinaleMode.COLLAPSE_ONLY -> COLLAPSE_ONLY_DURATION_SEC
        }
        tearTimeSec = when (mode) {
            ZombieDeathFinaleMode.DUAL_TUG_OF_WAR -> DUAL_TEAR_TIME_SEC
            ZombieDeathFinaleMode.SOLO_FEAST -> SOLO_TEAR_TIME_SEC
            ZombieDeathFinaleMode.COLLAPSE_ONLY -> Float.POSITIVE_INFINITY
        }

        // Сторона отрываемой руки (выбираем ближайшую к открытой стороне коридора; при равенстве — по seed)
        val crossToCenter = cos(heroRestAngle) * (tugCenterY - heroRestY) - sin(heroRestAngle) * (tugCenterX - heroRestX)
        armSide = when {
            crossToCenter > 3f -> 1
            crossToCenter < -3f -> -1
            seedFloat(seed, 31L) < 0.5f -> -1
            else -> 1
        }

        // Выбор победителя по стабильному eventSeed с учётом архетипов (без расходования игрового RNG)
        winnerIndex = if (mode == ZombieDeathFinaleMode.DUAL_TUG_OF_WAR && chosenA != null && chosenB != null) {
            val powerA = archetypeStrength(chosenA)
            val powerB = archetypeStrength(chosenB)
            val aWinChance = (0.50f + (powerA - powerB) * 0.14f).coerceIn(0.28f, 0.72f)
            if (seedFloat(seed, 47L) < aWinChance) 0 else 1
        } else if (mode == ZombieDeathFinaleMode.SOLO_FEAST) {
            0
        } else {
            -1
        }

        // Определяем точную позу руки героя на момент отрыва (нулевой скачок при создании отдельной руки!)
        val (shX, shY, haX, haY) = computeHeroIntactArmEndpoints(heroRestX, heroRestY, heroRestAngle, armSide, collapse = 1f)
        tearArmX = (shX + haX) * 0.5f
        tearArmY = (shY + haY) * 0.5f
        tearArmAngle = atan2(haY - shY, haX - shX)

        // Точки стояния A и B в зоне перетягивания (учёт реальных радиусов боссов и щитоносцев + широкий просвет под руку!)
        val distA = rA * 1.40f + abs(GRIP_A_LOCAL_X)
        val distB = rB * 1.40f + abs(GRIP_B_LOCAL_X)
        val (agx, agy) = resolvePoint(
            tearArmX - tugAxisX * (rA * 1.24f),
            tearArmY - tugAxisY * (rA * 1.24f),
            rA
        )
        aGrabSpotX = agx
        aGrabSpotY = agy

        val (ahx, ahy) = resolvePoint(tugCenterX - tugAxisX * distA, tugCenterY - tugAxisY * distA, rA)
        aBaseHoldX = ahx
        aBaseHoldY = ahy

        val (bhx, bhy) = resolvePoint(tugCenterX + tugAxisX * distB, tugCenterY + tugAxisY * distB, rB)
        bBaseHoldX = bhx
        bBaseHoldY = bhy

        // Сборка актёров: 1..2 основных + до 3 фоновых поедателей
        val actorA = if (mode != ZombieDeathFinaleMode.COLLAPSE_ONLY && chosenA != null) {
            FinaleActorState(chosenA, roleSlot = 0, isWinner = (winnerIndex == 0))
        } else null
        val actorB = if (mode == ZombieDeathFinaleMode.DUAL_TUG_OF_WAR && chosenB != null) {
            FinaleActorState(chosenB, roleSlot = 1, isWinner = (winnerIndex == 1))
        } else null

        val usedIds = HashSet<Int>(6)
        actorA?.let { usedIds.add(it.snap.id) }
        actorB?.let { usedIds.add(it.snap.id) }

        val bgList = ArrayList<FinaleActorState>(3)
        if (mode != ZombieDeathFinaleMode.COLLAPSE_ONLY) {
            // Распределяем до 3 фоновых зомби вокруг противоположной от перетягивания дуги тела героя
            val awayFromTugAng = atan2(heroRestY - tugCenterY, heroRestX - tugCenterX)
            val bgArcOffsets = floatArrayOf(0f, 0.92f, -0.92f)
            val remaining = eligible
                .filter { it.id !in usedIds && hypot(it.x - heroRestX, it.y - heroRestY) <= 290f }
                .sortedBy { hypot(it.x - heroRestX, it.y - heroRestY) }

            for (cand in remaining) {
                if (bgList.size >= 3) break
                val slotIdx = bgList.size
                val slotAng = awayFromTugAng + bgArcOffsets[slotIdx]
                val standDist = ZombieShooterEngine.PLAYER_RADIUS + cand.radius * 0.92f + 5f
                val tx = heroRestX + cos(slotAng) * standDist
                val ty = heroRestY + sin(slotAng) * standDist
                if (!isPointClear(tx, ty, cand.radius * 0.85f)) continue
                if (!isSegmentClear(cand.x, cand.y, tx, ty, 2f)) continue
                // Не загораживаем центр схватки за руку!
                if (mode == ZombieDeathFinaleMode.DUAL_TUG_OF_WAR &&
                    hypot(tx - tugCenterX, ty - tugCenterY) < cand.radius + 24f
                ) continue
                feederTargetsX[slotIdx] = tx
                feederTargetsY[slotIdx] = ty
                feederAngles[slotIdx] = atan2(heroRestY - ty, heroRestX - tx)
                bgList.add(FinaleActorState(cand, roleSlot = 2 + slotIdx, isWinner = false))
                usedIds.add(cand.id)
            }
        }

        primaryA = actorA
        primaryB = actorB
        feeders = bgList
        val combined = ArrayList<FinaleActorState>(5)
        actorA?.let { combined.add(it) }
        actorB?.let { combined.add(it) }
        combined.addAll(bgList)
        allActors = combined
        participatingZombieIds = usedIds

        // Первичное вычисление состояния на t = 0 без скачка
        evaluateAt(0f)
    }

    private fun archetypeStrength(z: FinaleZombieSnapshot): Float = when {
        z.isBoss -> 2.4f
        z.kind == ZombieKind.BLOATER -> 1.5f
        z.kind == ZombieKind.RIOT_SHIELD -> 1.4f
        z.kind == ZombieKind.SHAMBLER -> 0.9f
        z.kind == ZombieKind.NECRO_SPAWNER -> 0.85f
        z.kind == ZombieKind.SPITTER -> 0.8f
        z.kind == ZombieKind.STALKER -> 0.75f
        else -> 0.65f // RUNNER — быстрый перехватчик, но легче по массе
    }

    fun skip() {
        skipped = true
        clearLocalParticles()
    }

    fun clearLocalParticles() {
        for (i in droplets.indices) droplets[i].active = false
        for (i in stains.indices) stains[i].active = false
    }

    /**
     * Продвигает сцену строго по игровому времени dt (безопасно при 20/30/60/120 FPS и пропусках кадров).
     * Возвращает однократные звуковые триггеры, сработавшие на этом шаге.
     */
    fun advance(rawDt: Float): List<ZombieFinaleSoundCue> {
        cueOutScratch.clear()
        if (isFinished) return cueOutScratch
        val dt = rawDt.coerceIn(0f, 0.25f)
        if (dt <= 0f) return cueOutScratch
        elapsedSec = (elapsedSec + dt).coerceAtMost(durationSec)
        evaluateAt(elapsedSec)
        collectPhaseCues(elapsedSec, cueOutScratch)
        stepDroplets(dt)
        return cueOutScratch
    }

    /** Мгновенно выставляет состояние сцены для детерминированных визуальных и юнит-тестов. */
    fun seekTo(timeSec: Float): List<ZombieFinaleSoundCue> {
        cueOutScratch.clear()
        val prev = elapsedSec
        elapsedSec = timeSec.coerceIn(0f, durationSec)
        evaluateAt(elapsedSec)
        collectPhaseCues(elapsedSec, cueOutScratch)
        val dt = (elapsedSec - prev).coerceIn(0f, 0.25f)
        if (dt > 0f) stepDroplets(dt)
        return cueOutScratch
    }

    private fun collectPhaseCues(t: Float, out: MutableList<ZombieFinaleSoundCue>) {
        fun fireOnce(bit: Int, threshold: Float, cue: ZombieFinaleSoundCue) {
            if (t >= threshold && (emittedCueMask and bit) == 0) {
                emittedCueMask = emittedCueMask or bit
                out.add(cue)
            }
        }
        fireOnce(CUE_WEAPON_DROP, 0.14f, ZombieFinaleSoundCue.WEAPON_DROP)
        when (mode) {
            ZombieDeathFinaleMode.DUAL_TUG_OF_WAR -> {
                fireOnce(CUE_ARM_TEAR, DUAL_TEAR_TIME_SEC, ZombieFinaleSoundCue.ARM_TEAR)
                fireOnce(CUE_TUG_STRAIN_1, 1.44f, ZombieFinaleSoundCue.TUG_STRAIN)
                fireOnce(CUE_TUG_STRAIN_2, 2.18f, ZombieFinaleSoundCue.TUG_STRAIN)
                fireOnce(CUE_GRIP_SNAP, DUAL_SNAP_TIME_SEC, ZombieFinaleSoundCue.GRIP_SNAP)
                fireOnce(CUE_FEAST_BITE_1, 3.24f, ZombieFinaleSoundCue.FEAST_BITE)
                fireOnce(CUE_FEAST_BITE_2, 3.72f, ZombieFinaleSoundCue.FEAST_BITE)
            }
            ZombieDeathFinaleMode.SOLO_FEAST -> {
                fireOnce(CUE_ARM_TEAR, SOLO_TEAR_TIME_SEC, ZombieFinaleSoundCue.ARM_TEAR)
                fireOnce(CUE_FEAST_BITE_1, 1.62f, ZombieFinaleSoundCue.FEAST_BITE)
                fireOnce(CUE_FEAST_BITE_2, 2.24f, ZombieFinaleSoundCue.FEAST_BITE)
                fireOnce(CUE_FEAST_BITE_3, 2.74f, ZombieFinaleSoundCue.FEAST_BITE)
            }
            ZombieDeathFinaleMode.COLLAPSE_ONLY -> Unit
        }
    }

    private fun emitDropletBurst(maskBit: Int, cx: Float, cy: Float, count: Int, dirAngle: Float, spread: Float, speed: Float) {
        if ((dropletBurstMask and maskBit) != 0) return
        dropletBurstMask = dropletBurstMask or maskBit
        val n = count.coerceAtMost(10)
        for (i in 0 until n) {
            val d = droplets[dropletCursor]
            dropletCursor = (dropletCursor + 1) % droplets.size
            val u = seedFloat(snapshot.eventSeed, (maskBit * 31 + i * 17).toLong())
            val v = seedFloat(snapshot.eventSeed, (maskBit * 53 + i * 29).toLong())
            val a = dirAngle + (u - 0.5f) * spread
            val spd = speed * (0.45f + 0.75f * v)
            d.active = true
            d.x = cx
            d.y = cy
            d.vx = cos(a) * spd
            d.vy = sin(a) * spd
            d.maxLife = 0.28f + 0.24f * v
            d.life = d.maxLife
            d.radius = 2.0f + 2.2f * u
            d.color = if (i % 3 == 0) Color(0xFFDC2626) else Color(0xFF881337)
        }
    }

    private fun stepDroplets(dt: Float) {
        for (i in droplets.indices) {
            val d = droplets[i]
            if (!d.active) continue
            d.life -= dt
            if (d.life <= 0f) {
                d.active = false
            } else {
                d.x += d.vx * dt
                d.y += d.vy * dt
                val drag = (1f - 5.2f * dt).coerceAtLeast(0.25f)
                d.vx *= drag
                d.vy *= drag
            }
        }
        lastParticleT = elapsedSec
    }

    // ==================== Расчёт точных поз на любой момент t ====================

    private fun evaluateAt(t: Float) {
        // 1. Герой: подламываются ноги, заваливается по импульсу, оружие выскальзывает
        val collapseT = easeOutCubic(clamp01(t / 0.45f))
        heroPose.x = lerpF(heroStartX, heroRestX, collapseT)
        heroPose.y = lerpF(heroStartY, heroRestY, collapseT)
        heroPose.angle = lerpAngle(heroStartAngle, heroRestAngle, collapseT)
        heroPose.collapseFrac = collapseT
        heroPose.legBuckle = easeOutCubic(clamp01(t / 0.28f))
        heroPose.missingArmSide = armSide
        heroPose.armDetached = (mode != ZombieDeathFinaleMode.COLLAPSE_ONLY) && t >= tearTimeSec

        val (shX, shY, haX, haY) = computeHeroIntactArmEndpoints(
            heroPose.x, heroPose.y, heroPose.angle, armSide, heroPose.collapseFrac
        )
        heroPose.intactArmShoulderX = shX
        heroPose.intactArmShoulderY = shY
        heroPose.intactArmHandX = haX
        heroPose.intactArmHandY = haY
        heroPose.intactArmMidX = (shX + haX) * 0.5f
        heroPose.intactArmMidY = (shY + haY) * 0.5f
        heroPose.intactArmAngle = atan2(haY - shY, haX - shX)

        // Оружие выскальзывает из рук на 0.08..0.46с
        val wSlide = easeOutCubic(clamp01((t - 0.08f) / 0.38f))
        heroPose.weaponDropped = t >= 0.08f
        heroPose.weaponX = lerpF(weaponStartX, weaponRestX, wSlide)
        heroPose.weaponY = lerpF(weaponStartY, weaponRestY, wSlide)
        heroPose.weaponAngle = lerpAngle(heroStartAngle, weaponRestAngle, wSlide)

        // Пятно под телом героя (появляется мягко по мере падения)
        stains[0].active = true
        stains[0].x = heroRestX
        stains[0].y = heroRestY
        stains[0].radius = 16f + 8f * smoothstep(0.15f, 1.15f, t)
        stains[0].alpha = 0.44f * smoothstep(0.10f, 0.70f, t)
        stains[0].color = Color(0xFF4C0A15)

        // Пятно у места отрыва руки
        if (heroPose.armDetached) {
            stains[1].active = true
            stains[1].x = tearArmX
            stains[1].y = tearArmY
            stains[1].radius = 10f + 5f * smoothstep(tearTimeSec, tearTimeSec + 0.5f, t)
            stains[1].alpha = 0.56f * smoothstep(tearTimeSec, tearTimeSec + 0.18f, t)
            stains[1].color = Color(0xFF6B0F1A)
        } else {
            stains[1].active = false
        }

        // 2. Ветвление по режиму сцены
        when (mode) {
            ZombieDeathFinaleMode.DUAL_TUG_OF_WAR -> evaluateDualTugOfWar(t)
            ZombieDeathFinaleMode.SOLO_FEAST -> evaluateSoloFeast(t)
            ZombieDeathFinaleMode.COLLAPSE_ONLY -> {
                severedArm.active = false
            }
        }

        // 3. Фоновые поедатели (до 3 реальных зомби поблизости, разведённые по ритму)
        evaluateFeeders(t)

        // 4. Плавная камера с приближением и удержанием героя + обоих участников в кадре даже у стены
        updateFinaleCamera(t)
    }

    private fun evaluateDualTugOfWar(t: Float) {
        val a = primaryA ?: return
        val b = primaryB ?: return
        resetActorFrameDefaults(a)
        resetActorFrameDefaults(b)

        val tugAngle = atan2(tugAxisY, tugAxisX)
        val aAngleAtTear = atan2(tearArmY - aGrabSpotY, tearArmX - aGrabSpotX)
        val bPrepAtTear = easeInOutCubic(clamp01((DUAL_TEAR_TIME_SEC - 0.25f) / 0.65f))
        val (bAtTearX, bAtTearY) = resolvePoint(
            lerpF(b.snap.x, bBaseHoldX + tugAxisX * 26f, 0.42f * bPrepAtTear),
            lerpF(b.snap.y, bBaseHoldY + tugAxisY * 26f, 0.42f * bPrepAtTear),
            b.snap.radius
        )
        val bAngleAtTear = lerpAngle(b.snap.angle, atan2(tearArmY - bAtTearY, tearArmX - bAtTearX), bPrepAtTear)

        if (t < DUAL_TEAR_TIME_SEC) {
            // ===== Фаза 1–2а (0.00..0.84с): A продолжает последний удар -> прижимает героя -> хватает предплечье и тянет =====
            severedArm.active = false

            val approachT = easeInOutCubic(clamp01(t / 0.56f))
            a.x = lerpF(a.snap.x, aGrabSpotX, approachT)
            a.y = lerpF(a.snap.y, aGrabSpotY, approachT)
            a.angle = lerpAngle(a.snap.angle, atan2(heroPose.intactArmMidY - a.y, heroPose.intactArmMidX - a.x), easeOutCubic(clamp01(t / 0.45f)))
            a.walkPhase = a.snap.walkPhase + t * 5.2f

            if (t >= 0.48f) {
                val pullFrac = easeInOutCubic(clamp01((t - 0.56f) / (DUAL_TEAR_TIME_SEC - 0.56f)))
                // A откидывается назад корпусом и вытягивает предплечье героя перед отрывом
                a.bodyOffX = -0.26f * pullFrac
                a.torsoTwistDeg = -18f * pullFrac * armSide
                a.stepBrace = -0.75f * pullFrac
                // Правая/левая рука A прижимает корпус героя, другая вцепляется в предплечье
                solveZombieHandToWorld(a, isLeft = (armSide < 0), targetX = heroPose.intactArmMidX, targetY = heroPose.intactArmMidY, isNear = true)
                solveZombieHandToWorld(a, isLeft = (armSide >= 0), targetX = heroPose.x, targetY = heroPose.y, isNear = false)
            } else {
                // Плавный довод из последнего удара без скачка
                val settle = 1f - easeOutCubic(clamp01(t / 0.35f))
                a.bodyOffX = 0.24f * settle
                a.torsoTwistDeg = 12f * settle
            }

            // B сначала настораживается и начинает заход с фланга, поворачивая голову за добычей
            val bPrep = easeInOutCubic(clamp01((t - 0.25f) / 0.65f))
            val bStageX = lerpF(b.snap.x, bBaseHoldX + tugAxisX * 26f, 0.42f * bPrep)
            val bStageY = lerpF(b.snap.y, bBaseHoldY + tugAxisY * 26f, 0.42f * bPrep)
            val (bsx, bsy) = resolvePoint(bStageX, bStageY, b.snap.radius)
            b.x = bsx
            b.y = bsy
            b.angle = lerpAngle(b.snap.angle, atan2(heroPose.intactArmMidY - b.y, heroPose.intactArmMidX - b.x), bPrep)
            b.headYawDeg = 18f * smoothstep(0.45f, 0.84f, t)
            b.walkPhase = b.snap.walkPhase + t * (if (b.snap.kind == ZombieKind.RUNNER) 9.5f else 5.0f)
            return
        }

        // ===== Рука оторвана! Единый визуальный объект в мире (t >= 0.84с) =====
        severedArm.active = true
        severedArm.side = armSide
        emitDropletBurst(1 shl 0, tearArmX, tearArmY, 9, tugAngle + PI.toFloat(), 1.9f, 125f)

        if (t < DUAL_RIVAL_GRAB_SEC) {
            // ===== Фаза 2б (0.84..1.28с): A отшагивает с добычей, B бросается наперерез и цепляется за светлую перчатку =====
            val stepBackT = easeOutCubic(clamp01((t - DUAL_TEAR_TIME_SEC) / (DUAL_RIVAL_GRAB_SEC - DUAL_TEAR_TIME_SEC)))
            val recoilPop = sin(stepBackT * PI.toFloat()) * 6f

            // Рука стартует ТОЧНО в (tearArmX, tearArmY, tearArmAngle) — нулевой скачок!
            val armShiftA = -tugSpanA * 0.42f * stepBackT - recoilPop * 0.4f
            val perpX = -tugAxisY
            val perpY = tugAxisX
            val swayEnd = sin(DUAL_RIVAL_GRAB_SEC * 7.2f) * 2.4f * stepBackT
            val curArmX = lerpF(tearArmX, tugCenterX + tugAxisX * armShiftA + perpX * swayEnd, stepBackT)
            val curArmY = lerpF(tearArmY, tugCenterY + tugAxisY * armShiftA + perpY * swayEnd, stepBackT)
            val curArmAngle = lerpAngle(tearArmAngle, tugAngle, stepBackT)
            setSeveredArmTransform(curArmX, curArmY, curArmAngle, tension = 0.25f)

            // A отшагивает назад с добычей и держит её обеими руками / ближним хватом
            val aStepBackLean = -0.22f * sin(stepBackT * PI.toFloat())
            val axRaw = lerpF(aGrabSpotX, aBaseHoldX + tugAxisX * (armShiftA * 0.88f) + perpX * (swayEnd * 0.4f), stepBackT)
            val ayRaw = lerpF(aGrabSpotY, aBaseHoldY + tugAxisY * (armShiftA * 0.88f) + perpY * (swayEnd * 0.4f), stepBackT)
            val (ax, ay) = clampActorToGrip(axRaw, ayRaw, a.snap.radius, aStepBackLean, severedArm.gripAX, severedArm.gripAY)
            a.x = ax
            a.y = ay
            a.angle = lerpAngle(aAngleAtTear, atan2(severedArm.gripAY - a.y, severedArm.gripAX - a.x), stepBackT)
            a.bodyOffX = aStepBackLean
            a.stepBrace = -0.65f * stepBackT
            a.holdingArm = true
            a.grabbingGripIndex = 0
            a.walkPhase = a.snap.walkPhase + t * 6.5f
            solveDualGripHandsForActor(a, severedArm.gripAX, severedArm.gripAY, dualHands = (a.snap.kind != ZombieKind.RIOT_SHIELD), nearTop = true)

            // B бросается наперерез (Бегун/Сталкер по кривой быстрее!) к концу с перчаткой gripB
            val bSwift = if (b.snap.kind == ZombieKind.RUNNER || b.snap.kind == ZombieKind.STALKER) 1.18f else 1.0f
            val lungeT = easeOutCubic(clamp01(((t - DUAL_TEAR_TIME_SEC) / (DUAL_RIVAL_GRAB_SEC - DUAL_TEAR_TIME_SEC)) * bSwift))
            val curveOff = if (b.snap.kind == ZombieKind.RUNNER) sin(lungeT * PI.toFloat()) * 16f else 0f
            val bTargetX = bBaseHoldX + tugAxisX * (-tugSpanA * 0.42f * 0.88f) + perpX * (swayEnd * 0.4f)
            val bTargetY = bBaseHoldY + tugAxisY * (-tugSpanA * 0.42f * 0.88f) + perpY * (swayEnd * 0.4f)
            val bxRaw = lerpF(bAtTearX, bTargetX, lungeT) + perpX * curveOff
            val byRaw = lerpF(bAtTearY, bTargetY, lungeT) + perpY * curveOff
            val (bx, by) = if (lungeT >= 0.92f) {
                clampActorToGrip(bxRaw, byRaw, b.snap.radius, 0f, severedArm.gripBX, severedArm.gripBY)
            } else {
                resolvePoint(bxRaw, byRaw, b.snap.radius)
            }
            b.x = bx
            b.y = by
            b.angle = lerpAngle(bAngleAtTear, atan2(severedArm.gripBY - b.y, severedArm.gripBX - b.x), lungeT)
            b.bodyOffX = 0.24f * sin(lungeT * PI.toFloat())
            b.headOffX = 0.24f
            b.crouchScale = if (b.snap.kind == ZombieKind.RUNNER) 0.90f else 1f
            b.walkPhase = b.snap.walkPhase + t * (if (b.snap.kind == ZombieKind.RUNNER) 13f else 7.8f)

            if (lungeT >= 0.72f) {
                val grabBlend = (lungeT - 0.72f) / 0.28f
                val gx = lerpF(b.x + cos(b.angle) * b.snap.radius * 1.1f, severedArm.gripBX, grabBlend)
                val gy = lerpF(b.y + sin(b.angle) * b.snap.radius * 1.1f, severedArm.gripBY, grabBlend)
                b.holdingArm = grabBlend >= 0.92f
                b.grabbingGripIndex = 1
                solveDualGripHandsForActor(b, gx, gy, dualHands = (b.snap.kind != ZombieKind.RIOT_SHIELD), nearTop = true)
            }
            return
        }

        if (t < DUAL_SNAP_TIME_SEC) {
            // ===== Фаза 3 (1.28..2.92с): Асимметричное перетягивание (рывок A -> равновесие -> встречный рывок B -> перехват -> срыв) =====
            // Сдвиг руки вдоль оси tugAxis: отрицательный = к A, положительный = к B
            val armShift: Float
            val tension: Float
            val armTiltDeg: Float
            var aLean: Float
            var bLean: Float
            var aTwist: Float
            var bTwist: Float
            var aStep: Float
            var bStep: Float
            var shieldShoveB = 0f
            var shieldShoveA = 0f

            when {
                t < 1.88f -> {
                    // Рывок 1: A упирается и почти уносит руку к себе, B скользит следом!
                    val u = easeInOutCubic(clamp01((t - DUAL_RIVAL_GRAB_SEC) / (1.88f - DUAL_RIVAL_GRAB_SEC)))
                    armShift = lerpF(-tugSpanA * 0.42f, -tugSpanA * 0.92f, u)
                    tension = 0.48f + 0.34f * u
                    armTiltDeg = -9f * u
                    aLean = -0.30f * u
                    bLean = 0.24f * u // B вытягивается вперёд за рукой
                    aTwist = -19f * u
                    bTwist = 12f * u
                    aStep = -0.90f * u
                    bStep = 0.55f * u
                }
                t < 2.08f -> {
                    // Короткая точка равновесия с разведённым по фазе дрожанием плеч (не зеркально!)
                    val u = clamp01((t - 1.88f) / 0.20f)
                    val tremor = sin(t * 48f) * 1.9f
                    armShift = lerpF(-tugSpanA * 0.92f, -tugSpanA * 0.72f, u) + tremor
                    tension = 0.86f
                    armTiltDeg = -7f + sin(t * 41f) * 3.5f
                    aLean = -0.26f + sin(t * 36f) * 0.04f
                    bLean = lerpF(0.24f, -0.14f, u) + cos(t * 42f) * 0.04f // B упирает ногу раньше A
                    aTwist = -15f
                    bTwist = lerpF(12f, -14f, u)
                    aStep = -0.80f
                    bStep = lerpF(0.55f, -0.75f, u)
                }
                t < 2.62f -> {
                    // Встречный рывок 2: B резко перетягивает добычу на свою сторону! A перехватывает хват!
                    val u = easeInOutCubic(clamp01((t - 2.08f) / (2.62f - 2.08f)))
                    armShift = lerpF(-tugSpanA * 0.72f, tugSpanB * 0.90f, u)
                    tension = 0.72f + 0.24f * sin(u * PI.toFloat())
                    armTiltDeg = lerpF(-7f, 11f, u)
                    bLean = lerpF(-0.14f, -0.34f, u)
                    aLean = lerpF(-0.26f, 0.26f, u)
                    bTwist = lerpF(-14f, 22f, u)
                    // A в середине делает асимметричный перехват плечом
                    val reGrip = sin(clamp01((u - 0.35f) / 0.45f) * PI.toFloat())
                    aTwist = lerpF(-15f, 14f, u) - 12f * reGrip
                    bStep = -0.95f * u
                    aStep = lerpF(-0.80f, 0.62f, u)
                    if (b.snap.kind == ZombieKind.RIOT_SHIELD) shieldShoveB = 0.42f * sin(u * PI.toFloat())
                }
                else -> {
                    // Финальное напряжение и решающий рывок победителя прямо перед срывом хвата!
                    val u = easeInOutCubic(clamp01((t - 2.62f) / (DUAL_SNAP_TIME_SEC - 2.62f)))
                    val tremor = sin(t * 58f) * 2.2f * (1f - u)
                    if (winnerIndex == 0) {
                        // A совершает яростный контр-рывок и вырывает руку!
                        armShift = lerpF(tugSpanB * 0.90f, -tugSpanA * 0.95f, u) + tremor
                        armTiltDeg = lerpF(11f, -13f, u)
                        aLean = lerpF(0.26f, -0.38f, u)
                        bLean = lerpF(-0.34f, 0.32f, u)
                        aTwist = lerpF(14f, -24f, u)
                        bTwist = lerpF(22f, 8f, u)
                        aStep = lerpF(0.62f, -1.0f, u)
                        bStep = lerpF(-0.95f, 0.72f, u)
                        if (a.snap.kind == ZombieKind.RIOT_SHIELD) shieldShoveA = 0.46f * u
                    } else {
                        // B дожимает весом и вырывает руку из когтей A!
                        armShift = lerpF(tugSpanB * 0.90f, tugSpanB * 1.12f, u) + tremor
                        armTiltDeg = lerpF(11f, 15f, u)
                        bLean = lerpF(-0.34f, -0.40f, u)
                        aLean = lerpF(0.26f, 0.34f, u)
                        bTwist = lerpF(22f, 26f, u)
                        aTwist = lerpF(14f, -6f, u)
                        bStep = -1.0f
                        aStep = lerpF(0.62f, 0.85f, u)
                        if (b.snap.kind == ZombieKind.RIOT_SHIELD) shieldShoveB = 0.46f * u
                    }
                    tension = 0.88f + 0.12f * u
                }
            }

            // Лёгкое боковое раскачивание середины руки (живое натяжение)
            val perpX = -tugAxisY
            val perpY = tugAxisX
            val swayPerp = sin(t * 7.2f) * 2.4f
            val curArmX = tugCenterX + tugAxisX * armShift + perpX * swayPerp
            val curArmY = tugCenterY + tugAxisY * armShift + perpY * swayPerp
            val curArmAngle = tugAngle + armTiltDeg * (PI.toFloat() / 180f)
            setSeveredArmTransform(curArmX, curArmY, curArmAngle, tension)

            // Позиции тел жёстко согласованы с досягаемостью рук — никаких резиновых рук и отрывов!
            val aDesiredX = aBaseHoldX + tugAxisX * (armShift * 0.88f) + perpX * (swayPerp * 0.4f)
            val aDesiredY = aBaseHoldY + tugAxisY * (armShift * 0.88f) + perpY * (swayPerp * 0.4f)
            val (ax, ay) = clampActorToGrip(aDesiredX, aDesiredY, a.snap.radius, aLean, severedArm.gripAX, severedArm.gripAY)
            a.x = ax
            a.y = ay
            a.angle = atan2(severedArm.gripAY - a.y, severedArm.gripAX - a.x)
            a.bodyOffX = aLean
            a.torsoTwistDeg = aTwist
            a.stepBrace = aStep
            a.shieldOffX = shieldShoveA
            a.holdingArm = true
            a.grabbingGripIndex = 0
            a.walkPhase = a.snap.walkPhase + t * 4.4f + 0.7f
            solveDualGripHandsForActor(a, severedArm.gripAX, severedArm.gripAY, dualHands = (a.snap.kind != ZombieKind.RIOT_SHIELD), nearTop = true)

            val bDesiredX = bBaseHoldX + tugAxisX * (armShift * 0.88f) + perpX * (swayPerp * 0.4f)
            val bDesiredY = bBaseHoldY + tugAxisY * (armShift * 0.88f) + perpY * (swayPerp * 0.4f)
            val (bx, by) = clampActorToGrip(bDesiredX, bDesiredY, b.snap.radius, bLean, severedArm.gripBX, severedArm.gripBY)
            b.x = bx
            b.y = by
            b.angle = atan2(severedArm.gripBY - b.y, severedArm.gripBX - b.x)
            b.bodyOffX = bLean
            b.torsoTwistDeg = bTwist
            b.stepBrace = bStep
            b.shieldOffX = shieldShoveB
            b.holdingArm = true
            b.grabbingGripIndex = 1
            b.walkPhase = b.snap.walkPhase + t * 5.1f
            solveDualGripHandsForActor(b, severedArm.gripBX, severedArm.gripBY, dualHands = (b.snap.kind != ZombieKind.RIOT_SHIELD), nearTop = true)
            return
        }

        // ===== Фаза 4 (2.92..4.35с): Срыв хвата -> проигравший отшатывается и тянется, победитель отворачивается, прикрывает и кусает! =====
        val winner = if (winnerIndex == 0) a else b
        val loser = if (winnerIndex == 0) b else a
        val winSign = if (winnerIndex == 0) -1f else 1f // -1 вдоль -tugAxis (A), +1 вдоль +tugAxis (B)
        val snapShift = if (winnerIndex == 0) -tugSpanA * 0.95f else tugSpanB * 1.12f
        val snapPerpX = -tugAxisY
        val snapPerpY = tugAxisX
        val snapSway = sin(DUAL_SNAP_TIME_SEC * 7.2f) * 2.4f
        val snapArmX = tugCenterX + tugAxisX * snapShift + snapPerpX * snapSway
        val snapArmY = tugCenterY + tugAxisY * snapShift + snapPerpY * snapSway
        val snapArmAngle = tugAngle + (if (winnerIndex == 0) -13f else 15f) * (PI.toFloat() / 180f)
        emitDropletBurst(1 shl 1, snapArmX, snapArmY, 8, tugAngle + (if (winSign > 0f) 0f else PI.toFloat()), 1.4f, 145f)

        val postT = clamp01((t - DUAL_SNAP_TIME_SEC) / (durationSec - DUAL_SNAP_TIME_SEC))
        val recoilT = easeOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC) / 0.44f))
        val turnT = easeInOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC - 0.14f) / 0.50f))
        val bitePhase = (t - (DUAL_SNAP_TIME_SEC + 0.30f)).coerceAtLeast(0f)

        // Победитель: отшатывается с рукой, разворачивается на ~72° чтобы прикрыть добычу корпусом, и делает укусы
        val winBaseX = if (winnerIndex == 0) aBaseHoldX else bBaseHoldX
        val winBaseY = if (winnerIndex == 0) aBaseHoldY else bBaseHoldY
        val winStartX = winBaseX + tugAxisX * (snapShift * 0.88f)
        val winStartY = winBaseY + tugAxisY * (snapShift * 0.88f)
        val winStaggerX = winStartX + tugAxisX * winSign * 14f * recoilT
        val winStaggerY = winStartY + tugAxisY * winSign * 14f * recoilT
        val (wx, wy) = resolvePoint(winStaggerX, winStaggerY, winner.snap.radius)
        winner.x = wx
        winner.y = wy

        val winFaceStart = if (winnerIndex == 0) tugAngle else tugAngle + PI.toFloat()
        val guardTurnDir = if (seedFloat(snapshot.eventSeed, 71L) < 0.5f) 1f else -1f
        val winGuardAngle = winFaceStart + guardTurnDir * 1.28f // ~73° — корпус прикрывает руку от проигравшего!
        winner.angle = lerpAngle(winFaceStart, winGuardAngle, turnT)

        // Ритмичные укусы головой и плечами (2–3 коротких рывка челюстями)
        val biteWave = if (bitePhase > 0f) abs(sin(bitePhase * 6.4f)) else 0f
        val biteSnap = biteWave * biteWave
        winner.bodyOffX = -0.18f * (1f - turnT) + 0.14f * biteSnap
        winner.headOffX = 0.18f + 0.24f * biteSnap
        winner.jawOpen = biteSnap
        winner.torsoTwistDeg = -10f * guardTurnDir * turnT + 8f * sin(bitePhase * 6.4f)
        winner.stepBrace = -0.55f * (1f - turnT * 0.5f)
        winner.holdingArm = true
        winner.grabbingGripIndex = 2
        winner.walkPhase = winner.snap.walkPhase + t * 3.0f

        // Рука плавно подтягивается от точки срыва прямо к пасти победителя (без скачка!)
        val mouthDist = winner.snap.radius * 1.24f
        val heldArmX = winner.x + cos(winner.angle) * mouthDist
        val heldArmY = winner.y + sin(winner.angle) * mouthDist
        val heldArmAngle = winner.angle + PI.toFloat() * 0.5f * guardTurnDir
        val curArmX = lerpF(snapArmX, heldArmX, easeInOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC) / 0.42f)))
        val curArmY = lerpF(snapArmY, heldArmY, easeInOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC) / 0.42f)))
        val curArmAngle = lerpAngle(snapArmAngle, heldArmAngle, easeInOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC) / 0.45f)))
        setSeveredArmTransform(curArmX, curArmY, curArmAngle, tension = 0.15f)

        // Обе руки победителя держат оба края добычи без перекрещивания локтей (по левой/правой стороне взгляда!)
        solveWinnerCradleHands(winner, severedArm.gripAX, severedArm.gripAY, severedArm.gripBX, severedArm.gripBY)

        // Пятно крови под победителем во время поедания
        if (bitePhase > 0.15f) {
            stains[2].active = true
            stains[2].x = heldArmX
            stains[2].y = heldArmY
            stains[2].radius = 8f + 5f * clamp01(bitePhase / 0.8f)
            stains[2].alpha = 0.46f * clamp01(bitePhase / 0.4f)
            stains[2].color = Color(0xFF6B0F1A)
        }

        // Проигравший: по инерции отшатывается назад, затем тянется когтями вслед к добыче!
        val loseBaseX = if (winnerIndex == 0) bBaseHoldX else aBaseHoldX
        val loseBaseY = if (winnerIndex == 0) bBaseHoldY else aBaseHoldY
        val loseStartX = loseBaseX + tugAxisX * (snapShift * 0.88f)
        val loseStartY = loseBaseY + tugAxisY * (snapShift * 0.88f)
        val loseSign = -winSign
        val staggerBack = easeOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC) / 0.36f))
        val reachBack = easeInOutCubic(clamp01((t - DUAL_SNAP_TIME_SEC - 0.36f) / 0.62f))
        val loseDisp = 24f * staggerBack - 10f * reachBack
        val (lx, ly) = resolvePoint(loseStartX + tugAxisX * loseSign * loseDisp, loseStartY + tugAxisY * loseSign * loseDisp, loser.snap.radius)
        loser.x = lx
        loser.y = ly
        loser.angle = atan2(curArmY - loser.y, curArmX - loser.x)
        loser.bodyOffX = -0.34f * staggerBack * (1f - reachBack) + 0.22f * reachBack
        loser.torsoTwistDeg = 18f * (1f - reachBack) * loseSign
        loser.stepBrace = -0.95f * staggerBack * (1f - reachBack) + 0.55f * reachBack
        loser.holdingArm = false
        loser.grabbingGripIndex = -1
        loser.walkPhase = loser.snap.walkPhase + t * 5.2f

        // Тянется свободной рукой вслед за унесённой рукой (в пределах естественной досягаемости!)
        if (reachBack > 0.08f) {
            val maxReachTarget = loser.snap.radius * 1.45f
            val dirToArmX = curArmX - loser.x
            val dirToArmY = curArmY - loser.y
            val distToArm = hypot(dirToArmX, dirToArmY).coerceAtLeast(1f)
            val reachDist = min(distToArm * 0.82f, maxReachTarget)
            val rx = loser.x + (dirToArmX / distToArm) * reachDist
            val ry = loser.y + (dirToArmY / distToArm) * reachDist
            solveZombieHandToWorld(loser, isLeft = (winnerIndex != 0), targetX = rx, targetY = ry, isNear = true)
        }
        // Подавление неиспользуемой переменной postT
        if (postT > 0.999f) {
            winner.jawOpen *= 0.85f
        }
    }

    private fun evaluateSoloFeast(t: Float) {
        val a = primaryA ?: return
        resetActorFrameDefaults(a)

        if (t < SOLO_TEAR_TIME_SEC) {
            severedArm.active = false
            val approachT = easeInOutCubic(clamp01(t / 0.56f))
            a.x = lerpF(a.snap.x, aGrabSpotX, approachT)
            a.y = lerpF(a.snap.y, aGrabSpotY, approachT)
            a.angle = lerpAngle(a.snap.angle, atan2(heroPose.intactArmMidY - a.y, heroPose.intactArmMidX - a.x), easeOutCubic(clamp01(t / 0.45f)))
            a.walkPhase = a.snap.walkPhase + t * 5.2f

            if (t >= 0.48f) {
                val pullFrac = easeInOutCubic(clamp01((t - 0.56f) / (SOLO_TEAR_TIME_SEC - 0.56f)))
                a.bodyOffX = -0.26f * pullFrac
                a.torsoTwistDeg = -16f * pullFrac * armSide
                a.stepBrace = -0.75f * pullFrac
                solveZombieHandToWorld(a, isLeft = (armSide < 0), targetX = heroPose.intactArmMidX, targetY = heroPose.intactArmMidY, isNear = true)
                solveZombieHandToWorld(a, isLeft = (armSide >= 0), targetX = heroPose.x, targetY = heroPose.y, isNear = false)
            }
            return
        }

        // Одиночный отрыв и поедание без спора
        severedArm.active = true
        severedArm.side = armSide
        val pullBackAngle = atan2(aGrabSpotY - tearArmY, aGrabSpotX - tearArmX)
        emitDropletBurst(1 shl 0, tearArmX, tearArmY, 8, pullBackAngle, 1.7f, 118f)

        val stepT = easeOutCubic(clamp01((t - SOLO_TEAR_TIME_SEC) / 0.48f))
        val turnT = easeInOutCubic(clamp01((t - SOLO_TEAR_TIME_SEC - 0.25f) / 0.52f))
        val bitePhase = (t - (SOLO_TEAR_TIME_SEC + 0.50f)).coerceAtLeast(0f)

        val (ax, ay) = resolvePoint(
            aGrabSpotX + cos(pullBackAngle) * 18f * stepT,
            aGrabSpotY + sin(pullBackAngle) * 18f * stepT,
            a.snap.radius
        )
        a.x = ax
        a.y = ay
        val lookHero = atan2(tearArmY - a.y, tearArmX - a.x)
        a.angle = lerpAngle(lookHero, lookHero + 0.65f * armSide, turnT)

        val biteWave = if (bitePhase > 0f) abs(sin(bitePhase * 6.2f)) else 0f
        val biteSnap = biteWave * biteWave
        a.bodyOffX = -0.20f * (1f - turnT) + 0.14f * biteSnap
        a.headOffX = 0.16f + 0.24f * biteSnap
        a.jawOpen = biteSnap
        a.holdingArm = true
        a.grabbingGripIndex = 2
        a.walkPhase = a.snap.walkPhase + t * 3.0f

        val mouthDist = a.snap.radius * 1.22f
        val targetArmX = a.x + cos(a.angle) * mouthDist
        val targetArmY = a.y + sin(a.angle) * mouthDist
        val targetArmAng = a.angle + PI.toFloat() * 0.5f * armSide
        val armMoveT = easeInOutCubic(clamp01((t - SOLO_TEAR_TIME_SEC) / 0.46f))
        setSeveredArmTransform(
            lerpF(tearArmX, targetArmX, armMoveT),
            lerpF(tearArmY, targetArmY, armMoveT),
            lerpAngle(tearArmAngle, targetArmAng, armMoveT),
            tension = 0.15f
        )
        solveWinnerCradleHands(a, severedArm.gripAX, severedArm.gripAY, severedArm.gripBX, severedArm.gripBY)
    }

    private fun evaluateFeeders(t: Float) {
        for (i in feeders.indices) {
            val f = feeders[i]
            resetActorFrameDefaults(f)
            val startDelay = 0.52f + i * 0.24f
            val travelDur = 0.85f + i * 0.14f
            val moveT = easeInOutCubic(clamp01((t - startDelay) / travelDur))

            val tx = feederTargetsX[i]
            val ty = feederTargetsY[i]
            // Лёгкое расталкивание соседей по разведённым фазам
            val jostlePhase = t * (3.8f + i * 0.9f) + i * 2.1f
            val arrived = smoothstep(0.82f, 1.0f, moveT)
            val perpX = -sin(feederAngles[i])
            val perpY = cos(feederAngles[i])
            val jostle = sin(jostlePhase) * 2.6f * arrived

            val (fx, fy) = resolvePoint(
                lerpF(f.snap.x, tx, moveT) + perpX * jostle,
                lerpF(f.snap.y, ty, moveT) + perpY * jostle,
                f.snap.radius
            )
            f.x = fx
            f.y = fy
            f.angle = lerpAngle(f.snap.angle, feederAngles[i], clamp01(moveT * 1.25f))
            f.walkPhase = f.snap.walkPhase + t * (if (arrived < 0.9f) 6.2f else 2.2f)

            if (arrived > 0.05f) {
                val chew = abs(sin(t * (5.2f + i * 1.3f) + i * 1.7f))
                val chewPeak = chew * chew * arrived
                f.bodyOffX = 0.16f * chewPeak
                f.headOffX = 0.16f + 0.22f * chewPeak
                f.torsoTwistDeg = sin(jostlePhase) * 11f * arrived
                f.jawOpen = chewPeak
                // Руки склоняются к корпусу/ногам павшего
                val bodyOff = (i - 1) * 7f
                val reachX = heroPose.x + cos(heroPose.angle) * bodyOff
                val reachY = heroPose.y + sin(heroPose.angle) * bodyOff
                solveZombieHandToWorld(f, isLeft = true, targetX = reachX + perpX * 5f, targetY = reachY + perpY * 5f, isNear = false)
                solveZombieHandToWorld(f, isLeft = false, targetX = reachX - perpX * 5f, targetY = reachY - perpY * 5f, isNear = false)
            }
        }
    }

    private fun updateFinaleCamera(t: Float) {
        val initCam = snapshot.initialCamera
        // Плавное приближение (1.0 -> ~1.68x для дуэли, ~1.56x для соло, ~1.26x для одиночного падения)
        val maxZoom = when (mode) {
            ZombieDeathFinaleMode.DUAL_TUG_OF_WAR -> 1.68f
            ZombieDeathFinaleMode.SOLO_FEAST -> 1.56f
            ZombieDeathFinaleMode.COLLAPSE_ONLY -> 1.26f
        }
        val zoomT = easeOutCubic(clamp01(t / 1.35f))
        var zoom = lerpF(1.0f, maxZoom, zoomT)

        // Собираем ограничивающую рамку важных объектов (герой + оба основных участника + рука)
        var minX = heroPose.x - 36f
        var maxX = heroPose.x + 36f
        var minY = heroPose.y - 36f
        var maxY = heroPose.y + 36f
        if (severedArm.active) {
            minX = min(minX, severedArm.x - 28f)
            maxX = max(maxX, severedArm.x + 28f)
            minY = min(minY, severedArm.y - 28f)
            maxY = max(maxY, severedArm.y + 28f)
        }
        primaryA?.let { a ->
            val pad = a.snap.radius + 32f
            minX = min(minX, a.x - pad)
            maxX = max(maxX, a.x + pad)
            minY = min(minY, a.y - pad)
            maxY = max(maxY, a.y + pad)
        }
        primaryB?.let { b ->
            val pad = b.snap.radius + 32f
            minX = min(minX, b.x - pad)
            maxX = max(maxX, b.x + pad)
            minY = min(minY, b.y - pad)
            maxY = max(maxY, b.y + pad)
        }

        // Гарантируем, что вся группа помещается в зуммированном кадре с полями даже у стены!
        val neededW = (maxX - minX) * 1.28f
        val neededH = (maxY - minY) * 1.28f
        val maxAllowedZoomW = if (neededW > 1f) initCam.width / neededW else maxZoom
        val maxAllowedZoomH = if (neededH > 1f) initCam.height / neededH else maxZoom
        zoom = min(zoom, min(maxAllowedZoomW, maxAllowedZoomH).coerceIn(1.0f, maxZoom))

        val curW = (initCam.width / zoom).coerceIn(280f, ZombieShooterEngine.WORLD_W)
        val curH = (initCam.height / zoom).coerceIn(220f, ZombieShooterEngine.WORLD_H)

        val focusX = (minX + maxX) * 0.5f
        val focusY = (minY + maxY) * 0.5f
        val initCenterX = initCam.left + initCam.width * 0.5f
        val initCenterY = initCam.top + initCam.height * 0.5f
        val camCenterX = lerpF(initCenterX, focusX, zoomT)
        val camCenterY = lerpF(initCenterY, focusY, zoomT)

        val left = (camCenterX - curW * 0.5f).coerceIn(0f, max(0f, ZombieShooterEngine.WORLD_W - curW))
        val top = (camCenterY - curH * 0.5f).coerceIn(0f, max(0f, ZombieShooterEngine.WORLD_H - curH))
        cameraRect = ZombieShooterEngine.CameraRect(left = left, top = top, width = curW, height = curH)
    }

    // ==================== Вспомогательные функции кинематики и геометрии ====================

    private fun resetActorFrameDefaults(actor: FinaleActorState) {
        actor.bodyOffX = 0f
        actor.bodyOffY = 0f
        actor.torsoTwistDeg = 0f
        actor.headOffX = 0.14f
        actor.headOffY = 0f
        actor.headYawDeg = 0f
        actor.shieldOffX = 0f
        actor.jawOpen = 0f
        actor.crouchScale = 1f
        actor.stepBrace = 0f
        actor.holdingArm = false
        actor.grabbingGripIndex = -1
        actor.leftArmIk.active = false
        actor.rightArmIk.active = false
    }

    private fun setSeveredArmTransform(x: Float, y: Float, angle: Float, tension: Float) {
        severedArm.x = x
        severedArm.y = y
        severedArm.angle = angle
        severedArm.tensionFrac = tension
        val c = cos(angle)
        val s = sin(angle)
        severedArm.gripAX = x + c * GRIP_A_LOCAL_X
        severedArm.gripAY = y + s * GRIP_A_LOCAL_X
        severedArm.gripBX = x + c * GRIP_B_LOCAL_X
        severedArm.gripBY = y + s * GRIP_B_LOCAL_X
    }

    private fun clampActorToGrip(
        desiredX: Float,
        desiredY: Float,
        radius: Float,
        bodyOffX: Float,
        gripX: Float,
        gripY: Float
    ): Pair<Float, Float> {
        val totalArmLen = radius * (1.00f + 1.02f)
        // Учитываем отклон корпуса назад (bodyOffX < 0), чтобы плечо оставалось в пределах 94% досягаемости IK
        val maxBodyDist = (totalArmLen * 0.94f + bodyOffX * radius).coerceAtLeast(radius * 0.95f)
        val minBodyDist = radius * 1.06f
        val dx = desiredX - gripX
        val dy = desiredY - gripY
        val d = hypot(dx, dy)
        val clampedX: Float
        val clampedY: Float
        if (d > maxBodyDist && d > 0.001f) {
            clampedX = gripX + (dx / d) * maxBodyDist
            clampedY = gripY + (dy / d) * maxBodyDist
        } else if (d < minBodyDist && d > 0.001f) {
            clampedX = gripX + (dx / d) * minBodyDist
            clampedY = gripY + (dy / d) * minBodyDist
        } else {
            clampedX = desiredX
            clampedY = desiredY
        }
        return resolvePoint(clampedX, clampedY, radius)
    }

    private fun solveDualGripHandsForActor(
        actor: FinaleActorState,
        gripX: Float,
        gripY: Float,
        dualHands: Boolean,
        nearTop: Boolean
    ) {
        val perpX = -sin(actor.angle) * 2.6f
        val perpY = cos(actor.angle) * 2.6f
        if (dualHands) {
            solveZombieHandToWorld(actor, isLeft = true, targetX = gripX - perpX, targetY = gripY - perpY, isNear = nearTop)
            solveZombieHandToWorld(actor, isLeft = false, targetX = gripX + perpX, targetY = gripY + perpY, isNear = nearTop)
        } else {
            // Щитоносец держит щит ведущей стороной, а свободной рукой вцепляется в добычу!
            solveZombieHandToWorld(actor, isLeft = false, targetX = gripX, targetY = gripY, isNear = nearTop)
        }
    }

    private fun solveWinnerCradleHands(
        actor: FinaleActorState,
        gripAX: Float,
        gripAY: Float,
        gripBX: Float,
        gripBY: Float
    ) {
        // Определяем, какой конец руки находится слева от взгляда победителя, чтобы руки никогда не перекрещивались!
        val fx = cos(actor.angle)
        val fy = sin(actor.angle)
        val crossA = fx * (gripAY - actor.y) - fy * (gripAX - actor.x)
        val crossB = fx * (gripBY - actor.y) - fy * (gripBX - actor.x)
        if (crossA <= crossB) {
            solveZombieHandToWorld(actor, isLeft = true, targetX = gripAX, targetY = gripAY, isNear = true)
            solveZombieHandToWorld(actor, isLeft = false, targetX = gripBX, targetY = gripBY, isNear = true)
        } else {
            solveZombieHandToWorld(actor, isLeft = true, targetX = gripBX, targetY = gripBY, isNear = true)
            solveZombieHandToWorld(actor, isLeft = false, targetX = gripAX, targetY = gripAY, isNear = true)
        }
    }

    private fun solveZombieHandToWorld(
        actor: FinaleActorState,
        isLeft: Boolean,
        targetX: Float,
        targetY: Float,
        isNear: Boolean
    ) {
        val r = actor.snap.radius
        val side = if (isLeft) -1f else 1f
        val c = cos(actor.angle)
        val s = sin(actor.angle)
        // Плечо в мировых координатах с учётом смещения и скручивания корпуса
        val twistRad = actor.torsoTwistDeg * (PI.toFloat() / 180f)
        val localShX = actor.bodyOffX * r + (0.08f * cos(twistRad) - (side * 0.68f) * sin(twistRad)) * r
        val localShY = actor.bodyOffY * r + (0.08f * sin(twistRad) + (side * 0.68f) * cos(twistRad)) * r
        val shX = actor.x + localShX * c - localShY * s
        val shY = actor.y + localShX * s + localShY * c

        val l1 = r * 1.00f
        val l2 = r * 1.02f
        val out = if (isLeft) actor.leftArmIk else actor.rightArmIk
        solveTwoBoneIk2D(shX, shY, targetX, targetY, l1, l2, side, out)
        out.isNearLayer = isNear
    }

    internal data class ArmEndpoints(val shX: Float, val shY: Float, val haX: Float, val haY: Float)

    private fun computeHeroIntactArmEndpoints(
        hx: Float,
        hy: Float,
        hAngle: Float,
        side: Int,
        collapse: Float
    ): ArmEndpoints {
        val r = ZombieShooterEngine.PLAYER_RADIUS
        val sSign = side.toFloat()
        val c = cos(hAngle)
        val s = sin(hAngle)
        // В положении стоя (collapse=0) рука вытянута к оружию; при падении (collapse=1) раскидывается в сторону отрыва!
        val shLocalX = 0.08f * r
        val shLocalY = sSign * 0.60f * r
        val haLocalX = lerpF(0.95f * r, 0.56f * r, collapse)
        val haLocalY = lerpF(sSign * 0.14f * r, sSign * 1.98f * r, collapse)

        val shX = hx + shLocalX * c - shLocalY * s
        val shY = hy + shLocalX * s + shLocalY * c
        val haX = hx + haLocalX * c - haLocalY * s
        val haY = hy + haLocalX * s + haLocalY * c
        return ArmEndpoints(shX, shY, haX, haY)
    }

    private fun resolvePoint(cx: Float, cy: Float, radius: Float): Pair<Float, Float> {
        var rx = cx.coerceIn(radius + 8f, ZombieShooterEngine.WORLD_W - radius - 8f)
        var ry = cy.coerceIn(radius + 8f, ZombieShooterEngine.WORLD_H - radius - 8f)
        for (i in obstacles.indices) {
            val obs = obstacles[i]
            val closestX = rx.coerceIn(obs.x, obs.x + obs.w)
            val closestY = ry.coerceIn(obs.y, obs.y + obs.h)
            val dx = rx - closestX
            val dy = ry - closestY
            val distSq = dx * dx + dy * dy
            if (distSq < radius * radius) {
                if (distSq > 0.0001f) {
                    val dist = sqrt(distSq)
                    val push = radius - dist
                    rx += (dx / dist) * push
                    ry += (dy / dist) * push
                } else {
                    val toLeft = abs(rx - obs.x)
                    val toRight = abs(obs.x + obs.w - rx)
                    val toTop = abs(ry - obs.y)
                    val toBottom = abs(obs.y + obs.h - ry)
                    val minSide = min(min(toLeft, toRight), min(toTop, toBottom))
                    when (minSide) {
                        toLeft -> rx = obs.x - radius
                        toRight -> rx = obs.x + obs.w + radius
                        toTop -> ry = obs.y - radius
                        else -> ry = obs.y + obs.h + radius
                    }
                }
            }
        }
        return rx.coerceIn(radius + 8f, ZombieShooterEngine.WORLD_W - radius - 8f) to
            ry.coerceIn(radius + 8f, ZombieShooterEngine.WORLD_H - radius - 8f)
    }

    private fun isPointClear(px: Float, py: Float, radius: Float): Boolean {
        if (px < radius + 8f || px > ZombieShooterEngine.WORLD_W - radius - 8f ||
            py < radius + 8f || py > ZombieShooterEngine.WORLD_H - radius - 8f
        ) return false
        for (i in obstacles.indices) {
            val obs = obstacles[i]
            val closestX = px.coerceIn(obs.x, obs.x + obs.w)
            val closestY = py.coerceIn(obs.y, obs.y + obs.h)
            val dx = px - closestX
            val dy = py - closestY
            if (dx * dx + dy * dy < radius * radius) return false
        }
        return true
    }

    private fun isSegmentClear(x1: Float, y1: Float, x2: Float, y2: Float, pad: Float): Boolean {
        for (i in obstacles.indices) {
            val obs = obstacles[i]
            if (!obs.blocksBullets) continue
            val minX = obs.x - pad
            val maxX = obs.x + obs.w + pad
            val minY = obs.y - pad
            val maxY = obs.y + obs.h + pad
            var tMin = 0f
            var tMax = 1f
            val dx = x2 - x1
            val dy = y2 - y1
            if (abs(dx) < 1e-6f) {
                if (x1 < minX || x1 > maxX) continue
            } else {
                val invD = 1f / dx
                var t1 = (minX - x1) * invD
                var t2 = (maxX - x1) * invD
                if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
                if (t1 > tMin) tMin = t1
                if (t2 < tMax) tMax = t2
                if (tMin > tMax) continue
            }
            if (abs(dy) < 1e-6f) {
                if (y1 < minY || y1 > maxY) continue
            } else {
                val invD = 1f / dy
                var t1 = (minY - y1) * invD
                var t2 = (maxY - y1) * invD
                if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
                if (t1 > tMin) tMin = t1
                if (t2 < tMax) tMax = t2
                if (tMin > tMax) continue
            }
            return false
        }
        return true
    }

    private fun rayClearance(ox: Float, oy: Float, dx: Float, dy: Float, maxDist: Float, radius: Float): Float {
        var dist = 0f
        val step = 10f
        while (dist < maxDist) {
            val next = min(maxDist, dist + step)
            if (!isPointClear(ox + dx * next, oy + dy * next, radius)) {
                return dist
            }
            dist = next
        }
        return maxDist
    }

    private fun lerpF(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
