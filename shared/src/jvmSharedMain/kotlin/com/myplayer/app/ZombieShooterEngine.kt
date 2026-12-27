package com.myplayer.app

import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Неизменяемый снимок здоровья активного босса (единый источник правды для верхней полосы и проверок). */
data class ZombieBossHudSnapshot(
    val id: Int,
    val bossType: ZombieBossType,
    val hp: Int,
    val maxHp: Int,
    val hpFraction: Float,
    val phase2: Boolean
)

/** Неизменяемый снимок состояния союзника для панели отряда (реактивен в Compose без мутабельных ссылок). */
data class ZombieSquadMateHudState(
    val peerId: String,
    val slotNumber: Int,
    val name: String,
    val playerClass: ZombieClass,
    val hp: Int,
    val maxHp: Int,
    val shield: Int,
    val maxShield: Int,
    val alive: Boolean,
    val downed: Boolean,
    val bleedoutSec: Int,
    val reviveProgress: Float
)

/**
 * Детерминированный 60 FPS игровой движок «Зомби-шутера» (SAS 4-вдохновлённый).
 * Поддерживает 1–4 игроков (соло и хост-авторитетный кооператив), 3 класса, 8 пушек с магазином
 * и перезарядкой, 4 локации с препятствиями/бочками/клапанами/терминалами, 7 архетипов зомби,
 * 3 боссов с фазами, элитные модификаторы и систему ранения/возрождения.
 */
class ZombieShooterEngine(
    private var random: Random = Random(System.nanoTime())
) {
    companion object {
        const val WORLD_W = 1280f
        const val WORLD_H = 860f
        const val PLAYER_RADIUS = 16f
        const val DASH_DURATION_SEC = 0.16f
        const val DASH_SPEED = 620f
        const val BASE_DASH_COOLDOWN_SEC = 2.0f
        const val OVERDRIVE_DURATION_SEC = 8.0f
        const val DOWNED_BLEEDOUT_SEC = 18.0f
        const val REVIVE_CHANNEL_SEC = 2.5f
        const val REVIVE_RANGE = 68f
        const val MAX_ACTIVE_ZOMBIES = 56
        const val MAX_GIBS = 48
        const val MAX_EXPLOSIONS = 12
        const val FIST_REACH = 64f
        const val FIST_ARC_COS = 0.20f
        const val FIST_COOLDOWN = 0.34f
        const val FIST_BASE_DAMAGE = 34f
        const val FIST_KNOCKBACK = 185f
        const val FIST_STUN_SEC = 0.18f
        val AP_TRACER_COLOR = Color(0xFFFFD84D)
        private const val CAMERA_FOLLOW_RATE = 11f
        const val LIMB_LEFT_ARM_LOST = 1 shl 0
        const val LIMB_RIGHT_ARM_LOST = 1 shl 1
        const val LIMB_ARMOR_DAMAGED = 1 shl 2
        const val LIMB_HEAD_DAMAGED = 1 shl 3
        private val STEER_OFFSETS = floatArrayOf(0.65f, -0.65f, 1.25f, -1.25f, 1.75f, -1.75f)

        fun deterministicPoolSeed(x: Float, y: Float, radius: Float): Int =
            (x.roundToInt() * 73856093) xor (y.roundToInt() * 19349663) xor (radius.roundToInt() * 83492791)

        /** Единый коэффициент роста при появлении и сжатия при затухании лужи для коллизий и рендера. */
        fun acidPoolVisualScale(age: Float, maxLife: Float): Float {
            val safeMax = maxLife.coerceAtLeast(0.25f)
            val rem = (safeMax - age).coerceAtLeast(0f)
            fun ease(t: Float): Float {
                val x = t.coerceIn(0f, 1f)
                return x * x * (3f - 2f * x)
            }
            return ease(age / .38f) * ease(rem / .70f)
        }

        /** Единый органический контур кислотной лужи (3 гармоники), совпадающий у хитбокса и Canvas. */
        fun acidPoolRadiusAt(baseRadius: Float, angleRad: Float, seed: Int): Float {
            val p1 = (seed and 0xFF) * 0.02454f
            val p2 = ((seed ushr 8) and 0xFF) * 0.02454f
            val p3 = ((seed ushr 16) and 0xFF) * 0.02454f
            val harmonic = 1f +
                0.13f * sin(3f * angleRad + p1) +
                0.08f * cos(5f * angleRad - p2) +
                0.045f * sin(7f * angleRad + p3)
            return baseRadius * harmonic.coerceIn(0.76f, 1.24f)
        }

        /** Точная проверка попадания точки в активную границу органической лужи (учёт спавна и затухания). */
        fun isPointInsideHazardPool(px: Float, py: Float, pool: HazardPoolEntity): Boolean {
            if (pool.life <= 0.08f) return false
            val age = (pool.maxLife - pool.life).coerceAtLeast(0f)
            val scale = acidPoolVisualScale(age, pool.maxLife)
            if (scale <= 0.15f) return false
            val dx = px - pool.x
            val dy = py - pool.y
            val maxR = pool.radius * 1.25f * scale
            val dSq = dx * dx + dy * dy
            if (dSq > maxR * maxR) return false
            val ang = atan2(dy, dx)
            val contourR = acidPoolRadiusAt(pool.radius, ang, pool.seed) * scale
            return dSq <= contourR * contourR
        }

        internal data class ZombieAttackSpec(
            val windupSec: Float,
            val strikeSec: Float,
            val recoverySec: Float,
            val startReachMul: Float,
            val hitReachMul: Float,
            val cosHalfArc: Float,
            val knockback: Float,
            val windupSpeedMul: Float,
            val strikeSpeedMul: Float,
            val recoverySpeedMul: Float,
            val lockAimFraction: Float,
            val isMelee: Boolean,
            val alternatesSide: Boolean = false
        )

        private val SPEC_NONE = ZombieAttackSpec(0f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 1f, 1f, 1f, false)
        private val SPEC_SHAMBLER = ZombieAttackSpec(0.30f, 0.10f, 0.42f, 1.72f, 1.92f, 0.42f, 16f, 0.24f, 0.30f, 0.55f, 0.55f, true, alternatesSide = true)
        private val SPEC_RUNNER = ZombieAttackSpec(0.19f, 0.08f, 0.33f, 1.88f, 2.05f, 0.52f, 13f, 0.20f, 1.25f, 0.55f, 0.50f, true, alternatesSide = true)
        private val SPEC_BLOATER = ZombieAttackSpec(0.48f, 0.14f, 0.62f, 1.58f, 1.78f, 0.25f, 24f, 0.18f, 0.25f, 0.45f, 0.55f, true)
        private val SPEC_SHIELD_BASH = ZombieAttackSpec(0.35f, 0.11f, 0.50f, 1.52f, 1.72f, 0.48f, 26f, 0.22f, 0.65f, 0.50f, 0.55f, true)
        private val SPEC_SPITTER_CLAW = ZombieAttackSpec(0.25f, 0.09f, 0.38f, 1.62f, 1.82f, 0.45f, 12f, 0.22f, 0.30f, 0.60f, 0.55f, true, alternatesSide = true)
        private val SPEC_SPITTER_SPIT = ZombieAttackSpec(0.28f, 0.09f, 0.26f, 0f, 0f, 0f, 0f, 0.10f, 0.08f, 0.55f, 0.70f, false)
        private val SPEC_STALKER_SLASH = ZombieAttackSpec(0.22f, 0.085f, 0.34f, 1.82f, 2.05f, 0.42f, 15f, 0.22f, 0.45f, 0.60f, 0.50f, true)
        private val SPEC_STALKER_POUNCE = ZombieAttackSpec(0.42f, 0.38f, 0.32f, 0f, 1.85f, 0.35f, 18f, 0.15f, 2.45f, 0.50f, 0.65f, true)
        private val SPEC_NECRO_SWIPE = ZombieAttackSpec(0.34f, 0.11f, 0.46f, 1.66f, 1.88f, 0.35f, 14f, 0.20f, 0.25f, 0.55f, 0.55f, true, alternatesSide = true)
        private val SPEC_NECRO_CAST = ZombieAttackSpec(0.36f, 0.14f, 0.32f, 0f, 0f, 0f, 0f, 0.12f, 0.10f, 0.50f, 0.80f, false)
        private val SPEC_BOSS_BRUTE_SLAM = ZombieAttackSpec(0.65f, 0.14f, 0.62f, 1.48f, 1.66f, 0.35f, 22f, 0.14f, 0.35f, 0.45f, 0.48f, true)
        private val SPEC_BOSS_JAW = ZombieAttackSpec(0.44f, 0.13f, 0.56f, 1.42f, 1.58f, 0.42f, 24f, 0.22f, 0.40f, 0.55f, 0.55f, true)
        private val SPEC_BOSS_RAM = ZombieAttackSpec(0.46f, 0.14f, 0.60f, 1.38f, 1.55f, 0.42f, 28f, 0.20f, 0.55f, 0.50f, 0.55f, true, alternatesSide = true)
        private val SPEC_BOSS_CLEAVE = ZombieAttackSpec(0.38f, 0.12f, 0.50f, 1.58f, 1.78f, 0.26f, 22f, 0.25f, 0.50f, 0.60f, 0.55f, true, alternatesSide = true)

        internal fun attackSpecFor(kind: ZombieAttackKind): ZombieAttackSpec = when (kind) {
            ZombieAttackKind.NONE -> SPEC_NONE
            ZombieAttackKind.SHAMBLER_SWIPE -> SPEC_SHAMBLER
            ZombieAttackKind.RUNNER_LUNGE -> SPEC_RUNNER
            ZombieAttackKind.BLOATER_SLAM -> SPEC_BLOATER
            ZombieAttackKind.SHIELD_BASH -> SPEC_SHIELD_BASH
            ZombieAttackKind.SPITTER_CLAW -> SPEC_SPITTER_CLAW
            ZombieAttackKind.SPITTER_SPIT -> SPEC_SPITTER_SPIT
            ZombieAttackKind.STALKER_SLASH -> SPEC_STALKER_SLASH
            ZombieAttackKind.STALKER_POUNCE -> SPEC_STALKER_POUNCE
            ZombieAttackKind.NECRO_SWIPE -> SPEC_NECRO_SWIPE
            ZombieAttackKind.NECRO_CAST -> SPEC_NECRO_CAST
            ZombieAttackKind.BOSS_BRUTE_SLAM -> SPEC_BOSS_BRUTE_SLAM
            ZombieAttackKind.BOSS_JAW_BITE -> SPEC_BOSS_JAW
            ZombieAttackKind.BOSS_SHOULDER_RAM -> SPEC_BOSS_RAM
            ZombieAttackKind.BOSS_REAPER_CLEAVE -> SPEC_BOSS_CLEAVE
        }

        internal fun bossBarFractionFor(z: ZombieEntity): Float {
            val maxVal = z.maxHp.roundToInt().coerceAtLeast(1)
            val curVal = z.hp.roundToInt().coerceIn(if (z.hp > 0f) 1 else 0, maxVal)
            return (curVal.toFloat() / maxVal).coerceIn(0f, 1f)
        }

        internal fun meleeKindFor(z: ZombieEntity): ZombieAttackKind = when (z.bossType) {
            ZombieBossType.SCAVENGER_BRUTE -> ZombieAttackKind.BOSS_BRUTE_SLAM
            ZombieBossType.REGURGITATOR -> ZombieAttackKind.BOSS_JAW_BITE
            ZombieBossType.DEVASTATOR -> ZombieAttackKind.BOSS_SHOULDER_RAM
            ZombieBossType.WICKER_APEX -> ZombieAttackKind.BOSS_REAPER_CLEAVE
            null -> when (z.kind) {
                ZombieKind.SHAMBLER -> ZombieAttackKind.SHAMBLER_SWIPE
                ZombieKind.RUNNER -> ZombieAttackKind.RUNNER_LUNGE
                ZombieKind.BLOATER -> ZombieAttackKind.BLOATER_SLAM
                ZombieKind.RIOT_SHIELD -> ZombieAttackKind.SHIELD_BASH
                ZombieKind.SPITTER -> ZombieAttackKind.SPITTER_CLAW
                ZombieKind.STALKER -> ZombieAttackKind.STALKER_SLASH
                ZombieKind.NECRO_SPAWNER -> ZombieAttackKind.NECRO_SWIPE
            }
        }

        internal fun attackHitReach(z: ZombieEntity, kind: ZombieAttackKind = z.attackKind): Float {
            val spec = attackSpecFor(kind)
            return if (spec.hitReachMul > 0f) z.radius * spec.hitReachMul + PLAYER_RADIUS else 0f
        }

        internal fun attackStartRange(z: ZombieEntity, kind: ZombieAttackKind): Float {
            val spec = attackSpecFor(kind)
            return if (spec.startReachMul > 0f) z.radius * spec.startReachMul + PLAYER_RADIUS else 0f
        }
    }

    data class CameraRect(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float
    ) {
        val right: Float get() = left + width
        val bottom: Float get() = top + height
        val centerX: Float get() = left + width * 0.5f
        val centerY: Float get() = top + height * 0.5f
    }

    data class RemotePlayerInit(
        val peerId: String,
        val name: String,
        val loadout: ZombieLoadout
    )

    data class DiscreteNetEvent(
        val kind: String,
        val x: Float = 0f,
        val y: Float = 0f,
        val arg: Int = 0,
        val text: String = ""
    )

    class PlayerActor(
        var index: Int,
        val peerId: String,
        var name: String,
        var loadout: ZombieLoadout,
        var x: Float,
        var y: Float
    ) {
        var angle: Float = -PI.toFloat() * 0.5f
        var maxHp: Int = 120
        var hp: Int = 120
        var maxShield: Int = 100
        var shield: Int = 0
        var alive: Boolean = true
        var downed: Boolean = false
        var bleedoutTimer: Float = 0f
        var reviveProgress: Float = 0f
        var emergencyReviveAvailable: Boolean = false

        var invulnTimer: Float = 0f
        var muzzleFlashTimer: Float = 0f
        internal val gait = WalkingPose()
        var walkPhase: Float = 0f
        var hurtFlash: Float = 0f

        var currentSlot: Int = 0
        val magAmmo = IntArray(3)
        val reserveAmmo = IntArray(3)
        var reloadTimer: Float = 0f
        var reloadTotalSec: Float = 0f
        var reloadingSlot: Int = -1
        var fireCooldown: Float = 0f

        var dashTimer: Float = 0f
        var dashCooldownTimer: Float = 0f
        var dashDirX: Float = 0f
        var dashDirY: Float = -1f

        var skillQCooldown: Float = 0f
        var skillQActiveTimer: Float = 0f
        var skillECooldown: Float = 0f
        var apAmmoTimer: Float = 0f
        var punchTimer: Float = 0f
        var punchSide: Int = 1
        var acidDamageTickTimer: Float = 0f
        var stimShotCooldown: Float = 0f

        var killingSpreeStacks: Int = 0
        var killingSpreeTimer: Float = 0f
        var overdriveTimer: Float = 0f
        var acidSlowTimer: Float = 0f

        var moveInputX: Float = 0f
        var moveInputY: Float = 0f
        var aimInputX: Float = 0f
        var aimInputY: Float = 0f
        var aimTargetX: Float = x
        var aimTargetY: Float = y - 120f
        var hasAimTarget: Boolean = false
        var manualFiring: Boolean = false
        var pointerAiming: Boolean = false
        var autoAimEnabled: Boolean = true
        var interactRequested: Boolean = false
        var reviveBoostTimer: Float = 0f
        var lastAutoAimTargetId: Int = -1
        var lastHitFromX: Float = Float.NaN
        var lastHitFromY: Float = Float.NaN
        var lastHitAttackerId: Int = -1
        var lastDeathCause: ZombieDeathCause = ZombieDeathCause.UNKNOWN

        var kills: Int = 0
        var crits: Int = 0
        var shotsFired: Int = 0
        var shotsHit: Int = 0
        var creditsEarned: Int = 0
        var xpEarned: Int = 0

        val currentWeapon: ZombieWeaponDef?
            get() = weaponAt(currentSlot)

        fun weaponAt(slot: Int): ZombieWeaponDef? =
            loadout.equippedWeapons.getOrNull(slot)?.takeIf { it.isCompatibleWith(loadout.selectedClass) }

        fun hasAnyEquippedWeapon(): Boolean = (0..2).any { weaponAt(it) != null }

        fun hasAnyFireableAmmo(): Boolean = (0..2).any { s ->
            weaponAt(s) != null && (magAmmo[s] > 0 || reserveAmmo[s] != 0)
        }

        fun currentMag(): Int = magAmmo.getOrElse(currentSlot) { 0 }
        fun currentReserve(): Int = reserveAmmo.getOrElse(currentSlot) { 0 }
        fun canReload(): Boolean {
            if (!alive || downed || reloadTimer > 0f) return false
            if (currentWeapon == null) return false
            return currentReserve() != 0 && currentMag() < maxMagFor(currentSlot)
        }
        fun maxMagFor(slot: Int): Int {
            val w = weaponAt(slot) ?: return 0
            return w.effectiveMagSize(loadout.tierOf(w), loadout.weaponLevelOf(w))
        }

        fun armorPiece(slot: ZombieArmorSlot): ZombieArmorDef? =
            loadout.equippedArmor[slot]?.takeIf { it.slot == slot }

        fun armorLevel(slot: ZombieArmorSlot): Int =
            armorPiece(slot)?.let { loadout.armorLevelOf(it) } ?: 1

        fun computeMaxHp(): Int {
            val cls = loadout.selectedClass
            val vest = armorPiece(ZombieArmorSlot.VEST)
            val vestHp = vest?.effectiveHpBonus(armorLevel(ZombieArmorSlot.VEST)) ?: 0
            val toughBodyHp = if (cls == ZombieClass.HEAVY) loadout.skillRank(0) * 10 else 0
            val vitalityHp = loadout.skillRank(2) * 8
            return (cls.maxHp + vestHp + toughBodyHp + vitalityHp).coerceAtLeast(60)
        }

        fun computeArmorResist(medicAuraBonus: Float): Float {
            val cls = loadout.selectedClass
            val vest = armorPiece(ZombieArmorSlot.VEST)
            val vestArmor = vest?.effectiveArmor(armorLevel(ZombieArmorSlot.VEST)) ?: 0f
            val toughBodyArmor = if (cls == ZombieClass.HEAVY) loadout.skillRank(0) * 0.04f else 0f
            val vitalityArmor = loadout.skillRank(2) * 0.02f
            val fortress = if (cls == ZombieClass.HEAVY && skillQActiveTimer > 0f) 0.35f else 0f
            return (cls.armorBonus + vestArmor + toughBodyArmor + vitalityArmor + medicAuraBonus + fortress)
                .coerceIn(0f, 0.78f)
        }

        fun computeMoveSpeed(): Float {
            val cls = loadout.selectedClass
            val boots = armorPiece(ZombieArmorSlot.BOOTS)
            val bootsSpeed = boots?.effectiveSpeedBonus(armorLevel(ZombieArmorSlot.BOOTS)) ?: 0f
            val vitalitySpeed = loadout.skillRank(2) * 0.02f
            val adrenaline = if (cls == ZombieClass.ASSAULT && skillQActiveTimer > 0f) 0.35f else 0f
            val slowMul = if (acidSlowTimer > 0f) 0.72f else 1.0f
            val downedMul = if (downed) 0.35f else 1.0f
            val weaponMoveMul = currentWeapon?.moveSpeedMul ?: 1.06f
            return cls.baseSpeed * weaponMoveMul *
                (1f + bootsSpeed + vitalitySpeed + adrenaline) * slowMul * downedMul
        }

        fun computeDashCooldown(): Float {
            val boots = armorPiece(ZombieArmorSlot.BOOTS)
            val red = boots?.effectiveDashReduction(armorLevel(ZombieArmorSlot.BOOTS)) ?: 0f
            return (BASE_DASH_COOLDOWN_SEC * (1f - red)).coerceAtLeast(0.85f)
        }

        fun computeReloadMul(): Float {
            val cls = loadout.selectedClass
            val gloves = armorPiece(ZombieArmorSlot.GLOVES)
            val glovesRel = gloves?.effectiveReloadBonus(armorLevel(ZombieArmorSlot.GLOVES)) ?: 0f
            val masteryRel = loadout.skillRank(3) * 0.04f
            val adrenalineRel = if (cls == ZombieClass.ASSAULT && skillQActiveTimer > 0f) 0.50f else 0f
            return cls.reloadSpeedMul * (1f + glovesRel + masteryRel + adrenalineRel)
        }

        fun computeFireRateMul(): Float {
            val cls = loadout.selectedClass
            val gloves = armorPiece(ZombieArmorSlot.GLOVES)
            val glovesRpm = gloves?.effectiveFireRateBonus(armorLevel(ZombieArmorSlot.GLOVES)) ?: 0f
            val adrenalineRpm = if (cls == ZombieClass.ASSAULT && skillQActiveTimer > 0f) 0.45f else 0f
            val overdriveRpm = if (overdriveTimer > 0f) 0.25f else 0f
            return 1f + glovesRpm + adrenalineRpm + overdriveRpm
        }

        fun computeDamageMul(weapon: ZombieWeaponDef?): Float {
            val cls = loadout.selectedClass
            val assaultSpree = if (cls == ZombieClass.ASSAULT) loadout.skillRank(0) * 0.03f else 0f
            val heavyFortress = if (cls == ZombieClass.HEAVY && skillQActiveTimer > 0f && (weapon?.isHeavyOrExplosive == true)) 0.25f else 0f
            val overdriveMul = if (overdriveTimer > 0f) 2.0f else 1.0f
            return cls.damageMul * (1f + assaultSpree + heavyFortress) * overdriveMul
        }

        fun computeCritChance(weapon: ZombieWeaponDef?): Float {
            val helmet = armorPiece(ZombieArmorSlot.HELMET)
            val helmCrit = helmet?.effectiveCrit(armorLevel(ZombieArmorSlot.HELMET)) ?: 0f
            val masteryCrit = loadout.skillRank(3) * 0.03f
            val spreeBurst = if (loadout.selectedClass == ZombieClass.ASSAULT && killingSpreeStacks >= 5) 0.25f else 0f
            val baseCrit = weapon?.critChance ?: 0.10f
            return (baseCrit + helmCrit + masteryCrit + spreeBurst).coerceIn(0f, 0.85f)
        }

        fun computeSkillCdMul(): Float =
            (1f - loadout.skillRank(3) * 0.05f).coerceIn(0.65f, 1.0f)

        fun isKnockbackImmune(): Boolean =
            loadout.selectedClass == ZombieClass.HEAVY && skillQActiveTimer > 0f

        fun resetForMatch(spawnX: Float, spawnY: Float, isSolo: Boolean) {
            loadout = loadout.normalizedForClass()
            x = spawnX
            y = spawnY
            angle = -PI.toFloat() * 0.5f
            maxHp = computeMaxHp()
            hp = maxHp
            maxShield = 120
            shield = 0
            alive = true
            downed = false
            bleedoutTimer = 0f
            reviveProgress = 0f
            emergencyReviveAvailable = isSolo
            invulnTimer = 0f
            muzzleFlashTimer = 0f
            walkPhase = 0f
            hurtFlash = 0f
            currentSlot = 0
            reloadTimer = 0f
            reloadTotalSec = 0f
            reloadingSlot = -1
            fireCooldown = 0f
            dashTimer = 0f
            dashCooldownTimer = 0f
            skillQCooldown = 0f
            skillQActiveTimer = 0f
            skillECooldown = 0f
            apAmmoTimer = 0f
            punchTimer = 0f
            punchSide = 1
            acidDamageTickTimer = 0f
            stimShotCooldown = 0f
            killingSpreeStacks = 0
            killingSpreeTimer = 0f
            overdriveTimer = 0f
            acidSlowTimer = 0f
            interactRequested = false
            reviveBoostTimer = 0f
            lastAutoAimTargetId = -1
            lastHitFromX = Float.NaN
            lastHitFromY = Float.NaN
            lastHitAttackerId = -1
            lastDeathCause = ZombieDeathCause.UNKNOWN
            kills = 0
            crits = 0
            shotsFired = 0
            shotsHit = 0
            creditsEarned = 0
            xpEarned = 0
            initAmmo()
        }

        fun initAmmo() {
            val seen = HashSet<ZombieWeaponDef>(3)
            for (slot in 0..2) {
                val rawWeapon = weaponAt(slot)
                // Защита от двойного резерва при дубликате оружия
                val w = if (rawWeapon != null && seen.add(rawWeapon)) rawWeapon else null
                if (w == null) {
                    magAmmo[slot] = 0
                    reserveAmmo[slot] = 0
                } else {
                    val tier = loadout.tierOf(w)
                    val lvl = loadout.weaponLevelOf(w)
                    val mag = w.effectiveMagSize(tier, lvl)
                    magAmmo[slot] = mag
                    reserveAmmo[slot] = if (w.reserveMax < 0) -1 else w.reserveMax
                }
            }
            val w0 = weaponAt(0)
            val w1 = weaponAt(1)
            val w2 = weaponAt(2)
            currentSlot = when {
                w0 == ZombieWeaponDef.HVM_001_PISTOL && w1 != null && w1 != ZombieWeaponDef.HVM_001_PISTOL -> 1
                w0 != null -> 0
                w1 != null -> 1
                w2 != null -> 2
                else -> 0
            }
        }
    }

    data class ZombieEntity(
        val id: Int,
        var x: Float,
        var y: Float,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var angle: Float = 0f,
        val kind: ZombieKind,
        val bossType: ZombieBossType? = null,
        val eliteMod: ZombieEliteMod = ZombieEliteMod.NONE,
        var hp: Float,
        var maxHp: Float,
        val baseSpeed: Float,
        val radius: Float,
        var hitFlash: Float = 0f,
        var walkPhase: Float = 0f,
        var attackCooldown: Float = 1.4f,
        var secondaryCooldown: Float = 3.5f,
        var stunTimer: Float = 0f,
        var cryoTimer: Float = 0f,
        var burnTimer: Float = 0f,
        var burnDps: Float = 0f,
        var bossPhase2: Boolean = false,
        var bossChargeTimer: Float = 0f,
        var bossTelegraphTimer: Float = 0f,
        var bossTelegraphMax: Float = 0f,
        var bossAimAngle: Float = 0f,
        var bossSecondaryTelegraphTimer: Float = 0f,
        var bossSecondaryTelegraphMax: Float = 0f,
        var bossBlinkDestX: Float = 0f,
        var bossBlinkDestY: Float = 0f,
        var bossChargeDirX: Float = 0f,
        var bossChargeDirY: Float = 0f,
        var stalkerLungeTimer: Float = 0f,
        var stalkerTelegraphTimer: Float = 0f,
        var bossShieldTimer: Float = 0f,
        var stuckTimer: Float = 0f,
        var unstuckBias: Float = 1f,
        var dead: Boolean = false,
        var attackPhase: ZombieAttackPhase = ZombieAttackPhase.IDLE,
        var attackKind: ZombieAttackKind = ZombieAttackKind.NONE,
        var attackTimer: Float = 0f,
        var attackPhaseDuration: Float = 0f,
        var attackDirX: Float = 1f,
        var attackDirY: Float = 0f,
        var attackSide: Int = 0,
        var attackCycleId: Int = 0,
        var attackHitDealt: Boolean = false,
        var meleeCooldown: Float = 0f,
        var attackPendingAction: Int = 0,
        var limbFlags: Int = 0
    ) {
        internal val gait = WalkingPose()
        val isBoss: Boolean get() = bossType != null
        val isElite: Boolean get() = eliteMod != ZombieEliteMod.NONE && !isBoss
        val hasLeftArm: Boolean get() = (limbFlags and LIMB_LEFT_ARM_LOST) == 0
        val hasRightArm: Boolean get() = (limbFlags and LIMB_RIGHT_ARM_LOST) == 0
        val lostArmCount: Int get() = (if (!hasLeftArm) 1 else 0) + (if (!hasRightArm) 1 else 0)
        val damageRatio: Float get() = (1f - (hp / maxHp.coerceAtLeast(1f))).coerceIn(0f, 1f)
        val attackProgress: Float
            get() = if (attackPhaseDuration > 1e-4f) (attackTimer / attackPhaseDuration).coerceIn(0f, 1f) else 0f
    }

    data class BulletEntity(
        var x: Float,
        var y: Float,
        var prevX: Float,
        var prevY: Float,
        val vx: Float,
        val vy: Float,
        val damage: Float,
        val knockback: Float,
        val radius: Float,
        val pierceLeft: Int,
        val blastRadius: Float,
        val isPlasmaBurn: Boolean,
        val critChance: Float,
        val canConcuss: Boolean,
        var ownerIndex: Int,
        val color: Color,
        var life: Float = 1.25f,
        val hitIds: HashSet<Int> = HashSet(),
        var remainingPierces: Int = pierceLeft,
        val isArmorPiercing: Boolean = false
    )

    data class EnemyProjectileEntity(
        var x: Float,
        var y: Float,
        val vx: Float,
        val vy: Float,
        val radius: Float,
        val damage: Int,
        val color: Color,
        val leavesAcidPool: Boolean,
        var life: Float = 2.6f
    )

    data class PickupEntity(
        val id: Int,
        val x: Float,
        val y: Float,
        val kind: ZombiePickupKind,
        var age: Float = 0f,
        val maxLife: Float = 15f
    )

    data class BarrelEntity(
        val id: Int,
        val x: Float,
        val y: Float,
        val kind: ZombieBarrelKind,
        var hp: Float = 45f,
        val maxHp: Float = 45f,
        var intact: Boolean = true,
        val radius: Float = 16f
    )

    data class VentRuntime(
        val def: ZombieHazardVentDef,
        var cycleTimer: Float = 0f,
        var isActive: Boolean = false
    )

    data class PadRuntime(
        val def: ZombieInteractivePadDef,
        var cooldownTimer: Float = 0f
    )

    enum class ActiveFieldKind { HEALING_FIELD, CRYO_ZONE }

    data class ActiveFieldEntity(
        val kind: ActiveFieldKind,
        val x: Float,
        val y: Float,
        val radius: Float,
        var life: Float,
        val maxLife: Float,
        var ownerIndex: Int
    )

    data class ActiveTurretEntity(
        val x: Float,
        val y: Float,
        var angle: Float = 0f,
        var life: Float,
        val maxLife: Float,
        var fireCooldown: Float = 0f,
        val damage: Float,
        var ownerIndex: Int,
        var lastTargetId: Int = -1
    )

    enum class HazardPoolKind { ACID, RADIATION }

    data class HazardPoolEntity(
        val kind: HazardPoolKind,
        val x: Float,
        val y: Float,
        val radius: Float,
        var life: Float,
        val maxLife: Float,
        val dps: Float,
        val seed: Int = deterministicPoolSeed(x, y, radius)
    )

    data class BossCaseDropEntity(
        val id: String,
        val x: Float,
        val y: Float,
        val tier: ZombieCaseTier,
        val bossType: ZombieBossType?,
        val wave: Int,
        var age: Float = 0f,
        var pickupAge: Float = -1f
    )

    data class ParticleEntity(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var life: Float,
        val maxLife: Float,
        val radius: Float,
        val color: Color
    )

    data class ShockwaveEntity(
        val x: Float,
        val y: Float,
        val maxRadius: Float,
        var life: Float,
        val maxLife: Float,
        val color: Color
    )

    data class GroundDecal(
        val x: Float,
        val y: Float,
        val radius: Float,
        var life: Float,
        val maxLife: Float,
        val color: Color,
        val isCrater: Boolean = false,
        val dirAngle: Float = Float.NaN
    )

    enum class ZombieGibKind { ARM, HEAD, CHUNK, SHIELD_SHARD }

    data class SeveredGibEntity(
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var height: Float,
        var vz: Float,
        var angle: Float,
        var angularVel: Float,
        val kind: ZombieGibKind,
        val radius: Float,
        val skinColor: Color,
        val sleeveColor: Color,
        val bloodColor: Color,
        val accentColor: Color,
        var life: Float,
        val maxLife: Float,
        var settled: Boolean = false
    )

    data class ExplosionEffectEntity(
        val x: Float,
        val y: Float,
        val maxRadius: Float,
        var age: Float = 0f,
        val duration: Float = 0.68f,
        val isHeavyGrenade: Boolean = true,
        val coreColor: Color = Color(0xFFFFF7D6),
        val fireColor: Color = Color(0xFFFF6A1A),
        val seed: Int = 0
    )

    data class DashGhost(
        val x: Float,
        val y: Float,
        val angle: Float,
        var life: Float,
        val maxLife: Float = 0.24f,
        val color: Color = Color(0xFF70E4FF)
    )

    data class FloatingPopup(
        var x: Float,
        var y: Float,
        val text: String,
        val color: Color,
        var life: Float,
        val maxLife: Float = 0.95f,
        val isCrit: Boolean = false
    )

    // ==================== Состояние матча ====================

    var status: ZombieGameStatus = ZombieGameStatus.READY
        private set

    var location: ZombieLocation = ZombieLocation.OUTPOST_7
        private set
    var difficulty: ZombieDifficulty = ZombieDifficulty.NORMAL
        private set
    var mapLayout: ZombieMapLayout = location.layout()
        private set

    var isCoopMatch: Boolean = false
        private set
    var isAuthoritativeHost: Boolean = true

    var score: Int = 0
        private set
    var bestScore: Int = 0
        private set
    var bestWave: Int = 1
        private set
    var totalKillsAllTime: Int = 0
        private set
    var killsThisRun: Int = 0
        private set
    var wallHitCount: Int = 0
        private set
    var wave: Int = 1
        private set
    var strongboxesEarned: Int = 0
        private set

    var screenShake: Float = 0f
        private set
    var hurtFlash: Float = 0f
        private set
    var blastFlash: Float = 0f
        private set
    var hitStopTimer: Float = 0f
        private set
    var reducedEffects: Boolean = false
    var waveBannerText: String? = null
        private set
    var waveBannerTimer: Float = 0f
        private set
    var elapsedSec: Float = 0f
        private set
    var waveBreakTimer: Float = 0f
        private set

    // Предпросмотр прицельного броска гранаты / крио-бомбы (только локальный визуал, 0 аллокаций)
    var throwPreviewActive: Boolean = false
        private set
    var throwPreviewTargetX: Float = 0f
        private set
    var throwPreviewTargetY: Float = 0f
        private set

    fun setThrowPreview(active: Boolean, targetX: Float = 0f, targetY: Float = 0f) {
        if (!active) {
            throwPreviewActive = false
            return
        }
        val p = localPlayer
        val dx = targetX - p.x
        val dy = targetY - p.y
        val dist = hypot(dx, dy).coerceAtMost(280f)
        val ang = if (dist > 0.001f) atan2(dy, dx) else p.angle
        throwPreviewTargetX = (p.x + cos(ang) * dist).coerceIn(24f, WORLD_W - 24f)
        throwPreviewTargetY = (p.y + sin(ang) * dist).coerceIn(24f, WORLD_H - 24f)
        throwPreviewActive = true
    }

    /**
     * Точка фактического приземления гранаты с учётом отскоков от твёрдых препятствий
     * по той же физике, что и stepGrenades, чтобы предпросмотр на арене совпадал с броском.
     */
    fun simulateGrenadeLanding(fromX: Float, fromY: Float, aimX: Float, aimY: Float): Pair<Float, Float> {
        val dx = aimX - fromX
        val dy = aimY - fromY
        val dist = hypot(dx, dy).coerceAtMost(280f)
        val ang = if (dist > 0.001f) atan2(dy, dx) else localPlayer.angle
        val clampedX = (fromX + cos(ang) * dist).coerceIn(24f, WORLD_W - 24f)
        val clampedY = (fromY + sin(ang) * dist).coerceIn(24f, WORLD_H - 24f)
        val travel = FragGrenade.travelTime(FragGrenade.FUSE)
        var gx = fromX
        var gy = fromY
        var vx = (clampedX - fromX) / travel
        var vy = (clampedY - fromY) / travel
        val steps = 34
        val dt = FragGrenade.FUSE / steps
        val probe = FragGrenade(fromX, fromY, vx, vy, 0f, localPlayerIndex, 0f)
        for (i in 0 until steps) {
            val prevTravel = FragGrenade.travelTime(probe.age)
            probe.age += dt
            val stepTravel = FragGrenade.travelTime(probe.age) - prevTravel
            val nx = probe.x + probe.vx * stepTravel
            val ny = probe.y + probe.vy * stepTravel
            val h = probe.height
            if (grenadeBlocked(nx, probe.y, h)) probe.vx *= -0.52f else probe.x = nx
            if (grenadeBlocked(probe.x, ny, h)) probe.vy *= -0.52f else probe.y = ny
        }
        return probe.x to probe.y
    }

    var cameraRect: CameraRect = CameraRect(160f, 110f, 960f, 640f)
        private set
    var cameraZoom: Float = ZOMBIE_CAMERA_ZOOM_DEFAULT
        private set
    private var lastViewportWidthPx = 960f
    private var lastViewportHeightPx = 640f
    private var viewportW = 960f
    private var viewportH = 640f
    private var viewportCompact = false

    val players = ArrayList<PlayerActor>(4)
    var localPlayerIndex: Int = 0

    val localPlayer: PlayerActor
        get() = players.getOrElse(localPlayerIndex) {
            if (players.isEmpty()) {
                val fallback = PlayerActor(0, "local", "Боец", ZombieLoadout(), WORLD_W * 0.5f, WORLD_H * 0.5f)
                players.add(fallback)
                fallback
            } else {
                players[0]
            }
        }

    // Удобные делегаты для локального игрока (HUD, ввод и тесты)
    val playerX: Float get() = localPlayer.x
    val playerY: Float get() = localPlayer.y
    val playerAngle: Float get() = localPlayer.angle
    val playerHp: Int get() = localPlayer.hp
    val playerMaxHp: Int get() = localPlayer.maxHp
    val playerShield: Int get() = localPlayer.shield
    val currentWeapon: ZombieWeaponDef? get() = localPlayer.currentWeapon
    val isUnarmed: Boolean get() = localPlayer.currentWeapon == null
    val currentSlot: Int get() = localPlayer.currentSlot
    val dashTimer: Float get() = localPlayer.dashTimer
    val dashCooldownTimer: Float get() = localPlayer.dashCooldownTimer
    val skillQCooldown: Float get() = localPlayer.skillQCooldown
    val skillQActiveTimer: Float get() = localPlayer.skillQActiveTimer
    val skillECooldown: Float get() = localPlayer.skillECooldown
    val apAmmoTimer: Float get() = localPlayer.apAmmoTimer
    val reloadTimer: Float get() = localPlayer.reloadTimer
    val reloadProgress: Float
        get() = if (localPlayer.reloadTimer > 0f && localPlayer.reloadTotalSec > 0f) {
            (1f - localPlayer.reloadTimer / localPlayer.reloadTotalSec).coerceIn(0f, 1f)
        } else 0f
    val overdriveTimer: Float get() = localPlayer.overdriveTimer
    val invulnTimer: Float get() = localPlayer.invulnTimer
    val muzzleFlashTimer: Float get() = localPlayer.muzzleFlashTimer

    var autoAimEnabled: Boolean
        get() = localPlayer.autoAimEnabled
        set(value) { localPlayer.autoAimEnabled = value }
    var moveInputX: Float
        get() = localPlayer.moveInputX
        set(value) { localPlayer.moveInputX = value }
    var moveInputY: Float
        get() = localPlayer.moveInputY
        set(value) { localPlayer.moveInputY = value }
    var aimInputX: Float
        get() = localPlayer.aimInputX
        set(value) { localPlayer.aimInputX = value }
    var aimInputY: Float
        get() = localPlayer.aimInputY
        set(value) { localPlayer.aimInputY = value }
    var manualFiring: Boolean
        get() = localPlayer.manualFiring
        set(value) { localPlayer.manualFiring = value }
    var pointerAiming: Boolean
        get() = localPlayer.pointerAiming
        set(value) { localPlayer.pointerAiming = value }

    // Высота считается отдельно от координат на полу. Скорость по полу после
    // касания снижается, поэтому на открытой площадке запал срабатывает у курсора.
    data class FragGrenade(
        var x: Float, var y: Float, var vx: Float, var vy: Float,
        var age: Float, var ownerIndex: Int, val damage: Float
    ) {
        companion object {
            const val AIR = 0.54f
            const val BOUNCE = 0.20f
            const val ROLL = 0.11f
            const val FUSE = AIR + BOUNCE + ROLL
            const val RADIUS = 160f
            private const val HALF_GRAVITY = 710f
            fun travelTime(t: Float): Float = min(t, AIR) +
                (t - AIR).coerceIn(0f, BOUNCE) * 0.32f +
                (t - AIR - BOUNCE).coerceIn(0f, ROLL) * 0.12f
        }

        val height: Float get() {
            if (age < AIR) return (AIR - age) * (16f / AIR + HALF_GRAVITY * age)
            val t = (age - AIR).coerceAtMost(BOUNCE)
            return HALF_GRAVITY * t * (BOUNCE - t)
        }
    }

    val grenades = ArrayList<FragGrenade>(4)
    val zombies = ArrayList<ZombieEntity>(64)
    val bullets = ArrayList<BulletEntity>(120)
    val enemyProjectiles = ArrayList<EnemyProjectileEntity>(40)
    val pickups = ArrayList<PickupEntity>(16)
    val barrels = ArrayList<BarrelEntity>(8)
    val vents = ArrayList<VentRuntime>(6)
    val pads = ArrayList<PadRuntime>(4)
    val activeFields = ArrayList<ActiveFieldEntity>(8)
    val activeTurrets = ArrayList<ActiveTurretEntity>(6)
    val hazardPools = ArrayList<HazardPoolEntity>(16)
    val particles = ArrayList<ParticleEntity>(220)
    val shockwaves = ArrayList<ShockwaveEntity>(24)
    val decals = ArrayList<GroundDecal>(72)
    val gibs = ArrayList<SeveredGibEntity>(MAX_GIBS)
    val explosions = ArrayList<ExplosionEffectEntity>(MAX_EXPLOSIONS)
    val dashGhosts = ArrayList<DashGhost>(16)
    val popups = ArrayList<FloatingPopup>(24)
    val bossCaseDrops = ArrayList<BossCaseDropEntity>(8)
    val earnedRunCases = ArrayList<ZombieLootCase>(8)
    val pendingNetEvents = ArrayList<DiscreteNetEvent>(16)

    // Переиспользуемые буферы шага симуляции (0 аллокаций на кадр, безопасны при спавне/смерти внутри цикла)
    private val zombieStepScratch = ArrayList<ZombieEntity>(MAX_ACTIVE_ZOMBIES)
    private var damagePassDepth = 0
    private val scratchEvents = ArrayList<ZombieSoundEvent>(8)

    private var nextZombieId = 1
    private var nextPickupId = 1
    private var zombiesLeftToSpawn = 0
    private var spawnCooldown = 0f
    private var bossSpawnedThisWave = false
    private var starterCasePending = false

    var currentRunId: Long = 0L
        private set
    var runGrantSeed: Long = 0L
        private set
    private var lastFallenPlayerIndex: Int = -1
    var lastDeathFinaleSnapshot: ZombieDeathFinaleSnapshot? = null
        private set

    val activeBoss: ZombieEntity?
        get() = zombies.firstOrNull { it.isBoss && !it.dead && it.hp > 0f }

    val playerMaxShield: Int
        get() = localPlayer.maxShield.coerceAtLeast(1)

    /** Единая актуальная пара HP/maxHP по ID для верхней полосы босса во всех фазах. */
    fun activeBossHudSnapshot(): ZombieBossHudSnapshot? {
        val b = activeBoss ?: return null
        val type = b.bossType ?: return null
        val maxVal = b.maxHp.roundToInt().coerceAtLeast(1)
        val curVal = b.hp.roundToInt().coerceIn(if (b.hp > 0f) 1 else 0, maxVal)
        val frac = bossBarFractionFor(b)
        return ZombieBossHudSnapshot(
            id = b.id,
            bossType = type,
            hp = curVal,
            maxHp = maxVal,
            hpFraction = frac,
            phase2 = b.bossPhase2 || frac <= type.phase2Threshold
        )
    }

    /** Неизменяемый список только напарников (локальный игрок полностью исключён по стабильному peerId). */
    fun coopTeammatesHudSnapshot(localPeerIdHint: String = ""): List<ZombieSquadMateHudState> {
        if (players.size <= 1) return emptyList()
        val myPeerId = localPeerIdHint.ifBlank { localPlayer.peerId }
        val result = ArrayList<ZombieSquadMateHudState>((players.size - 1).coerceAtLeast(1))
        for (i in players.indices) {
            val p = players[i]
            val isSelf = if (myPeerId.isNotBlank()) p.peerId == myPeerId else p.index == localPlayerIndex
            if (isSelf) continue
            val mHp = p.maxHp.coerceAtLeast(1)
            val cHp = p.hp.coerceIn(0, mHp)
            val mShield = max(p.maxShield.coerceAtLeast(1), p.shield)
            val cShield = p.shield.coerceIn(0, mShield)
            val qRevive = ((p.reviveProgress.coerceIn(0f, 1f) * 50f).roundToInt() / 50f)
            result.add(
                ZombieSquadMateHudState(
                    peerId = p.peerId.ifBlank { "p$i" },
                    slotNumber = i + 1,
                    name = p.name.ifBlank { "Боец ${i + 1}" },
                    playerClass = p.loadout.selectedClass,
                    hp = cHp,
                    maxHp = mHp,
                    shield = cShield,
                    maxShield = mShield,
                    alive = p.alive,
                    downed = p.downed,
                    bleedoutSec = ceil(p.bleedoutTimer).toInt().coerceAtLeast(0),
                    reviveProgress = qRevive
                )
            )
        }
        return result
    }

    init {
        initSoloPlayer(ZombieLoadout(), "Боец")
        resetMapObjects()
        wallHitCount = 0
        snapCameraToLocalPlayer()
    }

    private fun initSoloPlayer(loadout: ZombieLoadout, name: String) {
        players.clear()
        val spawns = mapLayout.playerSpawns
        val (sx, sy) = spawns.firstOrNull() ?: (WORLD_W * 0.5f to WORLD_H * 0.5f)
        val p = PlayerActor(0, "local", name, loadout, sx, sy)
        p.resetForMatch(sx, sy, isSolo = true)
        players.add(p)
        localPlayerIndex = 0
    }

    // ==================== Статистика, старт и управление ====================

    fun applyProfileStats(profile: ZombiePlayerProfile) {
        bestScore = profile.bestScore
        bestWave = profile.bestWave.coerceAtLeast(1)
        totalKillsAllTime = profile.totalKills.coerceAtLeast(0)
        autoAimEnabled = profile.autoAimEnabled
        setCameraZoom(profile.cameraZoom)
    }

    fun startNewRun(
        location: ZombieLocation = this.location,
        difficulty: ZombieDifficulty = this.difficulty,
        loadout: ZombieLoadout = localPlayer.loadout,
        playerName: String = localPlayer.name,
        seed: Long? = null
    ) {
        configureMatch(
            location = location,
            difficulty = difficulty,
            seed = seed,
            localLoadout = loadout,
            localName = playerName,
            localPeerId = "local",
            remotePlayers = emptyList(),
            isCoop = false,
            authoritativeHost = true
        )
    }

    fun configureMatch(
        location: ZombieLocation,
        difficulty: ZombieDifficulty,
        seed: Long? = null,
        localLoadout: ZombieLoadout,
        localName: String,
        localPeerId: String = "local",
        remotePlayers: List<RemotePlayerInit> = emptyList(),
        isCoop: Boolean = remotePlayers.isNotEmpty(),
        authoritativeHost: Boolean = true
    ) {
        if (seed != null) random = Random(seed)
        this.location = location
        this.difficulty = difficulty
        this.mapLayout = location.layout()
        this.isCoopMatch = isCoop
        this.isAuthoritativeHost = authoritativeHost

        status = ZombieGameStatus.RUNNING
        currentRunId++
        runGrantSeed = seed ?: (System.currentTimeMillis() xor (currentRunId shl 16))
        lastFallenPlayerIndex = -1
        lastDeathFinaleSnapshot = null
        score = 0
        killsThisRun = 0
        wave = 1
        strongboxesEarned = 0
        elapsedSec = 0f
        screenShake = 0f
        hurtFlash = 0f
        blastFlash = 0f
        hitStopTimer = 0f
        waveBreakTimer = 0f
        nextZombieId = 1
        nextPickupId = 1

        val spawns = mapLayout.playerSpawns
        players.clear()
        val allInits = listOf(RemotePlayerInit(localPeerId, localName, localLoadout.normalizedForClass())) +
            remotePlayers.map { it.copy(loadout = it.loadout.normalizedForClass()) }
        val solo = allInits.size == 1 && !isCoop
        allInits.take(4).forEachIndexed { idx, init ->
            val (sx, sy) = spawns[idx % spawns.size]
            val actor = PlayerActor(idx, init.peerId, init.name, init.loadout, sx, sy).apply {
                resetForMatch(sx, sy, isSolo = solo && difficulty == ZombieDifficulty.NORMAL)
                autoAimEnabled = localPlayerAutoAimOrDefault()
            }
            players.add(actor)
        }
        localPlayerIndex = 0

        zombies.clear()
        grenades.clear()
        bullets.clear()
        enemyProjectiles.clear()
        pickups.clear()
        activeFields.clear()
        activeTurrets.clear()
        hazardPools.clear()
        particles.clear()
        shockwaves.clear()
        decals.clear()
        gibs.clear()
        explosions.clear()
        dashGhosts.clear()
        popups.clear()
        bossCaseDrops.clear()
        earnedRunCases.clear()
        pendingNetEvents.clear()

        resetMapObjects()
        wallHitCount = 0
        recomputeViewport()
        snapCameraToLocalPlayer()
        starterCasePending = localLoadout.needsStarter
        setupWave(1)
    }

    private fun localPlayerAutoAimOrDefault(): Boolean =
        players.firstOrNull()?.autoAimEnabled ?: true

    private fun resetMapObjects() {
        barrels.clear()
        mapLayout.barrels.forEach { b ->
            barrels.add(BarrelEntity(b.id, b.x, b.y, b.kind))
        }
        vents.clear()
        mapLayout.vents.forEach { v ->
            vents.add(VentRuntime(v))
        }
        pads.clear()
        mapLayout.pads.forEach { p ->
            pads.add(PadRuntime(p))
        }
    }

    fun setCameraZoom(zoom: Float) {
        val clamped = zoom.takeIf { it.isFinite() }
            ?.coerceIn(ZOMBIE_CAMERA_ZOOM_MIN, ZOMBIE_CAMERA_ZOOM_MAX)
            ?: ZOMBIE_CAMERA_ZOOM_DEFAULT
        if (abs(cameraZoom - clamped) < 0.0005f) return
        cameraZoom = clamped
        recomputeViewport()
    }

    fun resetCameraZoomToBase() {
        setCameraZoom(ZOMBIE_CAMERA_ZOOM_BASE)
    }

    fun setViewportSize(widthPx: Float, heightPx: Float, compactPhone: Boolean = false) {
        if (widthPx <= 1f || heightPx <= 1f) return
        lastViewportWidthPx = widthPx
        lastViewportHeightPx = heightPx
        viewportCompact = compactPhone
        recomputeViewport()
    }

    private fun recomputeViewport() {
        val wPx = lastViewportWidthPx
        val hPx = lastViewportHeightPx
        if (wPx <= 1f || hPx <= 1f) return
        val rawAspect = (wPx / hPx).coerceIn(0.45f, 3.6f)
        val zoom = cameraZoom.coerceIn(ZOMBIE_CAMERA_ZOOM_MIN, ZOMBIE_CAMERA_ZOOM_MAX)
        val baseH = if (viewportCompact) 540f else 640f
        // При 100% масштаб не превышает ширину мира, поэтому регулировка 100%..135% плавно работает и на 21:9
        val baseVhAt100 = min(baseH, WORLD_W / rawAspect).coerceAtMost(WORLD_H)
        var vh = (baseVhAt100 / zoom).coerceAtMost(WORLD_H)
        var vw = vh * rawAspect
        // Сохраняем строгое соотношение сторон без растяжения (sx == sy) для 16:9, 16:10, 21:9 и любого окна
        if (vw > WORLD_W) {
            vw = WORLD_W
            vh = (vw / rawAspect).coerceAtMost(WORLD_H)
        }
        val minVw = if (viewportCompact) 320f else 420f
        if (vw < minVw) {
            vw = minVw.coerceAtMost(WORLD_W)
            vh = (vw / rawAspect).coerceAtMost(WORLD_H)
        }
        viewportW = vw
        viewportH = vh
        updateCamera(1f)
    }

    fun screenToWorld(normX: Float, normY: Float): Pair<Float, Float> {
        val nx = normX.coerceIn(0f, 1f)
        val ny = normY.coerceIn(0f, 1f)
        return (cameraRect.left + nx * cameraRect.width) to (cameraRect.top + ny * cameraRect.height)
    }

    fun aimAtNormalizedScreen(normX: Float, normY: Float, playerIndex: Int = localPlayerIndex) {
        val p = players.getOrNull(playerIndex) ?: return
        val (wx, wy) = screenToWorld(normX, normY)
        p.aimTargetX = wx
        p.aimTargetY = wy
        p.hasAimTarget = true
        val dx = wx - p.x
        val dy = wy - p.y
        val len = hypot(dx, dy)
        if (len > 1f) {
            p.aimInputX = dx / len
            p.aimInputY = dy / len
        }
    }

    // Курсор задаёт точку для гранаты и рывка. Автоогонь уступает мыши только на время ЛКМ.
    fun updateMouseAim(normX: Float, normY: Float, firing: Boolean) {
        val p = localPlayer
        aimAtNormalizedScreen(normX, normY)
        p.manualFiring = firing
        p.pointerAiming = firing || !p.autoAimEnabled
        if (!p.pointerAiming) {
            p.aimInputX = 0f
            p.aimInputY = 0f
        }
    }

    fun clearMouseAim() {
        val p = localPlayer
        p.pointerAiming = false
        p.hasAimTarget = false
        p.manualFiring = false
        p.aimInputX = 0f
        p.aimInputY = 0f
    }

    internal fun snapCameraToLocalPlayer() {
        updateCamera(1f)
    }

    internal fun updateCameraForDt(dt: Float) {
        if (dt <= 0f) return
        val alpha = (1f - exp(-dt * CAMERA_FOLLOW_RATE)).coerceIn(0f, 1f)
        updateCamera(alpha)
    }

    private fun updateCamera(lerpAlpha: Float) {
        val p = localPlayer
        val targetLeft = (p.x - viewportW * 0.5f).coerceIn(0f, max(0f, WORLD_W - viewportW))
        val targetTop = (p.y - viewportH * 0.5f).coerceIn(0f, max(0f, WORLD_H - viewportH))
        val a = lerpAlpha.coerceIn(0f, 1f)
        val nextLeft = cameraRect.left + (targetLeft - cameraRect.left) * a
        val nextTop = cameraRect.top + (targetTop - cameraRect.top) * a
        cameraRect = CameraRect(
            left = nextLeft.coerceIn(0f, max(0f, WORLD_W - viewportW)),
            top = nextTop.coerceIn(0f, max(0f, WORLD_H - viewportH)),
            width = viewportW,
            height = viewportH
        )
    }

    fun togglePause() {
        if (isCoopMatch) return // В кооперативе пауза не останавливает общую симуляцию
        when (status) {
            ZombieGameStatus.RUNNING -> {
                status = ZombieGameStatus.PAUSED
                clearStickInputs()
            }
            ZombieGameStatus.PAUSED -> status = ZombieGameStatus.RUNNING
            ZombieGameStatus.READY -> startNewRun()
            ZombieGameStatus.GAME_OVER -> Unit
        }
    }

    fun pause() {
        if (isCoopMatch) return
        if (status == ZombieGameStatus.RUNNING) {
            status = ZombieGameStatus.PAUSED
            clearStickInputs()
        }
    }

    fun clearStickInputs(playerIndex: Int = localPlayerIndex) {
        val p = players.getOrNull(playerIndex) ?: return
        p.moveInputX = 0f
        p.moveInputY = 0f
        p.aimInputX = 0f
        p.aimInputY = 0f
        p.manualFiring = false
        p.pointerAiming = false
        p.hasAimTarget = false
        if (playerIndex == localPlayerIndex) throwPreviewActive = false
    }

    fun selectSlot(slot: Int, playerIndex: Int = localPlayerIndex): Boolean {
        val p = players.getOrNull(playerIndex) ?: return false
        if (slot !in 0..2) return false
        val weapon = p.weaponAt(slot) ?: return false
        if (!weapon.isCompatibleWith(p.loadout.selectedClass)) return false
        if (p.magAmmo[slot] <= 0 && p.reserveAmmo[slot] == 0) return false
        if (p.currentSlot == slot) return true
        p.currentSlot = slot
        p.reloadTimer = 0f
        p.reloadingSlot = -1
        return true
    }

    fun cycleWeapon(delta: Int, playerIndex: Int = localPlayerIndex): Boolean {
        val p = players.getOrNull(playerIndex) ?: return false
        val step = if (delta >= 0) 1 else -1
        for (offset in 1..3) {
            val candidate = Math.floorMod(p.currentSlot + step * offset, 3)
            if (selectSlot(candidate, playerIndex)) return true
        }
        return false
    }

    fun ammoInMag(slot: Int = localPlayer.currentSlot, playerIndex: Int = localPlayerIndex): Int =
        players.getOrNull(playerIndex)?.magAmmo?.getOrNull(slot) ?: 0

    fun ammoReserve(slot: Int = localPlayer.currentSlot, playerIndex: Int = localPlayerIndex): Int =
        players.getOrNull(playerIndex)?.reserveAmmo?.getOrNull(slot) ?: 0

    fun giveAmmo(slot: Int, mag: Int, reserve: Int, playerIndex: Int = localPlayerIndex) {
        val p = players.getOrNull(playerIndex) ?: return
        if (slot !in 0..2) return
        p.magAmmo[slot] = mag.coerceAtLeast(0)
        p.reserveAmmo[slot] = reserve
    }

    private fun withinReviveRange(a: PlayerActor, b: PlayerActor): Boolean =
        hypot(a.x - b.x, a.y - b.y) <= REVIVE_RANGE

    fun findRevivableTeammate(playerIndex: Int = localPlayerIndex): PlayerActor? {
        val me = players.getOrNull(playerIndex) ?: return null
        if (!me.alive || me.downed) return null
        var best: PlayerActor? = null
        var bestDist = Float.MAX_VALUE
        for (other in players) {
            if (other === me || !other.alive || !other.downed) continue
            val d = hypot(other.x - me.x, other.y - me.y)
            if (d <= REVIVE_RANGE && d < bestDist) {
                bestDist = d
                best = other
            }
        }
        return best
    }

    fun earnedRunXp(coop: Boolean = isCoopMatch): Int {
        val p = localPlayer
        val participated = p.kills > 0 || p.xpEarned > 0 || p.creditsEarned > 0 ||
            wave > 1 || (!coop && score > 0)
        return if (participated) p.xpEarned + wave * 20 else 0
    }

    fun earnedRunCredits(coop: Boolean = isCoopMatch): Int {
        return if (earnedRunXp(coop) > 0) localPlayer.creditsEarned + wave * 12 else 0
    }

    fun triggerReload(playerIndex: Int = localPlayerIndex): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        val p = players.getOrNull(playerIndex) ?: return false
        if (!p.canReload()) return false
        val slot = p.currentSlot
        val w = p.weaponAt(slot) ?: return false
        val reloadDuration = (w.effectiveReloadSec(p.loadout.tierOf(w), p.loadout.weaponLevelOf(w)) / p.computeReloadMul())
            .coerceAtLeast(0.30f)
        p.reloadTimer = reloadDuration
        p.reloadTotalSec = reloadDuration
        p.reloadingSlot = slot
        return true
    }

    fun triggerDash(playerIndex: Int = localPlayerIndex): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        val p = players.getOrNull(playerIndex) ?: return false
        if (!p.alive || p.downed) return false
        if (p.dashTimer > 0f || p.dashCooldownTimer > 0f) return false

        val moveLen = hypot(p.moveInputX, p.moveInputY)
        if (moveLen > 0.15f) {
            p.dashDirX = p.moveInputX / moveLen
            p.dashDirY = p.moveInputY / moveLen
        } else {
            val dx = p.aimTargetX - p.x
            val dy = p.aimTargetY - p.y
            val angle = if (p.hasAimTarget && hypot(dx, dy) > 4f) atan2(dy, dx) else p.angle
            p.dashDirX = cos(angle)
            p.dashDirY = sin(angle)
        }
        p.dashTimer = DASH_DURATION_SEC
        p.dashCooldownTimer = p.computeDashCooldown()
        p.invulnTimer = max(p.invulnTimer, DASH_DURATION_SEC + 0.14f)
        if (playerIndex == localPlayerIndex) screenShake = max(screenShake, 0.22f)
        spawnParticles(p.x, p.y, 10, p.loadout.selectedClass.accentColor, 60f..190f)
        return true
    }

    fun triggerSkillQ(playerIndex: Int = localPlayerIndex): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        val p = players.getOrNull(playerIndex) ?: return false
        if (!p.alive || p.downed || p.skillQCooldown > 0f) return false

        val cls = p.loadout.selectedClass
        p.skillQCooldown = cls.activeSkillCd * p.computeSkillCdMul()
        p.skillQActiveTimer = cls.activeSkillDuration

        when (cls) {
            ZombieClass.ASSAULT -> {
                addPopup(p.x, p.y - 28f, "АДРЕНАЛИН!", cls.accentColor)
                spawnShockwave(p.x, p.y, 85f, cls.accentColor)
            }
            ZombieClass.MEDIC -> {
                activeFields.add(
                    ActiveFieldEntity(
                        kind = ActiveFieldKind.HEALING_FIELD,
                        x = p.x,
                        y = p.y,
                        radius = 110f,
                        life = cls.activeSkillDuration,
                        maxLife = cls.activeSkillDuration,
                        ownerIndex = p.index
                    )
                )
                p.acidSlowTimer = 0f
                addPopup(p.x, p.y - 28f, "БИО-ПОЛЕ!", cls.accentColor)
                spawnShockwave(p.x, p.y, 110f, cls.accentColor)
            }
            ZombieClass.HEAVY -> {
                p.shield = min(p.maxShield, p.shield + 75)
                addPopup(p.x, p.y - 28f, "БАСТИОН +75", cls.accentColor)
                spawnShockwave(p.x, p.y, 95f, cls.accentColor)
            }
        }
        return true
    }

    fun triggerSkillE(playerIndex: Int = localPlayerIndex): Boolean {
        val p = players.getOrNull(playerIndex) ?: return false
        val targetX: Float
        val targetY: Float
        if (p.hasAimTarget) {
            val dx = p.aimTargetX - p.x
            val dy = p.aimTargetY - p.y
            val dist = hypot(dx, dy).coerceAtMost(280f)
            val ang = if (dist > 0f) atan2(dy, dx) else p.angle
            targetX = (p.x + cos(ang) * dist).coerceIn(24f, WORLD_W - 24f)
            targetY = (p.y + sin(ang) * dist).coerceIn(24f, WORLD_H - 24f)
        } else {
            val ang = if (hypot(p.aimInputX, p.aimInputY) > 0.1f) atan2(p.aimInputY, p.aimInputX) else p.angle
            targetX = (p.x + cos(ang) * 185f).coerceIn(24f, WORLD_W - 24f)
            targetY = (p.y + sin(ang) * 185f).coerceIn(24f, WORLD_H - 24f)
        }
        return triggerSkillEAt(targetX, targetY, playerIndex)
    }

    /** Прицельный бросок/применение тактического навыка E в мировую точку без сбития правого стика. */
    fun triggerSkillEAt(worldTargetX: Float, worldTargetY: Float, playerIndex: Int = localPlayerIndex): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        val p = players.getOrNull(playerIndex) ?: return false
        if (!p.alive || p.downed || p.skillECooldown > 0f) return false

        val cls = p.loadout.selectedClass
        p.skillECooldown = cls.tacticalSkillCd * p.computeSkillCdMul()
        if (playerIndex == localPlayerIndex) throwPreviewActive = false

        val dx = worldTargetX - p.x
        val dy = worldTargetY - p.y
        val dist = hypot(dx, dy).coerceAtMost(280f)
        val ang = if (dist > 0.001f) atan2(dy, dx) else p.angle
        val targetX = (p.x + cos(ang) * dist).coerceIn(24f, WORLD_W - 24f)
        val targetY = (p.y + sin(ang) * dist).coerceIn(24f, WORLD_H - 24f)

        when (cls) {
            ZombieClass.ASSAULT -> {
                // Только штурмовик: бронебойные сквозные пули ровно на 5.0 с (определяется хостом по моменту выстрела)
                p.apAmmoTimer = ZombieClass.ASSAULT.tacticalSkillDuration
                spawnShockwave(p.x, p.y, 92f, AP_TRACER_COLOR)
                spawnParticles(p.x, p.y, 14, AP_TRACER_COLOR, 70f..210f)
                addPopup(p.x, p.y - 28f, "БРОНЕБОЙНЫЕ 5с!", AP_TRACER_COLOR)
            }
            ZombieClass.MEDIC -> {
                val radius = 140f
                val cryoSec = 4.0f + p.loadout.skillRank(1) * 0.4f
                activeFields.add(
                    ActiveFieldEntity(
                        kind = ActiveFieldKind.CRYO_ZONE,
                        x = targetX,
                        y = targetY,
                        radius = radius,
                        life = cryoSec,
                        maxLife = cryoSec,
                        ownerIndex = p.index
                    )
                )
                for (z in zombies) {
                    if (hypot(z.x - targetX, z.y - targetY) <= radius + z.radius) {
                        z.cryoTimer = max(z.cryoTimer, cryoSec)
                    }
                }
                spawnShockwave(targetX, targetY, radius, Color(0xFF38BDF8))
                spawnParticles(targetX, targetY, 20, Color(0xFF7DD3FC), 50f..210f)
                addPopup(targetX, targetY - 18f, "КРИО-БОМБА!", Color(0xFF38BDF8))
            }
            ZombieClass.HEAVY -> {
                val dmg = 22f + p.loadout.skillRank(1) * 6f
                activeTurrets.add(
                    ActiveTurretEntity(
                        x = p.x,
                        y = p.y,
                        angle = p.angle,
                        life = 10f,
                        maxLife = 10f,
                        damage = dmg,
                        ownerIndex = p.index
                    )
                )
                spawnShockwave(p.x, p.y, 70f, Color(0xFF38BDF8))
                addPopup(p.x, p.y - 26f, "ТУРЕЛЬ ГОТОВА", Color(0xFF38BDF8))
            }
        }
        return true
    }

    sealed class InteractionTarget {
        data class Revive(val ally: PlayerActor) : InteractionTarget()
        data class AmmoTerminal(val pad: PadRuntime) : InteractionTarget()
        data class TurretPad(val pad: PadRuntime, val canAfford: Boolean) : InteractionTarget()
    }

    fun findNearestReadyAmmoTerminal(fromX: Float, fromY: Float): PadRuntime? {
        var best: PadRuntime? = null
        var bestDist = Float.MAX_VALUE
        for (i in pads.indices) {
            val pad = pads[i]
            if (pad.def.kind != ZombiePadKind.AMMO_TERMINAL || pad.cooldownTimer > 0f) continue
            val d = hypot(pad.def.x - fromX, pad.def.y - fromY)
            if (d < bestDist) {
                bestDist = d
                best = pad
            }
        }
        return best
    }

    fun isLowOrEmptyReserve(playerIndex: Int = localPlayerIndex): Boolean {
        val p = players.getOrNull(playerIndex) ?: return false
        for (slot in 0..2) {
            val w = p.weaponAt(slot) ?: continue
            if (w.reserveMax < 0) continue
            val reserve = p.reserveAmmo[slot]
            val maxMag = p.maxMagFor(slot)
            if (reserve == 0 || (slot == p.currentSlot && reserve <= maxMag)) return true
        }
        return false
    }

    fun findInteractionTarget(playerIndex: Int = localPlayerIndex): InteractionTarget? {
        val p = players.getOrNull(playerIndex) ?: return null
        if (!p.alive || p.downed) return null
        val ally = findRevivableTeammate(playerIndex)
        if (ally != null) return InteractionTarget.Revive(ally)

        var bestPad: PadRuntime? = null
        var bestDist = Float.MAX_VALUE
        for (pad in pads) {
            if (pad.cooldownTimer > 0f) continue
            val d = hypot(p.x - pad.def.x, p.y - pad.def.y)
            if (d <= pad.def.radius + 28f && d < bestDist) {
                bestDist = d
                bestPad = pad
            }
        }
        val pad = bestPad ?: return null
        return when (pad.def.kind) {
            ZombiePadKind.AMMO_TERMINAL -> InteractionTarget.AmmoTerminal(pad)
            ZombiePadKind.TURRET_PAD -> InteractionTarget.TurretPad(
                pad = pad,
                canAfford = pad.def.costCredits == 0 || p.creditsEarned >= pad.def.costCredits
            )
        }
    }

    fun triggerInteract(playerIndex: Int = localPlayerIndex): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        val p = players.getOrNull(playerIndex) ?: return false
        if (!p.alive || p.downed) return false

        when (val target = findInteractionTarget(playerIndex)) {
            is InteractionTarget.Revive -> {
                p.interactRequested = true
                p.reviveBoostTimer = 1.25f
                return true
            }
            is InteractionTarget.AmmoTerminal -> {
                val pad = target.pad
                refillPlayerAmmo(p)
                pad.cooldownTimer = pad.def.cooldownSec
                addPopup(pad.def.x, pad.def.y - 22f, "БОЕЗАПАС ПОЛНЫЙ!", Color(0xFF4CC9F0))
                spawnShockwave(pad.def.x, pad.def.y, 75f, Color(0xFF4CC9F0))
                return true
            }
            is InteractionTarget.TurretPad -> {
                val pad = target.pad
                if (target.canAfford) {
                    if (pad.def.costCredits > 0) p.creditsEarned -= pad.def.costCredits
                    activeTurrets.add(
                        ActiveTurretEntity(
                            x = pad.def.x,
                            y = pad.def.y,
                            angle = p.angle,
                            life = 14f,
                            maxLife = 14f,
                            damage = 28f,
                            ownerIndex = p.index
                        )
                    )
                    pad.cooldownTimer = pad.def.cooldownSec
                    addPopup(pad.def.x, pad.def.y - 22f, "ТУРЕЛЬ АКТИВИРОВАНА", Color(0xFF38BDF8))
                    spawnShockwave(pad.def.x, pad.def.y, 85f, Color(0xFF38BDF8))
                    return true
                } else {
                    addPopup(pad.def.x, pad.def.y - 22f, "НУЖНО $${pad.def.costCredits}", Color(0xFFFBBF24))
                    return false
                }
            }
            null -> return false
        }
    }

    private fun refillPlayerAmmo(p: PlayerActor) {
        for (slot in 0..2) {
            val w = p.weaponAt(slot)
            if (w == null) {
                p.magAmmo[slot] = 0
                p.reserveAmmo[slot] = 0
            } else {
                val maxMag = p.maxMagFor(slot)
                p.magAmmo[slot] = maxMag
                p.reserveAmmo[slot] = if (w.reserveMax < 0) -1 else w.reserveMax
            }
        }
    }

    fun removePlayerByPeerId(peerId: String) {
        val idx = players.indexOfFirst { it.peerId == peerId }
        if (idx < 0 || idx == localPlayerIndex) return // Локального не удаляем
        players.removeAt(idx)
        players.forEachIndexed { i, p ->
            p.index = i
        }
        fun remapOwner(ownerIndex: Int): Int = when {
            ownerIndex == idx -> -1
            ownerIndex > idx -> ownerIndex - 1
            else -> ownerIndex
        }
        for (b in bullets) b.ownerIndex = remapOwner(b.ownerIndex)
        for (g in grenades) g.ownerIndex = remapOwner(g.ownerIndex)
        for (f in activeFields) f.ownerIndex = remapOwner(f.ownerIndex)
        for (t in activeTurrets) t.ownerIndex = remapOwner(t.ownerIndex)
        localPlayerIndex = when {
            localPlayerIndex == idx -> 0
            localPlayerIndex > idx -> localPlayerIndex - 1
            else -> localPlayerIndex
        }.coerceIn(0, (players.size - 1).coerceAtLeast(0))
    }

    // ==================== Волны и спавн ====================

    private fun setupWave(waveNum: Int) {
        wave = waveNum
        if (wave > bestWave) bestWave = wave
        val pCount = players.count { it.alive || it.downed }.coerceIn(1, 4)
        zombiesLeftToSpawn = if (waveNum == 1 && players.any { it.loadout.equippedWeapons.all { w -> w == null } }) {
            (3 + pCount).coerceIn(4, 7)
        } else {
            val baseCount = 8 + waveNum * 4 + (waveNum / 3) * 2
            (baseCount * (1f + 0.55f * (pCount - 1))).roundToInt()
        }
        spawnCooldown = 0.45f
        bossSpawnedThisWave = false
        val isBossWave = waveNum % 5 == 0
        waveBannerText = if (isBossWave) {
            val b = ZombieBossType.forWave(waveNum)
            "БОСС-ВОЛНА $waveNum: ${b.title.uppercase()}!"
        } else {
            "ВОЛНА $waveNum · ${location.title}"
        }
        waveBannerTimer = 2.4f
    }

    // ==================== Главный шаг симуляции (60 FPS) ====================

    fun step(rawDt: Float): List<ZombieSoundEvent> {
        if (status == ZombieGameStatus.PAUSED) {
            return emptyList()
        }
        val dt = rawDt.coerceIn(0f, 0.05f)
        val events = ArrayList<ZombieSoundEvent>(6)
        elapsedSec += dt

        screenShake = max(0f, screenShake - dt * 2.5f)
        hurtFlash = max(0f, hurtFlash - dt * 2.6f)
        blastFlash = max(0f, blastFlash - dt * 6.8f)
        if (waveBannerTimer > 0f) {
            waveBannerTimer = max(0f, waveBannerTimer - dt)
            if (waveBannerTimer == 0f) waveBannerText = null
        }

        // Короткий 40 мс микро хит-стоп после детонации гранаты/бочки (строго в соло, в коопе симуляция не стопорится)
        if (hitStopTimer > 0f && status == ZombieGameStatus.RUNNING && !isCoopMatch) {
            hitStopTimer = max(0f, hitStopTimer - dt)
            // Вспышка взрыва продолжает мягко развиваться даже во время стоп-кадра
            for (i in explosions.indices.reversed()) {
                explosions[i].age += dt * 0.45f
                if (explosions[i].age >= explosions[i].duration) explosions.removeAt(i)
            }
            return events
        }

        updateVisualEffects(dt)

        if (status != ZombieGameStatus.RUNNING) {
            return events
        }

        // Обновление клапанов локации и терминалов
        updateVentsAndPads(dt, events)
        updateActiveFields(dt, events)
        updateActiveTurrets(dt, events)
        updateHazardPools(dt, events)

        // Аура медика для команды
        val medicAuraBonus = computeTeamMedicAuraBonus()

        // 1. Обновление всех игроков (движение, прицел, перезарядка, стрельба, ранение/возрождение)
        for (p in players) {
            updatePlayer(p, dt, medicAuraBonus, events)
        }

        // 2. Авто-возрождение и канал возрождения в кооперативе
        updateCoopRevive(dt, events)

        // 3. Проверка поражения (в кооперативе — только когда нет ни одного боеспособного игрока)
        checkGameOver(events)
        if (status != ZombieGameStatus.RUNNING) {
            updateCameraForDt(dt)
            return events
        }

        // 4. Волны и спавн
        updateWaveSpawning(dt, events)

        // 5. Пули и попадания
        updateBullets(dt, events)
        updateGrenades(dt, events)

        // 6. Зомби и боссы
        updateZombies(dt, events)

        // 7. Вражеские снаряды
        updateEnemyProjectiles(dt, events)

        // 8. Лут
        updatePickups(dt, events)

        // 9. Повторная проверка поражения после атак зомби, снарядов и взрывов
        checkGameOver(events)

        updateCameraForDt(dt)
        return events
    }

    private fun computeTeamMedicAuraBonus(): Float {
        var best = 0f
        for (p in players) {
            if (p.alive && !p.downed && p.loadout.selectedClass == ZombieClass.MEDIC) {
                best = max(best, p.loadout.skillRank(0) * 0.03f)
            }
        }
        return best
    }

    private fun updatePlayer(
        p: PlayerActor,
        dt: Float,
        medicAuraBonus: Float,
        events: MutableList<ZombieSoundEvent>
    ) {
        if (!p.alive) return

        p.hurtFlash = max(0f, p.hurtFlash - dt * 2.8f)
        p.muzzleFlashTimer = max(0f, p.muzzleFlashTimer - dt)
        p.invulnTimer = max(0f, p.invulnTimer - dt)
        p.dashCooldownTimer = max(0f, p.dashCooldownTimer - dt)
        p.skillQCooldown = max(0f, p.skillQCooldown - dt)
        p.skillQActiveTimer = max(0f, p.skillQActiveTimer - dt)
        p.skillECooldown = max(0f, p.skillECooldown - dt)
        p.apAmmoTimer = max(0f, p.apAmmoTimer - dt)
        p.punchTimer = max(0f, p.punchTimer - dt)
        p.acidDamageTickTimer = max(0f, p.acidDamageTickTimer - dt)
        p.stimShotCooldown = max(0f, p.stimShotCooldown - dt)
        p.overdriveTimer = max(0f, p.overdriveTimer - dt)
        p.acidSlowTimer = max(0f, p.acidSlowTimer - dt)
        p.fireCooldown = max(0f, p.fireCooldown - dt)
        if (p.killingSpreeTimer > 0f) {
            p.killingSpreeTimer = max(0f, p.killingSpreeTimer - dt)
            if (p.killingSpreeTimer == 0f) p.killingSpreeStacks = 0
        }

        // Пассивная регенерация от ауры медика рядом
        if (!p.downed) {
            for (ally in players) {
                if (ally.alive && !ally.downed && ally.loadout.selectedClass == ZombieClass.MEDIC) {
                    val rank0 = ally.loadout.skillRank(0)
                    if (rank0 > 0 && hypot(ally.x - p.x, ally.y - p.y) <= 185f) {
                        val regen = rank0 * 2f * dt
                        if (p.hp < p.maxHp) {
                            // Аккумулируем через вероятность/долю
                            if (random.nextFloat() < regen) {
                                p.hp = min(p.maxHp, p.hp + 1)
                            }
                        }
                    }
                }
            }
        }

        // Состояние ранения (Downed)
        if (p.downed) {
            p.bleedoutTimer -= dt
            val len = hypot(p.moveInputX, p.moveInputY)
            if (len > 0.08f) {
                val spd = p.computeMoveSpeed() * min(1f, len)
                moveCircleWithObstacles(p.x, p.y, PLAYER_RADIUS, p.moveInputX / len * spd * dt, p.moveInputY / len * spd * dt) { nx, ny ->
                    p.x = nx; p.y = ny
                }
            }
            if (p.bleedoutTimer <= 0f) {
                p.downed = false
                p.alive = false
                p.lastDeathCause = ZombieDeathCause.BLEEDOUT
                lastFallenPlayerIndex = p.index
                addPopup(p.x, p.y - 24f, "${p.name} пал!", Color(0xFFFF3B5C))
            }
            return
        }

        // Перезарядка магазина
        if (p.reloadTimer > 0f) {
            p.reloadTimer = max(0f, p.reloadTimer - dt)
            if (p.reloadTimer == 0f && p.reloadingSlot in 0..2) {
                completeReload(p, p.reloadingSlot)
                p.reloadingSlot = -1
            }
        }

        // 1. Движение / Рывок
        if (p.dashTimer > 0f) {
            // Остаток последнего кадра не удлиняет рывок. Короткие шаги не дают проскочить стену.
            val dashDt = min(dt, p.dashTimer)
            p.dashTimer -= dashDt
            var distance = DASH_SPEED * dashDt
            while (distance > 0f) {
                val stride = min(distance, PLAYER_RADIUS * 0.75f)
                moveCircleWithObstacles(
                    p.x, p.y, PLAYER_RADIUS, p.dashDirX * stride, p.dashDirY * stride
                ) { nx, ny -> p.x = nx; p.y = ny }
                distance -= stride
            }
            if (dashGhosts.size < 14) {
                dashGhosts.add(DashGhost(p.x, p.y, p.angle, 0.22f, color = p.loadout.selectedClass.accentColor))
            }
        } else {
            val len = hypot(p.moveInputX, p.moveInputY)
            if (len > 0.06f) {
                val clamped = min(1f, len)
                val spd = p.computeMoveSpeed() * clamped
                moveCircleWithObstacles(
                    p.x, p.y, PLAYER_RADIUS,
                    p.moveInputX / len * spd * dt,
                    p.moveInputY / len * spd * dt
                ) { nx, ny -> p.x = nx; p.y = ny }
                p.walkPhase += dt * 11f * clamped
            }
        }

        // 2. Прицел и стрельба / удар кулаками
        val aimMag = hypot(p.aimInputX, p.aimInputY)
        var shouldShoot = false
        val unarmedNow = p.currentWeapon == null || !p.hasAnyFireableAmmo()
        if (aimMag > 0.18f) {
            p.angle = atan2(p.aimInputY, p.aimInputX)
            shouldShoot = if (p.pointerAiming) p.manualFiring else (p.manualFiring || aimMag > 0.30f)
        } else if (p.autoAimEnabled) {
            val helmet = p.armorPiece(ZombieArmorSlot.HELMET)
            val range = 460f + (helmet?.effectiveRadarBonus(p.armorLevel(ZombieArmorSlot.HELMET)) ?: 0f)
            val nearest = findBestAutoAimTarget(
                fromX = p.x,
                fromY = p.y,
                maxRange = range,
                bulletRadius = bulletRadiusFor(p.currentWeapon),
                preferredTargetId = p.lastAutoAimTargetId
            )
            if (nearest != null) {
                p.lastAutoAimTargetId = nearest.id
                p.angle = atan2(nearest.y - p.y, nearest.x - p.x)
                shouldShoot = if (unarmedNow) {
                    hypot(nearest.x - p.x, nearest.y - p.y) <= FIST_REACH + nearest.radius + 4f
                } else true
            } else {
                p.lastAutoAimTargetId = -1
                if (hypot(p.moveInputX, p.moveInputY) > 0.15f) {
                    p.angle = atan2(p.moveInputY, p.moveInputX)
                }
            }
        } else if (hypot(p.moveInputX, p.moveInputY) > 0.15f) {
            p.angle = atan2(p.moveInputY, p.moveInputX)
        }

        if (shouldShoot && p.fireCooldown <= 0f && p.reloadTimer <= 0f) {
            fireWeapon(p, events)
        }
    }

    private fun completeReload(p: PlayerActor, slot: Int) {
        if (p.weaponAt(slot) == null) return
        val maxMag = p.maxMagFor(slot)
        val cur = p.magAmmo[slot]
        val needed = (maxMag - cur).coerceAtLeast(0)
        if (needed == 0) return
        val reserve = p.reserveAmmo[slot]
        if (reserve < 0) {
            p.magAmmo[slot] = maxMag
        } else if (reserve > 0) {
            val take = min(needed, reserve)
            p.magAmmo[slot] = cur + take
            p.reserveAmmo[slot] = reserve - take
        }
    }

    private fun performFistAttack(p: PlayerActor, events: MutableList<ZombieSoundEvent>) {
        p.punchSide = if (p.punchSide >= 0) -1 else 1
        p.punchTimer = 0.20f
        p.fireCooldown = (FIST_COOLDOWN / p.computeFireRateMul()).coerceAtLeast(0.16f)
        p.shotsFired++

        val dirX = cos(p.angle)
        val dirY = sin(p.angle)
        val isApPunch = p.loadout.selectedClass == ZombieClass.ASSAULT && p.apAmmoTimer > 0f
        val apMul = if (isApPunch) 1f + p.loadout.skillRank(1) * 0.06f else 1f
        val dmg = FIST_BASE_DAMAGE * p.computeDamageMul(null) * apMul
        val critChance = p.computeCritChance(null)
        val hitOriginX = p.x + dirX * (PLAYER_RADIUS + 14f)
        val hitOriginY = p.y + dirY * (PLAYER_RADIUS + 14f)

        var hits = 0
        forEachDamageTarget { z ->
            if (hits >= 2) return@forEachDamageTarget
            val dx = z.x - p.x
            val dy = z.y - p.y
            val dist = hypot(dx, dy)
            val reach = FIST_REACH + z.radius
            if (dist > reach) return@forEachDamageTarget
            if (dist > 1f) {
                val dot = (dx * dirX + dy * dirY) / dist
                if (dot < FIST_ARC_COS) return@forEachDamageTarget
            }
            if (!hasLineOfSight(p.x, p.y, z.x, z.y, 0f, z.radius)) return@forEachDamageTarget
            hits++
            p.shotsHit++
            val nx = if (dist > 1f) dx / dist else dirX
            val ny = if (dist > 1f) dy / dist else dirY
            damageZombie(
                z = z,
                rawDamage = dmg,
                knockback = FIST_KNOCKBACK,
                dirX = nx,
                dirY = ny,
                critChance = critChance,
                isPiercing = isApPunch,
                isExplosive = false,
                isPlasmaBurn = false,
                stunSec = FIST_STUN_SEC,
                ownerIndex = p.index,
                events = events,
                ignoreArmor = isApPunch
            )
        }

        val fxCol = if (isApPunch) AP_TRACER_COLOR else p.loadout.selectedClass.accentColor
        spawnParticles(hitOriginX, hitOriginY, if (hits > 0) 7 else 3, fxCol, 45f..145f)
        if (hits == 0) {
            emitSound(ZombieSoundEvent.DASH, events, hitOriginX, hitOriginY)
        }
    }

    private fun fireWeapon(p: PlayerActor, events: MutableList<ZombieSoundEvent>) {
        var slot = p.currentSlot
        var weapon = p.weaponAt(slot)

        // Если текущий слот пуст или без патронов — пробуем переключиться на другой заряженный совместимый ствол
        if (weapon == null || (p.magAmmo[slot] <= 0 && p.reserveAmmo[slot] == 0)) {
            val altSlot = (0..2).firstOrNull { s ->
                val w = p.weaponAt(s)
                w != null && (p.magAmmo[s] > 0 || p.reserveAmmo[s] != 0)
            }
            if (altSlot != null) {
                p.currentSlot = altSlot
                slot = altSlot
                weapon = p.weaponAt(altSlot)
                if (p.index == localPlayerIndex && weapon != null) {
                    addPopup(p.x, p.y - 28f, "ПУСТО → ${weapon.shortTitle}", Color(0xFFFBBF24))
                }
            } else {
                // Полностью без оружия или все магазины пусты — бьём кулаками!
                performFistAttack(p, events)
                return
            }
        }

        val activeWeapon = weapon ?: run {
            performFistAttack(p, events)
            return
        }

        if (p.magAmmo[slot] <= 0) {
            if (p.reserveAmmo[slot] != 0) {
                if (triggerReload(p.index)) {
                    emitSound(ZombieSoundEvent.RELOAD, events, p.x, p.y)
                }
                return
            } else {
                performFistAttack(p, events)
                return
            }
        }

        p.magAmmo[slot] = max(0, p.magAmmo[slot] - 1)
        p.shotsFired++

        val tier = p.loadout.tierOf(activeWeapon)
        val lvl = p.loadout.weaponLevelOf(activeWeapon)
        p.fireCooldown = (activeWeapon.effectiveFireInterval(tier, lvl) / p.computeFireRateMul()).coerceAtLeast(0.045f)
        p.muzzleFlashTimer = 0.06f

        val barrelDist = PLAYER_RADIUS + 12f
        val muzzleX = p.x + cos(p.angle) * barrelDist
        val muzzleY = p.y + sin(p.angle) * barrelDist

        // Окно бронебойных пуль Штурмовика определяется хостом строго по моменту выстрела
        val isApShot = p.loadout.selectedClass == ZombieClass.ASSAULT && p.apAmmoTimer > 0f
        val apDmgMul = if (isApShot) 1f + p.loadout.skillRank(1) * 0.06f else 1f
        val damage = activeWeapon.effectiveDamage(tier, lvl) * p.computeDamageMul(activeWeapon) * apDmgMul
        val critChance = p.computeCritChance(activeWeapon)
        val canConcuss = p.loadout.selectedClass == ZombieClass.HEAVY &&
            p.loadout.skillRank(1) > 0 &&
            activeWeapon.isHeavyOrExplosive

        val bulletRadius = bulletRadiusFor(activeWeapon)
        val finalSpeed = if (isApShot) max(activeWeapon.bulletSpeed * 1.18f, 1080f) else activeWeapon.bulletSpeed
        val finalPierce = if (isApShot) max(activeWeapon.basePierce, 24) else activeWeapon.basePierce
        val finalColor = if (isApShot) AP_TRACER_COLOR else activeWeapon.tracerColor

        repeat(activeWeapon.pellets) {
            val spreadOffset = (random.nextFloat() - 0.5f) * 2f * activeWeapon.spreadRad
            val shotAngle = p.angle + spreadOffset
            bullets.add(
                BulletEntity(
                    x = muzzleX,
                    y = muzzleY,
                    prevX = muzzleX,
                    prevY = muzzleY,
                    vx = cos(shotAngle) * finalSpeed,
                    vy = sin(shotAngle) * finalSpeed,
                    damage = damage,
                    knockback = activeWeapon.knockback,
                    radius = bulletRadius,
                    pierceLeft = finalPierce,
                    blastRadius = activeWeapon.blastRadius,
                    isPlasmaBurn = activeWeapon.isPlasmaBurn,
                    critChance = critChance,
                    canConcuss = canConcuss,
                    ownerIndex = p.index,
                    color = finalColor,
                    isArmorPiercing = isApShot
                )
            )
        }

        if (activeWeapon.category == ZombieWeaponCategory.LAUNCHER || activeWeapon.category == ZombieWeaponCategory.SHOTGUN) {
            if (p.index == localPlayerIndex) screenShake = max(screenShake, if (activeWeapon.blastRadius > 0f) 0.25f else 0.14f)
        }

        spawnParticles(muzzleX, muzzleY, if (isApShot) 5 else 3, finalColor, 40f..160f)
        emitSound(activeWeapon.soundEvent, events, muzzleX, muzzleY)

        // Автоматическая перезарядка сразу после последнего патрона
        if (p.magAmmo[slot] <= 0 && p.reserveAmmo[slot] != 0) {
            if (triggerReload(p.index)) {
                emitSound(ZombieSoundEvent.RELOAD, events, p.x, p.y)
            }
        }
    }

    private fun updateCoopRevive(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (downedPlayer in players) {
            if (!downedPlayer.alive || !downedPlayer.downed) continue
            var bestReviver: PlayerActor? = null
            var bestSpeedMul = -1f
            for (ally in players) {
                if (ally === downedPlayer || !ally.alive || ally.downed) continue
                if (!withinReviveRange(ally, downedPlayer)) continue
                val medicBonus = if (ally.loadout.selectedClass == ZombieClass.MEDIC) {
                    0.40f + ally.loadout.skillRank(1) * 0.12f
                } else 0f
                val boost = if (ally.reviveBoostTimer > 0f || ally.interactRequested) 1.25f else 1.0f
                val speedMul = (1f + medicBonus) * boost
                if (speedMul > bestSpeedMul) {
                    bestSpeedMul = speedMul
                    bestReviver = ally
                }
            }
            if (bestReviver != null) {
                val medicBonus = if (bestReviver.loadout.selectedClass == ZombieClass.MEDIC) {
                    0.40f + bestReviver.loadout.skillRank(1) * 0.12f
                } else 0f
                val boosted = bestReviver.reviveBoostTimer > 0f || bestReviver.interactRequested
                val boost = if (boosted) 1.25f else 1.0f
                val speed = (1f + medicBonus) * boost / REVIVE_CHANNEL_SEC
                downedPlayer.reviveProgress = (downedPlayer.reviveProgress + speed * dt).coerceAtMost(1f)
                if (downedPlayer.reviveProgress >= 1f) {
                    downedPlayer.downed = false
                    downedPlayer.reviveProgress = 0f
                    downedPlayer.hp = max(1, (downedPlayer.maxHp * 0.45f).roundToInt())
                    downedPlayer.invulnTimer = 2.0f
                    if (bestReviver.loadout.selectedClass == ZombieClass.MEDIC) {
                        val extraShield = 35 + bestReviver.loadout.skillRank(1) * 8
                        downedPlayer.shield = min(downedPlayer.maxShield, downedPlayer.shield + extraShield)
                    }
                    bestReviver.reviveBoostTimer = 0f
                    bestReviver.interactRequested = false
                    addPopup(downedPlayer.x, downedPlayer.y - 26f, "ВОЗРОЖДЁН!", Color(0xFF2EE59D))
                    spawnShockwave(downedPlayer.x, downedPlayer.y, 90f, Color(0xFF2EE59D))
                    emitSound(ZombieSoundEvent.REVIVE, events, downedPlayer.x, downedPlayer.y)
                }
            } else {
                downedPlayer.reviveProgress = max(0f, downedPlayer.reviveProgress - dt * 0.4f)
            }
        }
        players.forEach { p ->
            if (p.reviveBoostTimer > 0f) {
                p.reviveBoostTimer = max(0f, p.reviveBoostTimer - dt)
            }
            p.interactRequested = p.reviveBoostTimer > 0f
        }
    }

    private fun checkGameOver(events: MutableList<ZombieSoundEvent>) {
        if (status != ZombieGameStatus.RUNNING) return
        val anyStanding = players.any { it.alive && !it.downed }
        if (!anyStanding) {
            // Снимаем компактный снимок финала ДО сброса флагов игроков и без расходования игрового RNG
            if (lastDeathFinaleSnapshot == null) {
                lastDeathFinaleSnapshot = captureDeathFinaleSnapshot()
            }
            players.forEach {
                it.downed = false
                it.alive = false
            }
            status = ZombieGameStatus.GAME_OVER
            if (score > bestScore) bestScore = score
            if (wave > bestWave) bestWave = wave
            totalKillsAllTime += killsThisRun
            emitSound(ZombieSoundEvent.GAME_OVER, events, localPlayer.x, localPlayer.y)
        }
    }

    private fun captureDeathFinaleSnapshot(): ZombieDeathFinaleSnapshot {
        // В кооперативе ориентируемся на последнего павшего при поражении команды
        val heroActor = players.getOrNull(lastFallenPlayerIndex)
            ?: players.firstOrNull { it.downed }
            ?: localPlayer

        val impX: Float
        val impY: Float
        if (!heroActor.lastHitFromX.isNaN() && !heroActor.lastHitFromY.isNaN()) {
            val dx = heroActor.x - heroActor.lastHitFromX
            val dy = heroActor.y - heroActor.lastHitFromY
            val d = hypot(dx, dy)
            if (d > 1f) {
                impX = dx / d
                impY = dy / d
            } else {
                impX = -cos(heroActor.angle)
                impY = -sin(heroActor.angle)
            }
        } else {
            impX = -cos(heroActor.angle)
            impY = -sin(heroActor.angle)
        }

        val nearby = ArrayList<FinaleZombieSnapshot>(12)
        for (i in zombies.indices) {
            val z = zombies[i]
            if (z.dead || z.hp <= 0f) continue
            if (hypot(z.x - heroActor.x, z.y - heroActor.y) > 360f) continue
            nearby.add(
                FinaleZombieSnapshot(
                    id = z.id,
                    kind = z.kind,
                    bossType = z.bossType,
                    eliteMod = z.eliteMod,
                    x = z.x,
                    y = z.y,
                    angle = z.angle,
                    radius = z.radius,
                    walkPhase = z.walkPhase,
                    hp = z.hp,
                    maxHp = z.maxHp,
                    attackPhase = z.attackPhase,
                    attackKind = z.attackKind,
                    attackSide = z.attackSide,
                    attackProgress = z.attackProgress,
                    cryoTimer = z.cryoTimer,
                    burnTimer = z.burnTimer
                )
            )
        }
        nearby.sortBy { hypot(it.x - heroActor.x, it.y - heroActor.y) }
        val cappedNearby = if (nearby.size > 10) nearby.subList(0, 10).toList() else nearby

        // Стабильный seed события (не расходует игровой random!)
        var hSeed = currentRunId * 0x9E3779B97F4A7C15UL.toLong()
        hSeed = hSeed xor (wave.toLong() * 31L + score.toLong() * 131L)
        hSeed = hSeed xor ((heroActor.x.toInt().toLong() shl 16) xor heroActor.y.toInt().toLong())
        hSeed = hSeed xor (heroActor.lastHitAttackerId.toLong() * 2654435761L)
        for (i in 0 until min(4, cappedNearby.size)) {
            hSeed = hSeed * 31L + cappedNearby[i].id.toLong()
        }

        val weapon = heroActor.currentWeapon
        val heroSnap = FallenHeroSnapshot(
            peerId = heroActor.peerId,
            name = heroActor.name,
            isLocal = heroActor.index == localPlayerIndex,
            cls = heroActor.loadout.selectedClass,
            weapon = weapon,
            weaponTier = weapon?.let { heroActor.loadout.tierOf(it) } ?: ZombieItemTier.STANDARD,
            x = heroActor.x,
            y = heroActor.y,
            angle = heroActor.angle,
            walkPhase = heroActor.walkPhase,
            impulseDirX = impX,
            impulseDirY = impY,
            cause = heroActor.lastDeathCause,
            killerZombieId = heroActor.lastHitAttackerId
        )

        return ZombieDeathFinaleSnapshot(
            runId = currentRunId,
            eventSeed = hSeed,
            location = location,
            hero = heroSnap,
            initialCamera = cameraRect,
            nearbyZombies = cappedNearby,
            isCoopMatch = isCoopMatch
        )
    }

    private fun updateWaveSpawning(dt: Float, events: MutableList<ZombieSoundEvent>) {
        if (waveBreakTimer > 0f) {
            waveBreakTimer = max(0f, waveBreakTimer - dt)
            if (waveBreakTimer == 0f) {
                setupWave(wave + 1)
            } else if (waveBreakTimer <= 2.25f) {
                val sec = waveBreakTimer.toInt() + 1
                waveBannerText = "ВОЛНА ${wave + 1} ЧЕРЕЗ ${sec}с"
                waveBannerTimer = max(waveBannerTimer, 0.35f)
            }
            return
        }

        if (zombiesLeftToSpawn > 0) {
            spawnCooldown -= dt
            val pCount = players.count { it.alive || it.downed }.coerceIn(1, 4)
            val maxOnScreen = (14 + wave * 3 + (pCount - 1) * 4).coerceAtMost(MAX_ACTIVE_ZOMBIES)
            if (spawnCooldown <= 0f && zombies.size < maxOnScreen) {
                spawnWaveZombie(events)
                zombiesLeftToSpawn--
                spawnCooldown = (0.92f - wave * 0.045f - (pCount - 1) * 0.06f).coerceIn(0.20f, 0.92f)
            }
        } else if (zombies.isEmpty()) {
            // Only Normal restores fallen players. On harder modes a teammate must help before bleedout.
            for (p in players) {
                if (!p.alive || p.downed) {
                    if (difficulty != ZombieDifficulty.NORMAL) continue
                    p.alive = true
                    p.downed = false
                    p.reviveProgress = 0f
                    p.hp = max(1, (p.maxHp * 0.50f).roundToInt())
                    p.invulnTimer = 2.0f
                } else if (p.hp < p.maxHp) {
                    val heal = max(8, (p.maxHp * 0.15f).roundToInt())
                    p.hp = min(p.maxHp, p.hp + heal)
                    addPopup(p.x, p.y - 24f, "+$heal HP", Color(0xFF2EE59D))
                }
            }
            score = (score + (wave * 75 * difficulty.rewardMul).roundToInt()).coerceAtMost(ZOMBIE_MAX_LEADERBOARD_SCORE)
            if (score > bestScore) bestScore = score
            emitSound(ZombieSoundEvent.WAVE_CLEAR, events, localPlayer.x, localPlayer.y)
            if (wave == 1) grantStarterCase()
            waveBreakTimer = 3.0f
            waveBannerText = "ВОЛНА $wave ПРОЙДЕНА!"
            waveBannerTimer = 2.6f
        }
    }

    private fun spawnWaveZombie(events: MutableList<ZombieSoundEvent>) {
        val spawns = mapLayout.enemySpawns
        val (sx, sy) = spawns[random.nextInt(spawns.size)]
        val jitterX = (sx + (random.nextFloat() - 0.5f) * 32f).coerceIn(28f, WORLD_W - 28f)
        val jitterY = (sy + (random.nextFloat() - 0.5f) * 32f).coerceIn(28f, WORLD_H - 28f)

        val pCount = players.count { it.alive || it.downed }.coerceIn(1, 4)
        val hpScale = (1f + (wave - 1) * 0.16f) * (1f + 0.35f * (pCount - 1)) * difficulty.hpMul
        val spdScale = (1f + min(0.40f, (wave - 1) * 0.025f)) * difficulty.speedMul

        if (!bossSpawnedThisWave && wave % 5 == 0) {
            bossSpawnedThisWave = true
            val bossType = ZombieBossType.forWave(wave)
            val bossHp = bossType.baseHp * hpScale
            var bx = jitterX
            var by = jitterY
            resolveCircleAgainstObstacles(bx, by, bossType.radius) { rx, ry -> bx = rx; by = ry }
            zombies.add(
                ZombieEntity(
                    id = nextZombieId++,
                    x = bx,
                    y = by,
                    kind = if (bossType.isMiniBoss) ZombieKind.SHAMBLER else ZombieKind.RIOT_SHIELD,
                    bossType = bossType,
                    hp = bossHp,
                    maxHp = bossHp,
                    baseSpeed = bossType.baseSpeed * spdScale,
                    radius = bossType.radius,
                    attackCooldown = 1.6f,
                    secondaryCooldown = 4.2f
                )
            )
            emitSound(ZombieSoundEvent.BOSS_ROAR, events, bx, by)
            return
        }

        val kind = pickZombieKindForWave(wave)
        val eliteMod = if (wave >= 4 && random.nextFloat() < (0.06f + wave * 0.01f).coerceAtMost(0.24f)) {
            val mods = listOf(
                ZombieEliteMod.FRENZIED,
                ZombieEliteMod.ARMORED,
                ZombieEliteMod.REGENERATING,
                ZombieEliteMod.EXTRA_FAST
            )
            mods[random.nextInt(mods.size)]
        } else {
            ZombieEliteMod.NONE
        }

        val eliteHpMul = if (eliteMod != ZombieEliteMod.NONE) 1.55f else 1.0f
        val eliteSpdMul = if (eliteMod == ZombieEliteMod.EXTRA_FAST) 1.35f else 1.0f
        val wave1Scale = if (wave == 1) 0.78f else 1.0f
        val hp = kind.baseHp * wave1Scale * hpScale * eliteHpMul

        val zRadius = kind.radius * if (eliteMod != ZombieEliteMod.NONE) 1.12f else 1.0f
        var zx = jitterX
        var zy = jitterY
        resolveCircleAgainstObstacles(zx, zy, zRadius) { rx, ry -> zx = rx; zy = ry }
        zombies.add(
            ZombieEntity(
                id = nextZombieId++,
                x = zx,
                y = zy,
                kind = kind,
                eliteMod = eliteMod,
                hp = hp,
                maxHp = hp,
                baseSpeed = kind.baseSpeed * spdScale * eliteSpdMul,
                radius = zRadius,
                walkPhase = random.nextFloat() * 6.283f,
                attackCooldown = 1.4f + random.nextFloat() * 1.1f,
                secondaryCooldown = 4.0f + random.nextFloat() * 2.5f,
                attackSide = random.nextInt(2),
                meleeCooldown = random.nextFloat() * 0.24f
            )
        )
    }

    private fun pickZombieKindForWave(w: Int): ZombieKind {
        val roll = random.nextFloat()
        return when {
            w <= 1 -> if (roll < 0.72f) ZombieKind.SHAMBLER else ZombieKind.RUNNER
            w == 2 -> when {
                roll < 0.48f -> ZombieKind.SHAMBLER
                roll < 0.78f -> ZombieKind.RUNNER
                else -> ZombieKind.SPITTER
            }
            w == 3 -> when {
                roll < 0.35f -> ZombieKind.SHAMBLER
                roll < 0.60f -> ZombieKind.RUNNER
                roll < 0.80f -> ZombieKind.SPITTER
                else -> ZombieKind.BLOATER
            }
            w <= 5 -> when {
                roll < 0.25f -> ZombieKind.SHAMBLER
                roll < 0.46f -> ZombieKind.RUNNER
                roll < 0.62f -> ZombieKind.SPITTER
                roll < 0.78f -> ZombieKind.BLOATER
                roll < 0.91f -> ZombieKind.RIOT_SHIELD
                else -> ZombieKind.STALKER
            }
            else -> when {
                roll < 0.20f -> ZombieKind.SHAMBLER
                roll < 0.38f -> ZombieKind.RUNNER
                roll < 0.52f -> ZombieKind.SPITTER
                roll < 0.66f -> ZombieKind.BLOATER
                roll < 0.79f -> ZombieKind.RIOT_SHIELD
                roll < 0.91f -> ZombieKind.STALKER
                else -> ZombieKind.NECRO_SPAWNER
            }
        }
    }

    fun spawnDebugZombie(
        kind: ZombieKind,
        x: Float,
        y: Float,
        bossType: ZombieBossType? = null,
        eliteMod: ZombieEliteMod = ZombieEliteMod.NONE,
        hpOverride: Float? = null
    ): ZombieEntity {
        val hp = hpOverride ?: (bossType?.baseHp ?: kind.baseHp)
        val z = ZombieEntity(
            id = nextZombieId++,
            x = x,
            y = y,
            kind = kind,
            bossType = bossType,
            eliteMod = eliteMod,
            hp = hp,
            maxHp = hp,
            baseSpeed = bossType?.baseSpeed ?: kind.baseSpeed,
            radius = bossType?.radius ?: kind.radius
        )
        zombies.add(z)
        return z
    }

    // ==================== Пули, коллизии, взрывы и урон ====================

    // Взрыв толстяка может вызвать ещё один взрыв прямо внутри обработки попадания.
    // До завершения внешнего прохода индексы стабильны, мёртвые цели уже недоступны.
    private inline fun forEachDamageTarget(hit: (ZombieEntity) -> Unit) {
        val killsBefore = killsThisRun
        damagePassDepth++
        try {
            for (i in zombies.indices.reversed()) {
                val target = zombies[i]
                if (!target.dead) hit(target)
            }
        } finally {
            damagePassDepth--
            if (damagePassDepth == 0 && killsThisRun != killsBefore) {
                zombies.removeAll { it.dead }
            }
        }
    }

    private fun updateBullets(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in bullets.indices.reversed()) {
            val b = bullets[i]
            b.prevX = b.x
            b.prevY = b.y
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt

            if (b.life <= 0f || b.x < 0f || b.x > WORLD_W || b.y < 0f || b.y > WORLD_H) {
                if (b.blastRadius > 0f) {
                    detonateArea(b.x, b.y, b.blastRadius, b.damage, if (b.canConcuss) 0.75f else 0.3f, b.ownerIndex, b.color, isHeavyGrenade = false, events = events)
                    emitSound(ZombieSoundEvent.EXPLOSION, events, b.x, b.y)
                }
                bullets.removeAt(i)
                continue
            }

            // Столкновение с препятствиями
            var hitWall = false
            for (obs in mapLayout.obstacles) {
                if (!obs.blocksBullets) continue
                if (circleIntersectsRect(b.x, b.y, b.radius, obs)) {
                    hitWall = true
                    break
                }
            }
            if (hitWall) {
                wallHitCount++
                if (b.blastRadius > 0f) {
                    detonateArea(b.x, b.y, b.blastRadius, b.damage, if (b.canConcuss) 0.75f else 0.3f, b.ownerIndex, b.color, isHeavyGrenade = false, events = events)
                    emitSound(ZombieSoundEvent.EXPLOSION, events, b.x, b.y)
                } else {
                    spawnParticles(b.x, b.y, 4, Color(0xFFFFE082), 40f..130f)
                }
                bullets.removeAt(i)
                continue
            }

            // Столкновение с взрывными бочками
            var hitBarrel = false
            for (barrel in barrels) {
                if (!barrel.intact) continue
                if (hypot(b.x - barrel.x, b.y - barrel.y) <= b.radius + barrel.radius) {
                    barrel.hp -= b.damage
                    hitBarrel = true
                    spawnParticles(b.x, b.y, 5, Color(0xFFFFAB40), 50f..150f)
                    if (barrel.hp <= 0f) {
                        detonateBarrel(barrel, b.ownerIndex, events)
                    }
                    break
                }
            }
            if (hitBarrel && b.remainingPierces <= 0) {
                bullets.removeAt(i)
                continue
            }

            // Попадания по зомби
            var bulletConsumed = false
            forEachDamageTarget { z ->
                if (bulletConsumed || z.id in b.hitIds) return@forEachDamageTarget
                val hitDist = z.radius + b.radius + 2f
                if (segmentIntersectsCircle(b.prevX, b.prevY, b.x, b.y, z.x, z.y, hitDist)) {
                    b.hitIds.add(z.id)
                    players.getOrNull(b.ownerIndex)?.let { it.shotsHit++ }

                    if (b.blastRadius > 0f) {
                        detonateArea(
                            x = b.x,
                            y = b.y,
                            radius = b.blastRadius,
                            damage = b.damage,
                            stunSec = if (b.canConcuss) 0.85f else 0.35f,
                            ownerIndex = b.ownerIndex,
                            color = b.color,
                            isHeavyGrenade = false,
                            events = events
                        )
                        emitSound(ZombieSoundEvent.EXPLOSION, events, b.x, b.y)
                        bulletConsumed = true
                    } else {
                        val isPiercing = b.pierceLeft > 0 || b.isArmorPiercing
                        val bLen = hypot(b.vx, b.vy).coerceAtLeast(1f)
                        val dirX = b.vx / bLen
                        val dirY = b.vy / bLen
                        damageZombie(
                            z = z,
                            rawDamage = b.damage,
                            knockback = b.knockback,
                            dirX = dirX,
                            dirY = dirY,
                            critChance = b.critChance,
                            isPiercing = isPiercing,
                            isExplosive = false,
                            isPlasmaBurn = b.isPlasmaBurn,
                            stunSec = if (b.canConcuss) 0.60f else 0f,
                            ownerIndex = b.ownerIndex,
                            events = events,
                            ignoreArmor = b.isArmorPiercing
                        )
                        if (b.isArmorPiercing) {
                            spawnParticles(z.x, z.y, 4, AP_TRACER_COLOR, 70f..190f)
                        }
                        if (b.remainingPierces <= 0) {
                            bulletConsumed = true
                        } else {
                            b.remainingPierces--
                        }
                    }
                }
            }
            if (bulletConsumed) bullets.removeAt(i)
        }
    }

    // Гость только интерполирует полёт. Урон и событие взрыва создаёт хост.
    internal fun updateGrenades(dt: Float, events: MutableList<ZombieSoundEvent>?) {
        for (i in grenades.indices.reversed()) {
            val g = grenades[i]
            val end = min(FragGrenade.FUSE, g.age + dt.coerceIn(0f, 0.05f))
            // Не более шести подшагов за кадр, даже после долгой паузы.
            val steps = kotlin.math.ceil((end - g.age) * 120f).toInt().coerceIn(1, 6)
            val start = g.age
            for (step in 1..steps) {
                val next = if (step == steps) end else start + (end - start) * step / steps
                val travel = FragGrenade.travelTime(next) - FragGrenade.travelTime(g.age)
                g.age = next
                val nx = g.x + g.vx * travel
                val ny = g.y + g.vy * travel
                if (grenadeBlocked(nx, g.y, g.height)) g.vx *= -0.52f else g.x = nx
                if (grenadeBlocked(g.x, ny, g.height)) g.vy *= -0.52f else g.y = ny
            }
            if (g.age >= FragGrenade.FUSE) {
                grenades.removeAt(i)
                if (events != null) {
                    emitSound(ZombieSoundEvent.EXPLOSION, events, g.x, g.y)
                    detonateArea(g.x, g.y, FragGrenade.RADIUS, g.damage, 0.90f, g.ownerIndex, Color(0xFFFF6A1A), isHeavyGrenade = true, events = events)
                }
            }
        }
    }

    private fun grenadeBlocked(x: Float, y: Float, height: Float): Boolean {
        if (x < 8f || y < 8f || x > WORLD_W - 8f || y > WORLD_H - 8f) return true
        for (obs in mapLayout.obstacles) {
            val low = obs.kind == ZombieObstacleKind.SANDBAG || obs.kind == ZombieObstacleKind.JERSEY_BARRIER
            if (low && height > 12f) continue
            if (circleIntersectsRect(x, y, 5f, obs)) return true
        }
        return false
    }

    internal fun spawnVisualExplosion(
        x: Float,
        y: Float,
        radius: Float,
        color: Color,
        isHeavyGrenade: Boolean = true,
        applyCameraImpact: Boolean = true
    ) {
        if (explosions.size >= MAX_EXPLOSIONS) explosions.removeAt(0)
        explosions.add(
            ExplosionEffectEntity(
                x = x,
                y = y,
                maxRadius = radius,
                age = 0f,
                duration = if (isHeavyGrenade) 0.72f else 0.56f,
                isHeavyGrenade = isHeavyGrenade,
                coreColor = Color(0xFFFFF8DC),
                fireColor = color,
                seed = (x.toInt() * 73856093) xor (y.toInt() * 19349663) xor (elapsedSec * 100f).toInt()
            )
        )
        // Двойная ударная волна: быстрая сверхзвуковая белая + тяжёлая огненно-пылевая
        spawnShockwave(x, y, radius * 1.18f, Color(0xFFFFF4D2), life = if (isHeavyGrenade) 0.24f else 0.20f)
        spawnShockwave(x, y, radius * 1.02f, color, life = if (isHeavyGrenade) 0.44f else 0.34f)

        val fxScale = if (reducedEffects) 0.55f else 1.0f
        val sparkCount = ((if (isHeavyGrenade) 26 else 16) * fxScale).roundToInt().coerceAtLeast(8)
        val smokeCount = ((if (isHeavyGrenade) 14 else 8) * fxScale).roundToInt().coerceAtLeast(4)
        // Раскалённые осколки и огненные брызги
        spawnParticles(x, y, sparkCount, Color(0xFFFFB03A), 130f..420f)
        spawnParticles(x, y, (sparkCount / 2).coerceAtLeast(4), Color(0xFFFFF3C4), 180f..480f)
        // Густой тёмный дым и сажа
        spawnParticles(x, y, smokeCount, Color(0xFF252221), 32f..125f)
        // Рваная обугленная воронка-кратер на полу
        addDecal(x, y, radius * (if (isHeavyGrenade) 0.56f else 0.46f), Color(0xFF141110), isCrater = true)

        if (applyCameraImpact) {
            val distToLocal = hypot(localPlayer.x - x, localPlayer.y - y)
            val prox = (1f - max(0f, distToLocal - 260f) / 560f).coerceIn(0.45f, 1.0f)
            val shakeBoost = (if (isHeavyGrenade) 0.96f else 0.72f) * prox
            screenShake = max(screenShake, shakeBoost)
            if (!reducedEffects) {
                blastFlash = max(blastFlash, (if (isHeavyGrenade) 0.22f else 0.13f) * prox)
            }
        }
    }

    private fun detonateArea(
        x: Float,
        y: Float,
        radius: Float,
        damage: Float,
        stunSec: Float,
        ownerIndex: Int,
        color: Color,
        isHeavyGrenade: Boolean = false,
        events: MutableList<ZombieSoundEvent>? = null
    ) {
        val isLocalImpact = ownerIndex == localPlayerIndex || hypot(localPlayer.x - x, localPlayer.y - y) < 420f
        spawnVisualExplosion(x, y, radius, color, isHeavyGrenade = isHeavyGrenade, applyCameraImpact = isLocalImpact)

        val targetEvents = events ?: scratchEvents.also { it.clear() }
        forEachDamageTarget { z ->
            val d = hypot(z.x - x, z.y - y)
            if (d <= radius + z.radius) {
                val falloff = (1f - (d / (radius + z.radius)) * 0.45f).coerceIn(0.45f, 1.0f)
                val dx = if (d > 1f) (z.x - x) / d else 1f
                val dy = if (d > 1f) (z.y - y) / d else 0f
                damageZombie(
                    z = z,
                    rawDamage = damage * falloff,
                    knockback = (if (isHeavyGrenade) 360f else 260f) * falloff,
                    dirX = dx,
                    dirY = dy,
                    critChance = if (isHeavyGrenade) 0.14f else 0.08f,
                    isPiercing = true,
                    isExplosive = true,
                    isPlasmaBurn = false,
                    stunSec = stunSec,
                    ownerIndex = ownerIndex,
                    events = targetEvents
                )
            }
        }

        // Короткий 40 мс хит-стоп ПОСЛЕ нанесения урона и событий детонации (только в соло!)
        if (!isCoopMatch && isLocalImpact && !reducedEffects) {
            hitStopTimer = max(hitStopTimer, if (isHeavyGrenade) 0.042f else 0.026f)
        }
    }

    private fun detonateBarrel(barrel: BarrelEntity, ownerIndex: Int, events: MutableList<ZombieSoundEvent>) {
        if (!barrel.intact) return
        barrel.intact = false
        barrel.hp = 0f

        when (barrel.kind) {
            ZombieBarrelKind.EXPLOSIVE -> {
                emitSound(ZombieSoundEvent.EXPLOSION, events, barrel.x, barrel.y)
                detonateArea(barrel.x, barrel.y, 118f, 220f, 0.7f, ownerIndex, Color(0xFFFF6B35), isHeavyGrenade = true, events = events)
                for (p in players) {
                    if (p.alive && !p.downed && hypot(p.x - barrel.x, p.y - barrel.y) <= 85f) {
                        damagePlayer(p, 18, events, sourceX = barrel.x, sourceY = barrel.y, cause = ZombieDeathCause.EXPLOSION)
                    }
                }
            }
            ZombieBarrelKind.CRYO -> {
                spawnShockwave(barrel.x, barrel.y, 125f, Color(0xFF38BDF8))
                spawnParticles(barrel.x, barrel.y, 22, Color(0xFF7DD3FC), 70f..230f)
                forEachDamageTarget { z ->
                    val d = hypot(z.x - barrel.x, z.y - barrel.y)
                    if (d <= 125f + z.radius) {
                        z.cryoTimer = max(z.cryoTimer, 4.5f)
                        val dx = if (d > 1f) (z.x - barrel.x) / d else 1f
                        val dy = if (d > 1f) (z.y - barrel.y) / d else 0f
                        damageZombie(z, 65f, 90f, dx, dy, 0f, isPiercing = true, isExplosive = true, isPlasmaBurn = false, stunSec = 0.35f, ownerIndex = ownerIndex, events = events)
                    }
                }
            }
        }
    }

    private fun bloodPrimaryFor(kind: ZombieKind?, bossType: ZombieBossType?): Color = when {
        bossType == ZombieBossType.REGURGITATOR || kind == ZombieKind.BLOATER || kind == ZombieKind.SPITTER -> Color(0xFF7A141D)
        kind == ZombieKind.NECRO_SPAWNER -> Color(0xFF62112B)
        else -> Color(0xFFA8141E)
    }

    private fun bloodAccentFor(kind: ZombieKind?, bossType: ZombieBossType?): Color = when {
        bossType == ZombieBossType.REGURGITATOR || kind == ZombieKind.BLOATER || kind == ZombieKind.SPITTER -> Color(0xFF8CA82F)
        kind == ZombieKind.NECRO_SPAWNER -> Color(0xFF7E22CE)
        else -> Color(0xFFDC2626)
    }

    private fun bloodStainFor(kind: ZombieKind?, bossType: ZombieBossType?): Color = when {
        bossType == ZombieBossType.REGURGITATOR || kind == ZombieKind.BLOATER || kind == ZombieKind.SPITTER -> Color(0xFF282B14)
        kind == ZombieKind.NECRO_SPAWNER -> Color(0xFF221026)
        else -> Color(0xFF3A0A0E)
    }

    private fun bloodPrimaryFor(z: ZombieEntity): Color = bloodPrimaryFor(z.kind, z.bossType)

    private fun bloodAccentFor(z: ZombieEntity): Color = bloodAccentFor(z.kind, z.bossType)

    private fun bloodStainFor(z: ZombieEntity): Color = bloodStainFor(z.kind, z.bossType)

    /**
     * Разовый всплеск частиц крови/кислоты и пятно на полу при убийстве зомби на клиенте гостя
     * (аналогичен эффекту на хосте, не зависит от звука и работает даже после удаления сущности).
     */
    internal fun spawnClientZombieDeathSplash(
        x: Float,
        y: Float,
        kind: ZombieKind? = null,
        bossType: ZombieBossType? = null,
        radius: Float = 15f,
        densityScale: Float = 1f
    ) {
        val isBoss = bossType != null
        val burstColor = bloodPrimaryFor(kind, bossType)
        val accentColor = bloodAccentFor(kind, bossType)
        val stainColor = bloodStainFor(kind, bossType)
        val scale = densityScale.coerceIn(0.40f, 1f)

        val mainCount = (when {
            isBoss -> if (reducedEffects) 18 else 34
            reducedEffects -> 8
            else -> 14
        } * scale).roundToInt().coerceAtLeast(4)
        val sprayCount = (when {
            isBoss -> if (reducedEffects) 8 else 14
            reducedEffects -> 4
            else -> 8
        } * scale).roundToInt().coerceAtLeast(3)
        spawnParticles(x, y, mainCount, burstColor, 55f..255f)
        repeat(sprayCount) { idx ->
            if (particles.size >= 210) particles.removeAt(0)
            val ang = random.nextFloat() * 2f * PI.toFloat()
            val spd = 85f + random.nextFloat() * 165f
            val life = 0.22f + random.nextFloat() * 0.26f
            particles.add(
                ParticleEntity(
                    x = x + (random.nextFloat() - 0.5f) * 6f,
                    y = y + (random.nextFloat() - 0.5f) * 6f,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * spd,
                    life = life,
                    maxLife = life,
                    radius = if (idx % 2 == 0) 1.8f + random.nextFloat() * 1.4f else 2.2f + random.nextFloat() * 1.8f,
                    color = accentColor
                )
            )
        }
        addDecal(
            x = x.coerceIn(10f, WORLD_W - 10f),
            y = y.coerceIn(10f, WORLD_H - 10f),
            radius = radius.coerceAtLeast(12f) * (if (isBoss) 1.18f else 0.96f),
            color = stainColor,
            isCrater = false
        )
    }

    internal fun triggerClientBossPhase2Visual(x: Float, y: Float, radius: Float, boss: ZombieBossType) {
        spawnShockwave(x, y, 150f, boss.accentColor)
        addPopup(x, y - radius - 14f, "${boss.title}: ЯРОСТЬ!", boss.accentColor)
    }

    private fun gibSkinFor(kind: ZombieKind, bossType: ZombieBossType?): Color = when {
        bossType == ZombieBossType.REGURGITATOR -> Color(0xFF4F5947)
        bossType == ZombieBossType.DEVASTATOR -> Color(0xFF3E4652)
        bossType == ZombieBossType.WICKER_APEX -> Color(0xFF3A242B)
        kind == ZombieKind.RUNNER -> Color(0xFF8E7A72)
        kind == ZombieKind.BLOATER -> Color(0xFF5A6650)
        kind == ZombieKind.SPITTER -> Color(0xFF747D64)
        kind == ZombieKind.RIOT_SHIELD -> Color(0xFF6B7369)
        kind == ZombieKind.STALKER -> Color(0xFF353D47)
        kind == ZombieKind.NECRO_SPAWNER -> Color(0xFF7B7670)
        else -> Color(0xFF788272)
    }

    private fun gibSleeveFor(kind: ZombieKind, bossType: ZombieBossType?): Color = when {
        bossType != null -> Color(0xFF2B313B)
        kind == ZombieKind.RUNNER -> Color(0xFF3C1C20)
        kind == ZombieKind.RIOT_SHIELD -> Color(0xFF2C333D)
        kind == ZombieKind.STALKER -> Color(0xFF1B2026)
        kind == ZombieKind.NECRO_SPAWNER -> Color(0xFF2B1F32)
        else -> Color(0xFF393E37)
    }

    private fun spawnDirectionalBloodSpray(
        z: ZombieEntity,
        dirX: Float,
        dirY: Float,
        count: Int,
        speedMin: Float,
        speedMax: Float,
        leaveFloorDrop: Boolean
    ) {
        val len = hypot(dirX, dirY)
        val bx = if (len > 0.01f) dirX / len else cos(z.angle + PI.toFloat())
        val by = if (len > 0.01f) dirY / len else sin(z.angle + PI.toFloat())
        val baseAng = atan2(by, bx)
        val primary = bloodPrimaryFor(z)
        val bright = bloodAccentFor(z)
        val effectiveCount = if (reducedEffects) (count / 2).coerceAtLeast(2) else count

        val originX = z.x + bx * z.radius * 0.42f
        val originY = z.y + by * z.radius * 0.42f
        repeat(effectiveCount) { idx ->
            if (particles.size >= 210) particles.removeAt(0)
            val spread = (random.nextFloat() - 0.5f) * 0.92f
            val a = baseAng + spread
            val spd = speedMin + random.nextFloat() * (speedMax - speedMin)
            val isBright = idx % 3 == 0
            val life = 0.22f + random.nextFloat() * 0.26f
            particles.add(
                ParticleEntity(
                    x = originX + (random.nextFloat() - 0.5f) * 4f,
                    y = originY + (random.nextFloat() - 0.5f) * 4f,
                    vx = cos(a) * spd,
                    vy = sin(a) * spd,
                    life = life,
                    maxLife = life,
                    radius = if (isBright) 1.7f + random.nextFloat() * 1.4f else 2.2f + random.nextFloat() * 1.9f,
                    color = if (isBright) bright else primary
                )
            )
        }
        if (leaveFloorDrop) {
            val dropDist = z.radius * 0.85f + 6f + random.nextFloat() * 18f
            val sx = (z.x + bx * dropDist).coerceIn(10f, WORLD_W - 10f)
            val sy = (z.y + by * dropDist).coerceIn(10f, WORLD_H - 10f)
            addDecal(
                x = sx,
                y = sy,
                radius = 4.5f + random.nextFloat() * 4.5f,
                color = bloodStainFor(z),
                isCrater = false,
                dirAngle = baseAng
            )
        }
    }

    internal fun spawnSeveredGib(
        x: Float,
        y: Float,
        dirX: Float,
        dirY: Float,
        kind: ZombieGibKind,
        zKind: ZombieKind,
        bossType: ZombieBossType?,
        zRadius: Float,
        impulseBoost: Float = 1.0f
    ) {
        if (gibs.size >= MAX_GIBS) gibs.removeAt(0)
        val len = hypot(dirX, dirY)
        val nx = if (len > 0.01f) dirX / len else cos(random.nextFloat() * 2f * PI.toFloat())
        val ny = if (len > 0.01f) dirY / len else sin(random.nextFloat() * 2f * PI.toFloat())
        val spreadAng = atan2(ny, nx) + (random.nextFloat() - 0.5f) * 1.15f
        val spd = (95f + random.nextFloat() * 165f) * impulseBoost
        val skin = gibSkinFor(zKind, bossType)
        val sleeve = gibSleeveFor(zKind, bossType)
        val blood = when {
            bossType == ZombieBossType.REGURGITATOR || zKind == ZombieKind.BLOATER || zKind == ZombieKind.SPITTER -> Color(0xFF6B171D)
            zKind == ZombieKind.NECRO_SPAWNER -> Color(0xFF5A1636)
            else -> Color(0xFF8F121B)
        }
        val accent = when {
            kind == ZombieGibKind.SHIELD_SHARD -> Color(0xFF94A3B8)
            zKind == ZombieKind.STALKER -> Color(0xFFCBD5E1)
            zKind == ZombieKind.SPITTER || zKind == ZombieKind.BLOATER -> Color(0xFF9EB53F)
            else -> Color(0xFFD6CEC2)
        }
        val gibRadius = when (kind) {
            ZombieGibKind.ARM -> zRadius * 0.52f
            ZombieGibKind.HEAD -> zRadius * 0.44f
            ZombieGibKind.SHIELD_SHARD -> zRadius * 0.42f
            ZombieGibKind.CHUNK -> zRadius * (0.24f + random.nextFloat() * 0.16f)
        }
        val maxLife = if (reducedEffects) 6.5f else 11.5f
        gibs.add(
            SeveredGibEntity(
                x = x.coerceIn(10f, WORLD_W - 10f),
                y = y.coerceIn(10f, WORLD_H - 10f),
                vx = cos(spreadAng) * spd,
                vy = sin(spreadAng) * spd,
                height = 6f + random.nextFloat() * 6f,
                vz = (110f + random.nextFloat() * 95f) * impulseBoost.coerceAtMost(1.45f),
                angle = random.nextFloat() * 2f * PI.toFloat(),
                angularVel = (if (random.nextBoolean()) 1f else -1f) * (6f + random.nextFloat() * 10f),
                kind = kind,
                radius = gibRadius,
                skinColor = skin,
                sleeveColor = sleeve,
                bloodColor = blood,
                accentColor = accent,
                life = maxLife,
                maxLife = maxLife
            )
        )
    }

    private fun damageZombie(
        z: ZombieEntity,
        rawDamage: Float,
        knockback: Float,
        dirX: Float,
        dirY: Float,
        critChance: Float,
        isPiercing: Boolean,
        isExplosive: Boolean,
        isPlasmaBurn: Boolean,
        stunSec: Float,
        ownerIndex: Int,
        events: MutableList<ZombieSoundEvent>,
        ignoreArmor: Boolean = false
    ) {
        var dmg = rawDamage
        var isCrit = false
        if (critChance > 0f && random.nextFloat() < critChance) {
            dmg *= 1.85f
            isCrit = true
            players.getOrNull(ownerIndex)?.let { it.crits++ }
        }

        // Бронезомби (RIOT_SHIELD) блокирует 60% урона от лобовых непробивающих атак; ББ-пули игнорируют любую броню и щиты!
        var shieldBlocked = false
        if (!ignoreArmor && z.kind == ZombieKind.RIOT_SHIELD && !z.isBoss && !isPiercing && !isExplosive && z.cryoTimer <= 0f) {
            val dot = dirX * cos(z.angle) + dirY * sin(z.angle)
            if (dot < -0.25f) {
                dmg *= 0.40f
                shieldBlocked = true
                if (popups.size < 20) addPopup(z.x, z.y - z.radius - 6f, "ЩИТ", Color(0xFF94A3B8))
            }
        }

        if (!ignoreArmor && z.eliteMod == ZombieEliteMod.ARMORED && z.cryoTimer <= 0f) {
            dmg *= 0.72f
        }
        if (!ignoreArmor && z.bossType == ZombieBossType.DEVASTATOR && z.bossShieldTimer > 0f && !isExplosive) {
            dmg *= 0.65f
            shieldBlocked = true
        }

        val prevHpRatio = (z.hp / z.maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
        val actualDmg = dmg.coerceAtLeast(1f)
        z.hp -= actualDmg
        val newHpRatio = (z.hp / z.maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
        z.hitFlash = 0.12f

        val kbScale = if (z.isBoss) 0.14f else if (z.kind == ZombieKind.RIOT_SHIELD || z.kind == ZombieKind.BLOATER) 0.35f else 1.0f
        z.vx += dirX * knockback * kbScale
        z.vy += dirY * knockback * kbScale

        if (stunSec > 0f && !z.isBoss) {
            z.stunTimer = max(z.stunTimer, stunSec)
            if (z.attackPhase == ZombieAttackPhase.WINDUP) {
                cancelZombieAttack(z)
                z.meleeCooldown = max(z.meleeCooldown, 0.20f)
            }
        }
        if (isPlasmaBurn) {
            z.burnTimer = max(z.burnTimer, 3.0f)
            z.burnDps = max(z.burnDps, 18f)
        }

        // Искры при рикошете по щиту/броне ИЛИ направленный веер крови при попадании по плоти
        if (shieldBlocked) {
            val sx = z.x - dirX * z.radius * 0.75f
            val sy = z.y - dirY * z.radius * 0.75f
            spawnParticles(sx, sy, if (reducedEffects) 4 else 7, Color(0xFFFDE047), 90f..240f)
            spawnParticles(sx, sy, 3, Color(0xFFE2E8F0), 60f..170f)
            if ((z.limbFlags and LIMB_ARMOR_DAMAGED) == 0 && newHpRatio < 0.68f) {
                z.limbFlags = z.limbFlags or LIMB_ARMOR_DAMAGED
                spawnSeveredGib(sx, sy, -dirX, -dirY, ZombieGibKind.SHIELD_SHARD, z.kind, z.bossType, z.radius, 0.95f)
            }
        } else {
            val sprayCount = when {
                isExplosive -> 10
                isCrit -> 9
                actualDmg >= z.maxHp * 0.28f -> 7
                else -> 5
            }
            spawnDirectionalBloodSpray(
                z = z,
                dirX = dirX,
                dirY = dirY,
                count = sprayCount,
                speedMin = 65f,
                speedMax = if (isCrit || isExplosive) 235f else 170f,
                leaveFloorDrop = isCrit || isExplosive || random.nextFloat() < 0.58f
            )
        }

        // Прогрессивное повреждение брони и отрывание конечностей у живых зомби
        var severedLimbNow = false
        if (z.hp > 0f) {
            if (z.isBoss) {
                if ((z.limbFlags and LIMB_ARMOR_DAMAGED) == 0 && newHpRatio < 0.60f) {
                    z.limbFlags = z.limbFlags or LIMB_ARMOR_DAMAGED
                    spawnSeveredGib(z.x, z.y, dirX, dirY, ZombieGibKind.SHIELD_SHARD, z.kind, z.bossType, z.radius * 0.65f, 1.15f)
                    spawnDirectionalBloodSpray(z, dirX, dirY, 10, 90f, 240f, leaveFloorDrop = true)
                    severedLimbNow = true
                }
            } else if (!shieldBlocked) {
                // Определяем, в какую сторону зомби пришлось попадание (левое vs правое плечо)
                val sideCross = dirX * sin(z.angle) - dirY * cos(z.angle)
                val preferLeft = if (abs(sideCross) > 0.12f) sideCross < 0f else random.nextBoolean()
                val heavyImpact = isCrit || isExplosive || actualDmg >= z.maxHp * 0.28f
                val crossedFirstArm = prevHpRatio >= 0.65f && newHpRatio < 0.65f
                val crossedSecondArm = prevHpRatio >= 0.34f && newHpRatio < 0.34f

                if (z.lostArmCount == 0 && (crossedFirstArm || (heavyImpact && newHpRatio < 0.78f))) {
                    val armFlag = if (preferLeft) LIMB_LEFT_ARM_LOST else LIMB_RIGHT_ARM_LOST
                    if (z.kind != ZombieKind.RIOT_SHIELD || isExplosive || newHpRatio < 0.45f) {
                        z.limbFlags = z.limbFlags or armFlag
                        severedLimbNow = true
                    }
                } else if (z.lostArmCount == 1 && (crossedSecondArm || (heavyImpact && newHpRatio < 0.42f)) && z.kind != ZombieKind.RIOT_SHIELD) {
                    val armFlag = if (z.hasLeftArm) LIMB_LEFT_ARM_LOST else LIMB_RIGHT_ARM_LOST
                    z.limbFlags = z.limbFlags or armFlag
                    severedLimbNow = true
                }

                if (severedLimbNow) {
                    val perpSign = if (preferLeft) -1f else 1f
                    val px = -sin(z.angle) * perpSign
                    val py = cos(z.angle) * perpSign
                    spawnSeveredGib(
                        x = z.x + px * z.radius * 0.65f,
                        y = z.y + py * z.radius * 0.65f,
                        dirX = dirX * 0.7f + px * 0.7f,
                        dirY = dirY * 0.7f + py * 0.7f,
                        kind = ZombieGibKind.ARM,
                        zKind = z.kind,
                        bossType = null,
                        zRadius = z.radius,
                        impulseBoost = if (isExplosive) 1.35f else 1.0f
                    )
                    spawnDirectionalBloodSpray(z, dirX, dirY, 10, 80f, 225f, leaveFloorDrop = true)
                    emitSound(ZombieSoundEvent.DISMEMBER, events, z.x, z.y)
                }
            }
        }

        if (z.hp <= 0f) {
            handleZombieDeath(
                z = z,
                ownerIndex = ownerIndex,
                events = events,
                killDirX = dirX,
                killDirY = dirY,
                isExplosiveKill = isExplosive,
                isCritKill = isCrit,
                overkill = (-z.hp).coerceAtLeast(0f)
            )
        } else if (shieldBlocked) {
            emitSound(ZombieSoundEvent.SHIELD_RICOCHET, events, z.x, z.y)
        } else if (!severedLimbNow) {
            emitSound(ZombieSoundEvent.HIT, events, z.x, z.y)
        }
    }

    private fun handleZombieDeath(
        z: ZombieEntity,
        ownerIndex: Int,
        events: MutableList<ZombieSoundEvent>,
        killDirX: Float = 0f,
        killDirY: Float = 0f,
        isExplosiveKill: Boolean = false,
        isCritKill: Boolean = false,
        overkill: Float = 0f
    ) {
        if (z.dead) return
        z.dead = true
        cancelZombieAttack(z)
        if (damagePassDepth == 0) zombies.remove(z)
        killsThisRun++
        val killer = players.getOrNull(ownerIndex)
        if (killer != null) {
            killer.kills++
            if (killer.loadout.selectedClass == ZombieClass.ASSAULT) {
                killer.killingSpreeStacks = min(5, killer.killingSpreeStacks + 1)
                killer.killingSpreeTimer = 4.0f
            }
        }

        val baseScore = z.bossType?.scoreReward ?: z.kind.scoreReward
        val baseXp = z.bossType?.xpReward ?: z.kind.xpReward
        val baseCredits = z.bossType?.creditReward ?: z.kind.creditReward
        val mult = difficulty.rewardMul * (if (z.isElite) 1.6f else 1.0f)

        score = (score + (baseScore * mult).roundToInt()).coerceAtMost(ZOMBIE_MAX_LEADERBOARD_SCORE)
        if (score > bestScore) bestScore = score

        val xpGain = (baseXp * mult).roundToInt()
        val credGain = (baseCredits * mult).roundToInt()
        val activeCount = players.count { it.alive || it.downed }.coerceIn(1, 4)
        val ownerCredShare = if (activeCount <= 1) 1.0f else 0.95f
        val allyCredShare = if (activeCount <= 1) 1.0f else (0.65f / (activeCount - 1)).coerceIn(0.22f, 0.50f)
        players.forEach { p ->
            if (p.alive || p.downed) {
                val xpShare = if (p.index == ownerIndex) 1.0f else 0.65f
                val credShare = if (p.index == ownerIndex) ownerCredShare else allyCredShare
                p.xpEarned += (xpGain * xpShare).roundToInt()
                p.creditsEarned += (credGain * credShare).roundToInt()
            }
        }

        // Толстяк (BLOATER) взрывается при смерти органической кислотной лужей!
        if (z.kind == ZombieKind.BLOATER && !z.isBoss) {
            spawnShockwave(z.x, z.y, 95f, Color(0xFF4ADE80))
            spawnAcidPool(z.x, z.y, radius = 82f, duration = 4.5f, dps = 14f * difficulty.damageMul)
            for (p in players) {
                if (p.alive && !p.downed && hypot(p.x - z.x, p.y - z.y) <= 95f) {
                    damagePlayer(
                        p,
                        (20f * difficulty.damageMul).roundToInt(),
                        events,
                        sourceX = z.x,
                        sourceY = z.y,
                        cause = ZombieDeathCause.ACID_HAZARD
                    )
                }
            }
            forEachDamageTarget { other ->
                if (hypot(other.x - z.x, other.y - z.y) <= 95f) {
                    val d = hypot(other.x - z.x, other.y - z.y).coerceAtLeast(1f)
                    damageZombie(other, 38f, 110f, (other.x - z.x) / d, (other.y - z.y) / d, 0f, true, true, false, 0f, ownerIndex, events)
                }
            }
        }

        val burstColor = bloodPrimaryFor(z)
        val stainColor = bloodStainFor(z)
        val hasDir = hypot(killDirX, killDirY) > 0.05f
        val dAngle = if (hasDir) atan2(killDirY, killDirX) else Float.NaN
        val violentGib = isExplosiveKill || isCritKill || overkill >= z.maxHp * 0.45f || z.isBoss

        spawnParticles(z.x, z.y, if (z.isBoss) 34 else if (violentGib) 18 else 12, burstColor, 55f..255f)
        if (hasDir) {
            spawnDirectionalBloodSpray(z, killDirX, killDirY, if (violentGib) 12 else 7, 90f, 260f, leaveFloorDrop = true)
        }
        addDecal(z.x, z.y, z.radius * (if (violentGib) 1.18f else 0.92f), stainColor, isCrater = false, dirAngle = dAngle)

        // Разрыв на конечности/голову/ошмётки при гибели
        val boost = if (isExplosiveKill) 1.55f else if (isCritKill) 1.25f else 0.95f
        if (isExplosiveKill || z.isBoss) {
            // Эпицентр взрыва или смерть босса: разлетаются уцелевшие руки, голова и куски мяса!
            if (z.hasLeftArm) spawnSeveredGib(z.x, z.y, killDirX - 0.4f, killDirY - 0.5f, ZombieGibKind.ARM, z.kind, z.bossType, z.radius, boost)
            if (z.hasRightArm) spawnSeveredGib(z.x, z.y, killDirX + 0.4f, killDirY + 0.5f, ZombieGibKind.ARM, z.kind, z.bossType, z.radius, boost)
            spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.HEAD, z.kind, z.bossType, z.radius, boost * 1.1f)
            val chunks = if (z.isBoss) 6 else if (reducedEffects) 2 else 4
            repeat(chunks) {
                spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.CHUNK, z.kind, z.bossType, z.radius, boost)
            }
            if (z.kind == ZombieKind.RIOT_SHIELD || z.bossType == ZombieBossType.DEVASTATOR) {
                spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.SHIELD_SHARD, z.kind, z.bossType, z.radius, boost)
            }
            emitSound(ZombieSoundEvent.DISMEMBER, events, z.x, z.y)
        } else if (isCritKill || overkill >= z.maxHp * 0.45f) {
            // Крит / выстрел дробовика в упор: отрыв головы + 1–2 ошмётка
            spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.HEAD, z.kind, null, z.radius, boost)
            spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.CHUNK, z.kind, null, z.radius, boost * 0.9f)
            if (z.hasLeftArm || z.hasRightArm) {
                spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.ARM, z.kind, null, z.radius, boost * 0.85f)
            }
            emitSound(ZombieSoundEvent.DISMEMBER, events, z.x, z.y)
        } else {
            // Обычная гибель: 1–2 куска плоти или уцелевшая конечность
            if (random.nextFloat() < 0.48f && (z.hasLeftArm || z.hasRightArm)) {
                spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.ARM, z.kind, null, z.radius, 0.85f)
            } else {
                spawnSeveredGib(z.x, z.y, killDirX, killDirY, ZombieGibKind.CHUNK, z.kind, null, z.radius, 0.85f)
            }
        }

        if (z.isBoss) {
            val bossType = z.bossType!!
            val caseTier = ZombieCaseTier.forBoss(bossType, wave, difficulty)
            val grantId = "case_${runGrantSeed}_w${wave}_b${z.id}"
            recordBossCaseDrop(
                grantId = grantId,
                tier = caseTier,
                bossType = bossType,
                waveNum = wave,
                x = z.x,
                y = z.y,
                emitNetEvent = isCoopMatch && isAuthoritativeHost
            )
            pickups.add(PickupEntity(nextPickupId++, (z.x + 28f).coerceAtMost(WORLD_W - 24f), z.y, ZombiePickupKind.AMMO_CRATE))
            if (ownerIndex == localPlayerIndex) screenShake = max(screenShake, 0.55f)
        } else if (z.isElite) {
            if (random.nextFloat() < 0.22f) {
                pickups.add(PickupEntity(nextPickupId++, z.x, z.y, ZombiePickupKind.STRONGBOX))
                strongboxesEarned++
            } else {
                maybeDropPickup(z.x, z.y)
            }
        } else {
            maybeDropPickup(z.x, z.y)
        }

        emitSound(ZombieSoundEvent.KILL, events, z.x, z.y)
    }

    private fun grantStarterCase() {
        if (!starterCasePending) return
        starterCasePending = false
        recordBossCaseDrop("starter_$runGrantSeed", ZombieCaseTier.FIELD, null, 1, playerX, playerY, false)
    }

    internal fun recordBossCaseDrop(
        grantId: String,
        tier: ZombieCaseTier,
        bossType: ZombieBossType?,
        waveNum: Int,
        x: Float,
        y: Float,
        emitNetEvent: Boolean
    ): Boolean {
        val cleanId = grantId.trim()
        if (cleanId.isEmpty()) return false
        if (earnedRunCases.any { it.id == cleanId }) return false
        earnedRunCases.add(
            ZombieLootCase(
                id = cleanId,
                tier = tier,
                sourceBoss = bossType,
                wave = waveNum.coerceAtLeast(1),
                earnedAtMs = System.currentTimeMillis()
            )
        )
        strongboxesEarned++
        if (bossCaseDrops.size >= 8) bossCaseDrops.removeAt(0)
        bossCaseDrops.add(
            BossCaseDropEntity(
                id = cleanId,
                x = x.coerceIn(24f, WORLD_W - 24f),
                y = y.coerceIn(24f, WORLD_H - 24f),
                tier = tier,
                bossType = bossType,
                wave = waveNum.coerceAtLeast(1)
            )
        )
        spawnShockwave(x, y, 108f, tier.accentColor, life = 0.42f)
        spawnParticles(x, y, if (reducedEffects) 10 else 18, tier.accentColor, 65f..210f)
        addPopup(x, y - 24f, "КЕЙС: ${tier.shortTitle.uppercase()}!", tier.accentColor)
        if (emitNetEvent && bossType != null) {
            val ev = DiscreteNetEvent(
                kind = "CASE_DROP",
                x = x,
                y = y,
                arg = tier.ordinal,
                text = "$cleanId|${bossType.name}|$waveNum"
            )
            if (pendingNetEvents.size >= 48) {
                val dropIdx = pendingNetEvents.indexOfFirst { !isHighPriorityNetEvent(it.kind) }
                if (dropIdx >= 0) pendingNetEvents.removeAt(dropIdx)
            }
            pendingNetEvents.add(ev)
        }
        return true
    }

    internal fun spawnAcidPool(x: Float, y: Float, radius: Float, duration: Float, dps: Float) {
        if (hazardPools.size >= 16) hazardPools.removeAt(0)
        val cx = x.coerceIn(18f, WORLD_W - 18f)
        val cy = y.coerceIn(18f, WORLD_H - 18f)
        hazardPools.add(
            HazardPoolEntity(
                kind = HazardPoolKind.ACID,
                x = cx,
                y = cy,
                radius = radius,
                life = duration,
                maxLife = duration,
                dps = dps
            )
        )
        // Органический всплеск при появлении кислотной лужи (с ограничением частиц)
        val splashCount = if (reducedEffects) 4 else 8
        spawnParticles(cx, cy, splashCount, Color(0xFF84CC16), 45f..150f)
    }

    private fun maybeDropPickup(x: Float, y: Float) {
        if (pickups.size >= 14) return
        if (random.nextFloat() > 0.22f) return
        val roll = random.nextFloat()
        val kind = when {
            roll < 0.28f -> ZombiePickupKind.AMMO_CRATE
            roll < 0.50f -> ZombiePickupKind.MEDKIT
            roll < 0.68f -> ZombiePickupKind.CREDITS_CACHE
            roll < 0.84f -> ZombiePickupKind.SHIELD
            else -> ZombiePickupKind.OVERDRIVE
        }
        pickups.add(PickupEntity(nextPickupId++, x, y, kind))
    }

    // ==================== Зомби ИИ, боссы и обход препятствий ====================

    private fun updateZombies(dt: Float, events: MutableList<ZombieSoundEvent>) {
        zombieStepScratch.clear()
        for (i in zombies.indices) zombieStepScratch.add(zombies[i])
        for (idx in zombieStepScratch.indices) {
            val z = zombieStepScratch[idx]
            if (z.dead || z.hp <= 0f) continue
            z.hitFlash = max(0f, z.hitFlash - dt)
            z.stunTimer = max(0f, z.stunTimer - dt)
            z.cryoTimer = max(0f, z.cryoTimer - dt)

            // Плазменный ожог
            if (z.burnTimer > 0f) {
                z.burnTimer = max(0f, z.burnTimer - dt)
                z.hp -= z.burnDps * dt
                if (z.hp <= 0f) {
                    handleZombieDeath(z, localPlayerIndex, events)
                    continue
                }
            }

            // Регенерация элитного модификатора (если не заморожен)
            if (z.eliteMod == ZombieEliteMod.REGENERATING && z.cryoTimer <= 0f && z.hp < z.maxHp) {
                z.hp = min(z.maxHp, z.hp + z.maxHp * 0.03f * dt)
            }

            if (z.stunTimer > 0f) {
                if (z.attackPhase == ZombieAttackPhase.WINDUP) {
                    cancelZombieAttack(z)
                }
                z.vx *= 0.82f
                z.vy *= 0.82f
                moveCircleWithObstacles(z.x, z.y, z.radius, z.vx * dt, z.vy * dt) { nx, ny -> z.x = nx; z.y = ny }
                continue
            }

            val target = findTargetPlayer(z.x, z.y) ?: continue
            val dx = target.x - z.x
            val dy = target.y - z.y
            val dist = hypot(dx, dy).coerceAtLeast(1f)
            val cryoMul = if (z.cryoTimer > 0f) 0.45f else 1.0f

            if (z.isBoss) {
                updateBossBehavior(z, target, dx, dy, dist, cryoMul, dt, events)
            } else {
                updateStandardZombieBehavior(z, target, dx, dy, dist, cryoMul, dt, events)
            }
        }

        // Отталкивание зомби друг от друга и мягкое разделение тел с игроками (без урона от простого касания!)
        for (i in zombies.indices) {
            val z = zombies[i]
            for (j in i + 1 until zombies.size) {
                val o = zombies[j]
                val sdx = z.x - o.x
                val sdy = z.y - o.y
                val minD = z.radius + o.radius
                val dSq = sdx * sdx + sdy * sdy
                if (dSq in 0.01f..(minD * minD)) {
                    val d = kotlin.math.sqrt(dSq)
                    val push = (minD - d) * 0.45f
                    val nx = sdx / d
                    val ny = sdy / d
                    z.x = (z.x + nx * push).coerceIn(z.radius, WORLD_W - z.radius)
                    z.y = (z.y + ny * push).coerceIn(z.radius, WORLD_H - z.radius)
                    o.x = (o.x - nx * push).coerceIn(o.radius, WORLD_W - o.radius)
                    o.y = (o.y - ny * push).coerceIn(o.radius, WORLD_H - o.radius)
                }
            }

            for (p in players) {
                if (!p.alive || p.downed || p.dashTimer > 0f) continue
                val pdx = p.x - z.x
                val pdy = p.y - z.y
                val pd = hypot(pdx, pdy)
                val minDist = PLAYER_RADIUS + z.radius - 1.5f
                if (pd < minDist) {
                    val overlap = minDist - pd
                    val nx: Float
                    val ny: Float
                    if (pd > 0.01f) {
                        nx = pdx / pd
                        ny = pdy / pd
                    } else {
                        val fallbackAng = z.angle + PI.toFloat()
                        nx = cos(fallbackAng)
                        ny = sin(fallbackAng)
                    }
                    // Смещаем преимущественно зомби, чтобы толпа не «приклеивала» героя и не мешала уйти
                    val playerShare = if (p.isKnockbackImmune()) 0f else 0.22f
                    val zombieShare = 1f - playerShare
                    moveCircleWithObstacles(z.x, z.y, z.radius, -nx * overlap * zombieShare, -ny * overlap * zombieShare) { rx, ry ->
                        z.x = rx; z.y = ry
                    }
                    if (playerShare > 0f) {
                        moveCircleWithObstacles(p.x, p.y, PLAYER_RADIUS, nx * overlap * playerShare, ny * overlap * playerShare) { rx, ry ->
                            p.x = rx; p.y = ry
                        }
                    }
                }
            }
        }
    }

    private fun cancelZombieAttack(z: ZombieEntity) {
        z.attackPhase = ZombieAttackPhase.IDLE
        z.attackKind = ZombieAttackKind.NONE
        z.attackTimer = 0f
        z.attackPhaseDuration = 0f
        z.attackHitDealt = false
        z.attackPendingAction = 0
        z.stalkerTelegraphTimer = 0f
        z.stalkerLungeTimer = 0f
    }

    private fun startZombieAttack(
        z: ZombieEntity,
        kind: ZombieAttackKind,
        dirX: Float,
        dirY: Float,
        pendingAction: Int = 0
    ) {
        val spec = attackSpecFor(kind)
        val len = hypot(dirX, dirY)
        val nx = if (len > 0.001f) dirX / len else cos(z.angle)
        val ny = if (len > 0.001f) dirY / len else sin(z.angle)
        if (spec.alternatesSide && z.attackCycleId > 0) {
            z.attackSide = if (z.attackSide == 0) 1 else 0
        }
        // Если одна рука отстрелена, зомби замахивается строго уцелевшей рукой
        if (!z.isBoss && spec.isMelee) {
            if (!z.hasLeftArm && z.hasRightArm) z.attackSide = 1
            else if (z.hasLeftArm && !z.hasRightArm) z.attackSide = 0
        }
        z.attackCycleId++
        z.attackKind = kind
        z.attackPhase = ZombieAttackPhase.WINDUP
        z.attackTimer = 0f
        z.attackPhaseDuration = spec.windupSec
        z.attackDirX = nx
        z.attackDirY = ny
        z.attackHitDealt = false
        z.attackPendingAction = pendingAction
        z.angle = atan2(ny, nx)
        if (kind == ZombieAttackKind.STALKER_POUNCE) {
            z.stalkerTelegraphTimer = spec.windupSec
            z.stalkerLungeTimer = 0f
        }
    }

    internal fun advanceZombieAttackStep(
        z: ZombieEntity,
        target: PlayerActor?,
        cryoMul: Float,
        dt: Float,
        events: MutableList<ZombieSoundEvent>
    ) {
        if (z.dead || z.hp <= 0f || z.attackPhase == ZombieAttackPhase.IDLE) return
        val spec = attackSpecFor(z.attackKind)
        val frenzyRate = if (z.eliteMod == ZombieEliteMod.FRENZIED) 1.12f else 1.0f
        var rem = dt * cryoMul * frenzyRate
        var guard = 0
        while (rem > 1e-5f && z.attackPhase != ZombieAttackPhase.IDLE && !z.dead && guard++ < 6) {
            when (z.attackPhase) {
                ZombieAttackPhase.WINDUP -> {
                    val dur = z.attackPhaseDuration.coerceAtLeast(0.01f)
                    // До lockAimFraction зомби мягко доворачивается к цели, затем направление фиксируется
                    if (target != null && target.alive && !target.downed && z.attackTimer < dur * spec.lockAimFraction) {
                        val tdx = target.x - z.x
                        val tdy = target.y - z.y
                        val td = hypot(tdx, tdy)
                        if (td > 2f) {
                            z.attackDirX = tdx / td
                            z.attackDirY = tdy / td
                        }
                    }
                    z.angle = atan2(z.attackDirY, z.attackDirX)
                    val left = dur - z.attackTimer
                    if (rem < left) {
                        z.attackTimer += rem
                        rem = 0f
                        if (z.attackKind == ZombieAttackKind.STALKER_POUNCE) {
                            z.stalkerTelegraphTimer = (dur - z.attackTimer).coerceAtLeast(0f)
                        }
                    } else {
                        rem -= left
                        z.attackPhase = ZombieAttackPhase.STRIKE
                        z.attackTimer = 0f
                        z.attackPhaseDuration = spec.strikeSec.coerceAtLeast(0.01f)
                        z.attackHitDealt = false
                        if (z.attackKind == ZombieAttackKind.STALKER_POUNCE) {
                            z.stalkerTelegraphTimer = 0f
                            z.stalkerLungeTimer = spec.strikeSec
                        }
                        if (!spec.isMelee) {
                            executeZombieCastOrRangedAction(z, events)
                        }
                    }
                }
                ZombieAttackPhase.STRIKE -> {
                    val dur = z.attackPhaseDuration.coerceAtLeast(0.01f)
                    z.angle = atan2(z.attackDirY, z.attackDirX)
                    val left = dur - z.attackTimer
                    val stepSlice = min(rem, left)
                    z.attackTimer += stepSlice
                    rem -= stepSlice
                    val progress = (z.attackTimer / dur).coerceIn(0f, 1f)
                    val hitWindowReached = if (z.attackKind == ZombieAttackKind.STALKER_POUNCE) {
                        true
                    } else {
                        progress >= 0.35f || rem > 1e-5f
                    }
                    if (spec.isMelee && !z.attackHitDealt && hitWindowReached) {
                        tryResolveZombieMeleeHit(z, spec, events)
                    }
                    if (z.attackKind == ZombieAttackKind.STALKER_POUNCE) {
                        z.stalkerLungeTimer = (dur - z.attackTimer).coerceAtLeast(0f)
                    }
                    if (z.attackTimer >= dur - 1e-5f) {
                        if (spec.isMelee && !z.attackHitDealt) {
                            tryResolveZombieMeleeHit(z, spec, events)
                        }
                        z.attackPhase = ZombieAttackPhase.RECOVERY
                        z.attackTimer = 0f
                        z.attackPhaseDuration = spec.recoverySec.coerceAtLeast(0.01f)
                        if (z.attackKind == ZombieAttackKind.STALKER_POUNCE) {
                            z.stalkerLungeTimer = 0f
                        }
                    }
                }
                ZombieAttackPhase.RECOVERY -> {
                    val dur = z.attackPhaseDuration.coerceAtLeast(0.01f)
                    val left = dur - z.attackTimer
                    if (rem < left) {
                        z.attackTimer += rem
                        rem = 0f
                    } else {
                        rem -= left
                        z.attackPhase = ZombieAttackPhase.IDLE
                        z.attackKind = ZombieAttackKind.NONE
                        z.attackTimer = 0f
                        z.attackPhaseDuration = 0f
                        z.attackHitDealt = false
                        z.attackPendingAction = 0
                        // Небольшой детерминированный рассинхрон толпы, чтобы 15–25 врагов не били в один тик
                        z.meleeCooldown = 0.04f + ((z.id * 37 + z.attackCycleId * 13) and 7) * 0.014f
                    }
                }
                ZombieAttackPhase.IDLE -> rem = 0f
            }
        }
    }

    private fun executeZombieCastOrRangedAction(z: ZombieEntity, events: MutableList<ZombieSoundEvent>) {
        val action = z.attackPendingAction
        z.attackPendingAction = 0
        when (action) {
            1 -> {
                // Плеватель выпускает кислоту прямо из пасти в момент распрямления
                val mx = z.x + z.attackDirX * z.radius * 0.85f
                val my = z.y + z.attackDirY * z.radius * 0.85f
                enemyProjectiles.add(
                    EnemyProjectileEntity(
                        x = mx,
                        y = my,
                        vx = z.attackDirX * 280f,
                        vy = z.attackDirY * 280f,
                        radius = 7.5f,
                        damage = (14f * difficulty.damageMul).roundToInt(),
                        color = Color(0xFF8CFF40),
                        leavesAcidPool = true
                    )
                )
            }
            2 -> {
                // Некромант: волна лечения союзников совпадает с выносом поднятых рук
                spawnShockwave(z.x, z.y, 150f, Color(0xFFA855F7))
                for (ally in zombies) {
                    if (ally.id != z.id && !ally.dead && hypot(ally.x - z.x, ally.y - z.y) <= 150f) {
                        ally.hp = min(ally.maxHp, ally.hp + 20f)
                    }
                }
            }
            3 -> {
                // Некромант: призыв прислужников совпадает с кульминацией жеста
                spawnShockwave(z.x, z.y, 95f, Color(0xFFE879F9))
                repeat(2) { k ->
                    if (zombies.size >= MAX_ACTIVE_ZOMBIES) return@repeat
                    val off = if (k == 0) -26f else 26f
                    val minionHp = ZombieKind.RUNNER.baseHp * (1f + (wave - 1) * 0.10f) * difficulty.hpMul
                    var mx = (z.x + off).coerceIn(24f, WORLD_W - 24f)
                    var my = z.y
                    resolveCircleAgainstObstacles(mx, my, ZombieKind.RUNNER.radius) { rx, ry -> mx = rx; my = ry }
                    zombies.add(
                        ZombieEntity(
                            id = nextZombieId++,
                            x = mx,
                            y = my,
                            kind = ZombieKind.RUNNER,
                            hp = minionHp,
                            maxHp = minionHp,
                            baseSpeed = ZombieKind.RUNNER.baseSpeed * difficulty.speedMul,
                            radius = ZombieKind.RUNNER.radius,
                            walkPhase = k * 1.7f,
                            attackSide = k,
                            meleeCooldown = 0.25f + k * 0.12f
                        )
                    )
                }
            }
        }
    }

    private fun tryResolveZombieMeleeHit(
        z: ZombieEntity,
        spec: ZombieAttackSpec,
        events: MutableList<ZombieSoundEvent>
    ): Boolean {
        if (z.dead || z.hp <= 0f || z.attackHitDealt) return false
        val maxReach = z.radius * spec.hitReachMul + PLAYER_RADIUS
        var bestTarget: PlayerActor? = null
        var bestDist = Float.MAX_VALUE
        for (p in players) {
            if (!p.alive || p.downed || p.invulnTimer > 0f || p.dashTimer > 0f) continue
            val pdx = p.x - z.x
            val pdy = p.y - z.y
            val pd = hypot(pdx, pdy)
            if (pd > maxReach) continue
            // Проверка сектора по зафиксированному направлению (если тела не почти в одной точке)
            if (pd > 4f) {
                val dot = (pdx / pd) * z.attackDirX + (pdy / pd) * z.attackDirY
                if (dot < spec.cosHalfArc) continue
            }
            // Преграда/стена блокирует удар вблизи
            if (!hasLineOfSight(z.x, z.y, p.x, p.y, 0f)) continue
            if (pd < bestDist) {
                bestDist = pd
                bestTarget = p
            }
        }
        val victim = bestTarget ?: return false
        return applyZombieMeleeImpact(z, victim, spec.knockback, events)
    }

    private fun applyZombieMeleeImpact(
        z: ZombieEntity,
        victim: PlayerActor,
        knockback: Float,
        events: MutableList<ZombieSoundEvent>
    ): Boolean {
        val rawContact = z.bossType?.contactDamage ?: z.kind.contactDamage
        val frenziedMul = if (z.eliteMod == ZombieEliteMod.FRENZIED) 1.35f else 1.0f
        val limbMul = if (z.isBoss) 1.0f else when (z.lostArmCount) {
            0 -> 1.0f
            1 -> 0.85f
            else -> 0.70f
        }
        val dmg = (rawContact * difficulty.damageMul * frenziedMul * limbMul).roundToInt().coerceAtLeast(1)
        val hadShield = victim.shield > 0
        if (!damagePlayer(victim, dmg, events, sourceX = z.x, sourceY = z.y, attackerId = z.id, cause = ZombieDeathCause.MELEE)) return false

        z.attackHitDealt = true
        val pdx = victim.x - z.x
        val pdy = victim.y - z.y
        val pd = hypot(pdx, pdy)
        val kDirX = if (pd > 2f) pdx / pd else z.attackDirX
        val kDirY = if (pd > 2f) pdy / pd else z.attackDirY

        // Точечная искра контакта / щита строго в точке реального попадания
        val cx = victim.x - kDirX * PLAYER_RADIUS * 0.72f
        val cy = victim.y - kDirY * PLAYER_RADIUS * 0.72f
        if (hadShield) {
            spawnParticles(cx, cy, 5, Color(0xFF38BDF8), 55f..150f)
            spawnShockwave(cx, cy, 22f, Color(0xFF38BDF8), life = 0.14f)
        } else {
            spawnParticles(cx, cy, 5, Color(0xFFFF3B5C), 45f..135f)
            spawnShockwave(cx, cy, 18f, Color(0xFFFF3B5C), life = 0.12f)
        }

        if (!victim.isKnockbackImmune() && knockback > 0f) {
            moveCircleWithObstacles(victim.x, victim.y, PLAYER_RADIUS, kDirX * knockback, kDirY * knockback) { nx, ny ->
                victim.x = nx; victim.y = ny
            }
        }
        return true
    }

    private fun updateStandardZombieBehavior(
        z: ZombieEntity,
        target: PlayerActor,
        dx: Float,
        dy: Float,
        dist: Float,
        cryoMul: Float,
        dt: Float,
        events: MutableList<ZombieSoundEvent>
    ) {
        z.attackCooldown -= dt
        z.secondaryCooldown -= dt
        if (z.meleeCooldown > 0f) z.meleeCooldown = max(0f, z.meleeCooldown - dt)

        val meleeKind = meleeKindFor(z)
        val meleeStartRange = attackStartRange(z, meleeKind)

        // 1. Запуск новой атаки / каста, если зомби свободен (без перекрытия разных действий)
        if (z.attackPhase == ZombieAttackPhase.IDLE) {
            when (z.kind) {
                ZombieKind.SPITTER -> {
                    if (z.attackCooldown <= 0f && dist <= 400f && hasLineOfSight(z.x, z.y, target.x, target.y, 6f)) {
                        z.attackCooldown = 2.4f
                        startZombieAttack(z, ZombieAttackKind.SPITTER_SPIT, dx, dy, pendingAction = 1)
                    } else if (z.meleeCooldown <= 0f && dist <= meleeStartRange && hasLineOfSight(z.x, z.y, target.x, target.y, 0f)) {
                        startZombieAttack(z, ZombieAttackKind.SPITTER_CLAW, dx, dy)
                    }
                }
                ZombieKind.STALKER -> {
                    if (z.attackCooldown <= 0f && dist in 90f..230f && hasLineOfSight(z.x, z.y, target.x, target.y, 0f)) {
                        z.attackCooldown = 3.2f
                        startZombieAttack(z, ZombieAttackKind.STALKER_POUNCE, dx, dy)
                    } else if (z.meleeCooldown <= 0f && dist <= meleeStartRange && hasLineOfSight(z.x, z.y, target.x, target.y, 0f)) {
                        startZombieAttack(z, ZombieAttackKind.STALKER_SLASH, dx, dy)
                    }
                }
                ZombieKind.NECRO_SPAWNER -> {
                    // Чёткий приоритет: призыв > лечение > ближний взмах (без наложения анимаций)
                    if (z.secondaryCooldown <= 0f && zombies.size + 2 <= MAX_ACTIVE_ZOMBIES) {
                        z.secondaryCooldown = 6.5f
                        startZombieAttack(z, ZombieAttackKind.NECRO_CAST, dx, dy, pendingAction = 3)
                    } else if (z.attackCooldown <= 0f) {
                        z.attackCooldown = 3.5f
                        startZombieAttack(z, ZombieAttackKind.NECRO_CAST, dx, dy, pendingAction = 2)
                    } else if (z.meleeCooldown <= 0f && dist <= meleeStartRange && hasLineOfSight(z.x, z.y, target.x, target.y, 0f)) {
                        startZombieAttack(z, ZombieAttackKind.NECRO_SWIPE, dx, dy)
                    }
                }
                else -> {
                    if (z.meleeCooldown <= 0f && dist <= meleeStartRange && hasLineOfSight(z.x, z.y, target.x, target.y, 0f)) {
                        startZombieAttack(z, meleeKind, dx, dy)
                    }
                }
            }
        }

        // 2. Продвижение активной фазы атаки по dt (учитывая крио и длинный кадр)
        if (z.attackPhase != ZombieAttackPhase.IDLE) {
            advanceZombieAttackStep(z, target, cryoMul, dt, events)
        }

        // 3. Движение и поворот с учётом активной фазы атаки
        var desiredAngle = atan2(dy, dx)
        var speedMul = 1.0f
        val inAttack = z.attackPhase != ZombieAttackPhase.IDLE
        if (inAttack) {
            val spec = attackSpecFor(z.attackKind)
            speedMul = when (z.attackPhase) {
                ZombieAttackPhase.WINDUP -> spec.windupSpeedMul
                ZombieAttackPhase.STRIKE -> spec.strikeSpeedMul
                ZombieAttackPhase.RECOVERY -> spec.recoverySpeedMul
                ZombieAttackPhase.IDLE -> 1.0f
            }
            if (z.attackPhase != ZombieAttackPhase.RECOVERY) {
                desiredAngle = atan2(z.attackDirY, z.attackDirX)
            }
        } else {
            when (z.kind) {
                ZombieKind.RUNNER -> {
                    desiredAngle += sin(z.walkPhase * 0.7f) * 0.28f
                }
                ZombieKind.SPITTER -> {
                    if (dist in 200f..340f) {
                        speedMul = 0.25f
                    } else if (dist < 200f) {
                        desiredAngle += PI.toFloat() * 0.85f
                        speedMul = 0.75f
                    }
                }
                ZombieKind.NECRO_SPAWNER -> {
                    if (dist < 260f) {
                        desiredAngle += PI.toFloat() * 0.85f
                        speedMul = 0.70f
                    } else if (dist < 360f) {
                        speedMul = 0.20f
                    }
                }
                else -> Unit
            }
        }

        val effectiveDesired = if (!inAttack && z.stuckTimer > 0.55f) desiredAngle + z.unstuckBias * 1.45f else desiredAngle
        val steeredAngle = if (inAttack && z.attackPhase != ZombieAttackPhase.RECOVERY) {
            desiredAngle
        } else {
            steerAroundObstacles(z.x, z.y, z.radius, effectiveDesired)
        }
        z.angle = if (inAttack && z.attackPhase != ZombieAttackPhase.RECOVERY) {
            atan2(z.attackDirY, z.attackDirX)
        } else {
            steeredAngle
        }
        val spd = z.baseSpeed * speedMul * cryoMul
        val moveX = cos(steeredAngle) * spd * dt + z.vx * dt
        val moveY = sin(steeredAngle) * spd * dt + z.vy * dt
        z.vx *= 0.85f
        z.vy *= 0.85f
        z.walkPhase += dt * (if (inAttack) 3.2f else 7f) * cryoMul
        val prevX = z.x
        val prevY = z.y
        moveCircleWithObstacles(z.x, z.y, z.radius, moveX, moveY) { nx, ny -> z.x = nx; z.y = ny }
        val expectedStep = spd * dt
        if (!inAttack && expectedStep > 0.2f && dist > z.radius + PLAYER_RADIUS + 14f) {
            val moved = hypot(z.x - prevX, z.y - prevY)
            if (moved < expectedStep * 0.18f) {
                z.stuckTimer += dt
                if (z.stuckTimer > 2.2f) {
                    z.stuckTimer = 0.6f
                    z.unstuckBias = -z.unstuckBias
                }
            } else if (moved > expectedStep * 0.55f) {
                z.stuckTimer = max(0f, z.stuckTimer - dt * 1.8f)
            }
        }
    }

    private fun updateBossBehavior(
        z: ZombieEntity,
        target: PlayerActor,
        dx: Float,
        dy: Float,
        dist: Float,
        cryoMul: Float,
        dt: Float,
        events: MutableList<ZombieSoundEvent>
    ) {
        val boss = z.bossType ?: return
        val hpRatio = z.hp / z.maxHp
        if (!z.bossPhase2 && hpRatio <= boss.phase2Threshold) {
            z.bossPhase2 = true
            spawnShockwave(z.x, z.y, 150f, boss.accentColor)
            addPopup(z.x, z.y - z.radius - 14f, "${boss.title}: ЯРОСТЬ!", boss.accentColor)
            emitSound(ZombieSoundEvent.BOSS_ROAR, events, z.x, z.y)

            when (boss) {
                ZombieBossType.SCAVENGER_BRUTE -> {
                    // Ранний слабый мини-босс 1-й волны: рычит без призыва миньонов, чтобы любой класс победил кулаками
                    spawnParticles(z.x, z.y, 12, boss.accentColor, 60f..180f)
                }
                ZombieBossType.REGURGITATOR -> {
                    repeat(2) { k ->
                        if (zombies.size < MAX_ACTIVE_ZOMBIES) {
                            var mx = (z.x + if (k == 0) -45f else 45f).coerceIn(30f, WORLD_W - 30f)
                            var my = z.y
                            resolveCircleAgainstObstacles(mx, my, ZombieKind.BLOATER.radius) { rx, ry -> mx = rx; my = ry }
                            spawnDebugZombie(ZombieKind.BLOATER, mx, my)
                        }
                    }
                }
                ZombieBossType.DEVASTATOR -> {
                    z.bossShieldTimer = 5.0f
                }
                ZombieBossType.WICKER_APEX -> {
                    repeat(2) { k ->
                        if (zombies.size < MAX_ACTIVE_ZOMBIES) {
                            var mx = (z.x + if (k == 0) -45f else 45f).coerceIn(30f, WORLD_W - 30f)
                            var my = z.y
                            resolveCircleAgainstObstacles(mx, my, ZombieKind.STALKER.radius) { rx, ry -> mx = rx; my = ry }
                            spawnDebugZombie(ZombieKind.STALKER, mx, my)
                        }
                    }
                }
            }
        }

        z.attackCooldown -= dt
        z.secondaryCooldown -= dt
        if (z.meleeCooldown > 0f) z.meleeCooldown = max(0f, z.meleeCooldown - dt)
        z.bossShieldTimer = max(0f, z.bossShieldTimer - dt)

        val baseAng = atan2(dy, dx)
        val inBossMelee = z.attackPhase != ZombieAttackPhase.IDLE
        when (boss) {
            ZombieBossType.SCAVENGER_BRUTE -> {
                // Только читаемый телеграфируемый удар BOSS_BRUTE_SLAM (идеально для старта без вещей)
            }
            ZombieBossType.REGURGITATOR -> {
                if (z.bossTelegraphTimer > 0f) {
                    z.bossTelegraphTimer -= dt
                    if (z.bossTelegraphTimer <= 0f) {
                        val count = if (z.bossPhase2) 8 else 5
                        val arc = if (z.bossPhase2) 2f * PI.toFloat() else 0.95f
                        val start = if (z.bossPhase2) 0f else z.bossAimAngle - arc * 0.5f
                        val step = if (z.bossPhase2) arc / count else arc / (count - 1)
                        repeat(count) { idx ->
                            val a = start + idx * step
                            enemyProjectiles.add(
                                EnemyProjectileEntity(
                                    x = z.x, y = z.y,
                                    vx = cos(a) * 265f, vy = sin(a) * 265f,
                                    radius = 9f, damage = (18f * difficulty.damageMul).roundToInt(),
                                    color = boss.accentColor, leavesAcidPool = true
                                )
                            )
                        }
                    }
                } else if (!inBossMelee && z.attackCooldown <= 0f) {
                    z.attackCooldown = if (z.bossPhase2) 2.2f else 2.9f
                    z.bossAimAngle = baseAng
                    z.bossTelegraphMax = 0.55f
                    z.bossTelegraphTimer = 0.55f
                }
            }
            ZombieBossType.DEVASTATOR -> {
                if (z.bossChargeTimer > 0f) {
                    z.bossChargeTimer -= dt
                    z.angle = atan2(z.bossChargeDirY, z.bossChargeDirX)
                    val spd = 340f * cryoMul
                    val prevX = z.x
                    val prevY = z.y
                    moveCircleWithObstacles(z.x, z.y, z.radius, z.bossChargeDirX * spd * dt, z.bossChargeDirY * spd * dt) { nx, ny ->
                        z.x = nx; z.y = ny
                    }
                    // Таранный удар разгона — строго один раз за рывок
                    if (!z.attackHitDealt) {
                        for (p in players) {
                            if (!p.alive || p.downed || p.invulnTimer > 0f || p.dashTimer > 0f) continue
                            if (hypot(p.x - z.x, p.y - z.y) <= z.radius + PLAYER_RADIUS + 4f &&
                                hasLineOfSight(z.x, z.y, p.x, p.y, 0f)
                            ) {
                                z.attackDirX = z.bossChargeDirX
                                z.attackDirY = z.bossChargeDirY
                                applyZombieMeleeImpact(z, p, knockback = 30f, events = events)
                                break
                            }
                        }
                    }
                    if (hypot(z.x - prevX, z.y - prevY) < spd * dt * 0.35f) {
                        z.bossChargeTimer = 0f
                        z.attackHitDealt = false
                        z.stunTimer = 1.2f
                        spawnShockwave(z.x, z.y, 110f, Color(0xFFF97316))
                    } else if (z.bossChargeTimer <= 0f) {
                        z.attackHitDealt = false
                    }
                    return
                }
                if (z.bossTelegraphTimer > 0f) {
                    z.bossTelegraphTimer -= dt
                    z.angle = atan2(z.bossChargeDirY, z.bossChargeDirX)
                    if (z.bossTelegraphTimer <= 0f) {
                        z.bossChargeTimer = 0.65f
                        z.attackHitDealt = false
                    }
                    return
                }
                if (!inBossMelee && z.attackCooldown <= 0f && dist <= 420f) {
                    z.attackCooldown = if (z.bossPhase2) 3.0f else 4.2f
                    z.bossChargeDirX = dx / dist
                    z.bossChargeDirY = dy / dist
                    z.bossTelegraphMax = 0.70f
                    z.bossTelegraphTimer = 0.70f
                }
                if (z.bossSecondaryTelegraphTimer > 0f) {
                    z.bossSecondaryTelegraphTimer -= dt
                    if (z.bossSecondaryTelegraphTimer <= 0f) {
                        repeat(6) { idx ->
                            val a = z.bossAimAngle + (idx - 2.5f) * 0.16f
                            enemyProjectiles.add(
                                EnemyProjectileEntity(
                                    x = z.x, y = z.y,
                                    vx = cos(a) * 340f, vy = sin(a) * 340f,
                                    radius = 7f, damage = (16f * difficulty.damageMul).roundToInt(),
                                    color = Color(0xFFFFB74D), leavesAcidPool = false
                                )
                            )
                        }
                    }
                } else if (!inBossMelee && z.bossPhase2 && z.secondaryCooldown <= 0f && z.bossTelegraphTimer <= 0f) {
                    z.secondaryCooldown = 2.6f
                    z.bossAimAngle = baseAng
                    z.bossSecondaryTelegraphMax = 0.45f
                    z.bossSecondaryTelegraphTimer = 0.45f
                }
            }
            ZombieBossType.WICKER_APEX -> {
                if (z.bossSecondaryTelegraphTimer > 0f) {
                    z.bossSecondaryTelegraphTimer -= dt
                    if (z.bossSecondaryTelegraphTimer <= 0f) {
                        spawnParticles(z.x, z.y, 14, boss.accentColor, 40f..180f)
                        z.x = z.bossBlinkDestX
                        z.y = z.bossBlinkDestY
                        resolveCircleAgainstObstacles(z.x, z.y, z.radius) { nx, ny -> z.x = nx; z.y = ny }
                        spawnShockwave(z.x, z.y, 85f, boss.accentColor)
                    }
                } else if (!inBossMelee && z.secondaryCooldown <= 0f && dist > 160f) {
                    z.secondaryCooldown = if (z.bossPhase2) 4.4f else 5.8f
                    val flankAng = baseAng + (if (random.nextBoolean()) 1.2f else -1.2f)
                    var destX = (target.x + cos(flankAng) * 140f).coerceIn(40f, WORLD_W - 40f)
                    var destY = (target.y + sin(flankAng) * 140f).coerceIn(40f, WORLD_H - 40f)
                    resolveCircleAgainstObstacles(destX, destY, z.radius) { nx, ny -> destX = nx; destY = ny }
                    z.bossBlinkDestX = destX
                    z.bossBlinkDestY = destY
                    z.bossSecondaryTelegraphMax = 0.52f
                    z.bossSecondaryTelegraphTimer = 0.52f
                }
                if (z.bossTelegraphTimer > 0f) {
                    z.bossTelegraphTimer -= dt
                    if (z.bossTelegraphTimer <= 0f) {
                        val lanes = if (z.bossPhase2) 5 else 3
                        repeat(lanes) { idx ->
                            val a = z.bossAimAngle + (idx - (lanes - 1) * 0.5f) * 0.24f
                            enemyProjectiles.add(
                                EnemyProjectileEntity(
                                    x = z.x, y = z.y,
                                    vx = cos(a) * 360f, vy = sin(a) * 360f,
                                    radius = 8.5f, damage = (20f * difficulty.damageMul).roundToInt(),
                                    color = boss.accentColor, leavesAcidPool = false
                                )
                            )
                        }
                    }
                } else if (!inBossMelee && z.attackCooldown <= 0f && z.bossSecondaryTelegraphTimer <= 0f) {
                    z.attackCooldown = if (z.bossPhase2) 1.7f else 2.4f
                    z.bossAimAngle = baseAng
                    z.bossTelegraphMax = 0.42f
                    z.bossTelegraphTimer = 0.42f
                }
            }
        }

        val bossSpecialActive = z.bossTelegraphTimer > 0f || z.bossSecondaryTelegraphTimer > 0f || z.bossChargeTimer > 0f
        if (!bossSpecialActive) {
            if (z.attackPhase == ZombieAttackPhase.IDLE) {
                val bossMeleeKind = meleeKindFor(z)
                val meleeStart = attackStartRange(z, bossMeleeKind)
                if (z.meleeCooldown <= 0f && dist <= meleeStart && hasLineOfSight(z.x, z.y, target.x, target.y, 0f)) {
                    startZombieAttack(z, bossMeleeKind, dx, dy)
                }
            }
            if (z.attackPhase != ZombieAttackPhase.IDLE) {
                advanceZombieAttackStep(z, target, cryoMul, dt, events)
            }
        }

        val activeMelee = z.attackPhase != ZombieAttackPhase.IDLE
        val phaseSpd = if (z.bossPhase2) 1.22f else 1.0f
        val meleeSpdMul = if (activeMelee) {
            val spec = attackSpecFor(z.attackKind)
            when (z.attackPhase) {
                ZombieAttackPhase.WINDUP -> spec.windupSpeedMul
                ZombieAttackPhase.STRIKE -> spec.strikeSpeedMul
                ZombieAttackPhase.RECOVERY -> spec.recoverySpeedMul
                ZombieAttackPhase.IDLE -> 1.0f
            }
        } else 1.0f
        val steered = if (activeMelee && z.attackPhase != ZombieAttackPhase.RECOVERY) {
            atan2(z.attackDirY, z.attackDirX)
        } else {
            steerAroundObstacles(z.x, z.y, z.radius, baseAng)
        }
        z.angle = steered
        val spd = z.baseSpeed * phaseSpd * meleeSpdMul * cryoMul
        z.walkPhase += dt * (if (activeMelee) 2.5f else 5.5f) * cryoMul
        moveCircleWithObstacles(z.x, z.y, z.radius, cos(steered) * spd * dt, sin(steered) * spd * dt) { nx, ny ->
            z.x = nx; z.y = ny
        }
    }

    private fun updateEnemyProjectiles(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in enemyProjectiles.indices.reversed()) {
            val sp = enemyProjectiles[i]
            sp.x += sp.vx * dt
            sp.y += sp.vy * dt
            sp.life -= dt

            var hitWall = sp.x < 0f || sp.x > WORLD_W || sp.y < 0f || sp.y > WORLD_H
            if (!hitWall) {
                for (obs in mapLayout.obstacles) {
                    if (obs.blocksBullets && circleIntersectsRect(sp.x, sp.y, sp.radius, obs)) {
                        hitWall = true
                        break
                    }
                }
            }
            if (sp.life <= 0f || hitWall) {
                if (sp.leavesAcidPool) {
                    spawnAcidPool(sp.x, sp.y, radius = 44f, duration = 3.0f, dps = 10f * difficulty.damageMul)
                }
                enemyProjectiles.removeAt(i)
                continue
            }

            var consumed = false
            for (p in players) {
                if (!p.alive || p.downed || p.invulnTimer > 0f) continue
                if (hypot(p.x - sp.x, p.y - sp.y) <= PLAYER_RADIUS + sp.radius) {
                    if (sp.leavesAcidPool) {
                        p.acidSlowTimer = max(p.acidSlowTimer, 2.2f)
                        spawnAcidPool(sp.x, sp.y, radius = 44f, duration = 3.0f, dps = 10f * difficulty.damageMul)
                    }
                    damagePlayer(p, sp.damage, events, sourceX = sp.x, sourceY = sp.y, cause = ZombieDeathCause.PROJECTILE)
                    consumed = true
                    break
                }
            }
            if (consumed) enemyProjectiles.removeAt(i)
        }
    }

    private fun damagePlayer(
        p: PlayerActor,
        rawDamage: Int,
        events: MutableList<ZombieSoundEvent>,
        sourceX: Float = Float.NaN,
        sourceY: Float = Float.NaN,
        attackerId: Int = -1,
        cause: ZombieDeathCause = ZombieDeathCause.UNKNOWN
    ): Boolean {
        if (!p.alive || p.downed || p.invulnTimer > 0f) return false
        p.lastHitFromX = sourceX
        p.lastHitFromY = sourceY
        p.lastHitAttackerId = attackerId
        p.lastDeathCause = cause
        val armorResist = p.computeArmorResist(computeTeamMedicAuraBonus())
        var dmg = max(1, (rawDamage * (1f - armorResist)).roundToInt())

        p.invulnTimer = difficulty.hitProtectionSec
        p.hurtFlash = 1.0f
        if (p.index == localPlayerIndex) {
            hurtFlash = 1.0f
            screenShake = max(screenShake, 0.28f)
        }

        if (p.shield > 0) {
            val absorbed = min(p.shield, dmg)
            p.shield -= absorbed
            dmg -= absorbed
        }

        if (dmg > 0) {
            p.hp = max(0, p.hp - dmg)
            // Штурмовик Node 1: Стим-инъектор
            if (p.hp in 1..(p.maxHp * 0.25f).roundToInt() &&
                p.loadout.selectedClass == ZombieClass.ASSAULT &&
                p.loadout.skillRank(1) > 0 &&
                p.stimShotCooldown <= 0f
            ) {
                val heal = max(10, (p.maxHp * (0.15f + p.loadout.skillRank(1) * 0.03f)).roundToInt())
                p.hp = min(p.maxHp, p.hp + heal)
                p.stimShotCooldown = 35f
                addPopup(p.x, p.y - 28f, "СТИМ +$heal HP", ZombieClass.ASSAULT.accentColor)
                emitSound(ZombieSoundEvent.SKILL, events, p.x, p.y)
            }
        }

        if (p.hp <= 0) {
            val standingAllies = players.count { it.alive && !it.downed && it !== p }
            if (difficulty == ZombieDifficulty.NORMAL && p.emergencyReviveAvailable) {
                p.emergencyReviveAvailable = false
                p.hp = max(1, (p.maxHp * 0.50f).roundToInt())
                p.shield = min(p.maxShield, p.shield + 35)
                p.invulnTimer = 2.5f
                spawnShockwave(p.x, p.y, 130f, Color(0xFF2EE59D))
                addPopup(p.x, p.y - 28f, "АВТО-РЕАНИМАЦИЯ!", Color(0xFF2EE59D))
                emitSound(ZombieSoundEvent.REVIVE, events, p.x, p.y)
                for (z in zombies) {
                    val d = hypot(z.x - p.x, z.y - p.y)
                    if (d in 1f..135f) {
                        z.vx += (z.x - p.x) / d * 320f
                        z.vy += (z.y - p.y) / d * 320f
                    }
                }
            } else if (standingAllies > 0) {
                p.downed = true
                p.bleedoutTimer = DOWNED_BLEEDOUT_SEC
                p.reviveProgress = 0f
                addPopup(p.x, p.y - 28f, "РАНЕН! НУЖНА ПОМОЩЬ", Color(0xFFFF3B5C))
                emitSound(ZombieSoundEvent.PLAYER_HIT, events, p.x, p.y)
            } else {
                p.alive = false
                p.downed = false
                lastFallenPlayerIndex = p.index
                emitSound(ZombieSoundEvent.PLAYER_HIT, events, p.x, p.y)
            }
        } else {
            emitSound(ZombieSoundEvent.PLAYER_HIT, events, p.x, p.y)
        }
        return true
    }

    // ==================== Карта, поля, турели и лут ====================

    private fun updateVentsAndPads(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (v in vents) {
            v.cycleTimer += dt
            if (v.cycleTimer >= v.def.periodSec) {
                v.cycleTimer -= v.def.periodSec
            }
            v.isActive = v.cycleTimer >= (v.def.periodSec - v.def.activeSec)
            if (v.isActive) {
                val dmg = v.def.dps * dt
                for (p in players) {
                    if (p.alive && !p.downed && hypot(p.x - v.def.x, p.y - v.def.y) <= v.def.radius) {
                        if (v.def.kind == ZombieVentKind.ACID) p.acidSlowTimer = max(p.acidSlowTimer, 1.0f)
                        if (random.nextFloat() < dmg * 0.25f && p.invulnTimer <= 0f) {
                            damagePlayer(p, 2, events, sourceX = v.def.x, sourceY = v.def.y, cause = ZombieDeathCause.ACID_HAZARD)
                        }
                    }
                }
                forEachDamageTarget { z ->
                    if (hypot(z.x - v.def.x, z.y - v.def.y) <= v.def.radius + z.radius) {
                        z.hp -= dmg * 0.55f
                        if (z.hp <= 0f) {
                            handleZombieDeath(z, localPlayerIndex, events)
                        }
                    }
                }
            }
        }
        for (pad in pads) {
            pad.cooldownTimer = max(0f, pad.cooldownTimer - dt)
        }
    }

    private fun updateActiveFields(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in activeFields.indices.reversed()) {
            val f = activeFields[i]
            f.life -= dt
            if (f.life <= 0f) {
                activeFields.removeAt(i)
                continue
            }
            when (f.kind) {
                ActiveFieldKind.HEALING_FIELD -> {
                    for (p in players) {
                        if (p.alive && !p.downed && hypot(p.x - f.x, p.y - f.y) <= f.radius) {
                            p.acidSlowTimer = 0f
                            if (p.hp < p.maxHp && random.nextFloat() < 12f * dt) {
                                p.hp = min(p.maxHp, p.hp + 1)
                            }
                        }
                    }
                    forEachDamageTarget { z ->
                        if (hypot(z.x - f.x, z.y - f.y) <= f.radius + z.radius) {
                            z.hp -= 18f * dt
                            if (z.hp <= 0f) handleZombieDeath(z, f.ownerIndex, events)
                        }
                    }
                }
                ActiveFieldKind.CRYO_ZONE -> {
                    for (z in zombies) {
                        if (hypot(z.x - f.x, z.y - f.y) <= f.radius + z.radius) {
                            z.cryoTimer = max(z.cryoTimer, 1.2f)
                        }
                    }
                }
            }
        }
    }

    private fun updateActiveTurrets(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in activeTurrets.indices.reversed()) {
            val t = activeTurrets[i]
            t.life -= dt
            if (t.life <= 0f) {
                activeTurrets.removeAt(i)
                continue
            }
            t.fireCooldown = max(0f, t.fireCooldown - dt)
            val target = findBestAutoAimTarget(
                fromX = t.x,
                fromY = t.y,
                maxRange = 380f,
                bulletRadius = 3.2f,
                preferredTargetId = t.lastTargetId
            )
            if (target != null) {
                t.lastTargetId = target.id
                t.angle = atan2(target.y - t.y, target.x - t.x)
                if (t.fireCooldown <= 0f) {
                    t.fireCooldown = 0.16f
                    val mx = t.x + cos(t.angle) * 14f
                    val my = t.y + sin(t.angle) * 14f
                    bullets.add(
                        BulletEntity(
                            x = mx, y = my, prevX = mx, prevY = my,
                            vx = cos(t.angle) * 860f, vy = sin(t.angle) * 860f,
                            damage = t.damage, knockback = 45f, radius = 3.2f,
                            pierceLeft = 0, blastRadius = 0f, isPlasmaBurn = false,
                            critChance = 0.05f, canConcuss = false, ownerIndex = t.ownerIndex,
                            color = Color(0xFF38BDF8)
                        )
                    )
                    emitSound(ZombieSoundEvent.SHOT_RIFLE, events, mx, my)
                }
            }
        }
    }

    private fun updateHazardPools(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in hazardPools.indices.reversed()) {
            val pool = hazardPools[i]
            pool.life -= dt
            if (pool.life <= 0f) {
                hazardPools.removeAt(i)
                continue
            }
            for (p in players) {
                if (p.alive && !p.downed && isPointInsideHazardPool(p.x, p.y, pool)) {
                    p.acidSlowTimer = max(p.acidSlowTimer, 0.85f)
                    if (p.acidDamageTickTimer <= 0f && p.invulnTimer <= 0f) {
                        val tickDmg = (pool.dps * 0.45f).roundToInt().coerceAtLeast(3)
                        if (damagePlayer(p, tickDmg, events, sourceX = pool.x, sourceY = pool.y, cause = ZombieDeathCause.ACID_HAZARD)) {
                            p.acidDamageTickTimer = 0.45f
                        }
                    }
                }
            }
        }
    }

    private fun updatePickups(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in pickups.indices.reversed()) {
            val pk = pickups[i]
            pk.age += dt
            if (pk.age >= pk.maxLife) {
                pickups.removeAt(i)
                continue
            }
            var collectedBy: PlayerActor? = null
            for (p in players) {
                if (!p.alive || p.downed) continue
                if (hypot(p.x - pk.x, p.y - pk.y) <= PLAYER_RADIUS + 20f) {
                    collectedBy = p
                    break
                }
            }
            if (collectedBy != null) {
                pickups.removeAt(i)
                when (pk.kind) {
                    ZombiePickupKind.MEDKIT -> {
                        val heal = max(25, (collectedBy.maxHp * 0.30f).roundToInt())
                        collectedBy.hp = min(collectedBy.maxHp, collectedBy.hp + heal)
                    }
                    ZombiePickupKind.AMMO_CRATE -> {
                        for (slot in 0..2) {
                            val w = collectedBy.weaponAt(slot) ?: continue
                            if (w.reserveMax > 0) {
                                val addAmt = max(w.effectiveMagSize(collectedBy.loadout.tierOf(w), collectedBy.loadout.weaponLevelOf(w)) * 2, w.reserveMax / 3)
                                collectedBy.reserveAmmo[slot] = min(w.reserveMax, collectedBy.reserveAmmo[slot] + addAmt)
                            }
                        }
                    }
                    ZombiePickupKind.SHIELD -> {
                        collectedBy.shield = min(collectedBy.maxShield, collectedBy.shield + 40)
                    }
                    ZombiePickupKind.OVERDRIVE -> {
                        collectedBy.overdriveTimer = OVERDRIVE_DURATION_SEC
                    }
                    ZombiePickupKind.CREDITS_CACHE -> {
                        collectedBy.creditsEarned += 15
                    }
                    ZombiePickupKind.STRONGBOX -> {
                        collectedBy.creditsEarned += 30
                        collectedBy.xpEarned += 35
                    }
                }
                addPopup(pk.x, pk.y - 16f, pk.kind.label, pk.kind.color)
                spawnParticles(pk.x, pk.y, 12, pk.kind.color, 60f..170f)
                emitSound(ZombieSoundEvent.PICKUP, events, pk.x, pk.y)
            }
        }
    }

    // ==================== Геометрия коллизий и руление ====================

    private fun findTargetPlayer(zx: Float, zy: Float): PlayerActor? {
        var best: PlayerActor? = null
        var bestDist = Float.MAX_VALUE
        for (p in players) {
            if (!p.alive) continue
            val penalty = if (p.downed) 1.5f else 1.0f
            val d = hypot(p.x - zx, p.y - zy) * penalty
            if (d < bestDist) {
                bestDist = d
                best = p
            }
        }
        return best
    }

    internal fun bulletRadiusFor(weapon: ZombieWeaponDef?): Float = when (weapon?.category) {
        ZombieWeaponCategory.PLASMA -> 5.8f
        ZombieWeaponCategory.LAUNCHER -> 6.5f
        ZombieWeaponCategory.SNIPER -> 4.6f
        else -> 3.6f
    }

    /**
     * Проверка прямой видимости с учётом твёрдых препятствий (`obs.blocksBullets`) и радиуса пули.
     * Не выделяет объектов на куче и соответствует правилам столкновения снарядов в `updateBullets`.
     */
    fun illuminated(x: Float, y: Float): Boolean {
        if (!location.blackout) return true
        // Four emergency beacons illuminate the marked landing area.
        if (location == ZombieLocation.OUTPOST_7 &&
            hypot((x - 640f) / 210f, (y - 430f) / 135f) <= 1f) return true
        for (i in players.indices) {
            val p = players[i]
            if (!p.alive || p.downed) continue
            val dx = x - p.x
            val dy = y - p.y
            val distance = hypot(dx, dy)
            if (distance > 360f) continue
            if (distance > 86f && dx * cos(p.angle) + dy * sin(p.angle) < distance * 0.8660254f) continue
            if (hasLineOfSight(p.x, p.y, x, y, 0f)) return true
        }
        return false
    }

    fun hasLineOfSight(
        fromX: Float,
        fromY: Float,
        toX: Float,
        toY: Float,
        bulletRadius: Float = 3.6f,
        targetRadius: Float = 0f
    ): Boolean {
        val dx = toX - fromX
        val dy = toY - fromY
        val dist = hypot(dx, dy)
        if (dist <= 1f) return true
        val trim = min(dist * 0.45f, targetRadius * 0.55f)
        val endX = toX - (dx / dist) * trim
        val endY = toY - (dy / dist) * trim
        for (i in mapLayout.obstacles.indices) {
            val obs = mapLayout.obstacles[i]
            if (!obs.blocksBullets) continue
            if (segmentIntersectsExpandedRect(fromX, fromY, endX, endY, obs.x, obs.y, obs.w, obs.h, bulletRadius)) {
                return false
            }
        }
        return true
    }

    /**
     * Единый выбор доступной цели для автоогня игрока, турели и гостя в коопе:
     * один O(N) проход без сортировки, гистерезис 12% для защиты от дрожания прицела на близких дистанциях.
     */
    fun findBestAutoAimTarget(
        fromX: Float,
        fromY: Float,
        maxRange: Float,
        bulletRadius: Float = 3.6f,
        preferredTargetId: Int = -1
    ): ZombieEntity? {
        var best: ZombieEntity? = null
        var bestScoreSq = maxRange * maxRange
        val maxRangeSq = maxRange * maxRange
        for (i in zombies.indices) {
            val z = zombies[i]
            val dx = z.x - fromX
            val dy = z.y - fromY
            val dSq = dx * dx + dy * dy
            if (dSq > maxRangeSq) continue
            val scoreSq = if (z.id == preferredTargetId) dSq * 0.7744f else dSq
            if (scoreSq >= bestScoreSq) continue
            if (!illuminated(z.x, z.y)) continue
            if (!hasLineOfSight(fromX, fromY, z.x, z.y, bulletRadius, z.radius)) continue
            bestScoreSq = scoreSq
            best = z
        }
        return best
    }

    private fun segmentIntersectsExpandedRect(
        x1: Float, y1: Float, x2: Float, y2: Float,
        rx: Float, ry: Float, rw: Float, rh: Float,
        pad: Float
    ): Boolean {
        val minX = rx - pad
        val maxX = rx + rw + pad
        val minY = ry - pad
        val maxY = ry + rh + pad
        var tMin = 0f
        var tMax = 1f
        val dx = x2 - x1
        val dy = y2 - y1

        if (abs(dx) < 1e-6f) {
            if (x1 < minX || x1 > maxX) return false
        } else {
            val invD = 1f / dx
            var t1 = (minX - x1) * invD
            var t2 = (maxX - x1) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }

        if (abs(dy) < 1e-6f) {
            if (y1 < minY || y1 > maxY) return false
        } else {
            val invD = 1f / dy
            var t1 = (minY - y1) * invD
            var t2 = (maxY - y1) * invD
            if (t1 > t2) { val tmp = t1; t1 = t2; t2 = tmp }
            if (t1 > tMin) tMin = t1
            if (t2 < tMax) tMax = t2
            if (tMin > tMax) return false
        }
        return true
    }

    private fun findNearestZombie(x: Float, y: Float, maxRange: Float): ZombieEntity? =
        findBestAutoAimTarget(x, y, maxRange)

    private fun moveCircleWithObstacles(
        x: Float,
        y: Float,
        radius: Float,
        dx: Float,
        dy: Float,
        apply: (Float, Float) -> Unit
    ) {
        val nx = (x + dx).coerceIn(radius + 8f, WORLD_W - radius - 8f)
        val ny = (y + dy).coerceIn(radius + 8f, WORLD_H - radius - 8f)
        resolveCircleAgainstObstacles(nx, ny, radius, apply)
    }

    private fun resolveCircleAgainstObstacles(
        cx: Float,
        cy: Float,
        radius: Float,
        apply: (Float, Float) -> Unit
    ) {
        var rx = cx
        var ry = cy
        for (obs in mapLayout.obstacles) {
            val closestX = rx.coerceIn(obs.x, obs.x + obs.w)
            val closestY = ry.coerceIn(obs.y, obs.y + obs.h)
            val dx = rx - closestX
            val dy = ry - closestY
            val distSq = dx * dx + dy * dy
            if (distSq < radius * radius) {
                if (distSq > 0.0001f) {
                    val dist = kotlin.math.sqrt(distSq)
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
        apply(
            rx.coerceIn(radius + 8f, WORLD_W - radius - 8f),
            ry.coerceIn(radius + 8f, WORLD_H - radius - 8f)
        )
    }

    private fun steerAroundObstacles(x: Float, y: Float, radius: Float, desiredAngle: Float): Float {
        val probe = radius + 22f
        if (!probeBlocked(x + cos(desiredAngle) * probe, y + sin(desiredAngle) * probe, radius * 0.8f)) {
            return desiredAngle
        }
        for (off in STEER_OFFSETS) {
            val cand = desiredAngle + off
            if (!probeBlocked(x + cos(cand) * probe, y + sin(cand) * probe, radius * 0.8f)) {
                return cand
            }
        }
        return desiredAngle
    }

    private fun probeBlocked(px: Float, py: Float, r: Float): Boolean {
        if (px < r + 8f || px > WORLD_W - r - 8f || py < r + 8f || py > WORLD_H - r - 8f) return true
        for (obs in mapLayout.obstacles) {
            if (circleIntersectsRect(px, py, r, obs)) return true
        }
        return false
    }

    private fun circleIntersectsRect(cx: Float, cy: Float, r: Float, rect: ZombieMapObstacle): Boolean {
        val closestX = cx.coerceIn(rect.x, rect.x + rect.w)
        val closestY = cy.coerceIn(rect.y, rect.y + rect.h)
        val dx = cx - closestX
        val dy = cy - closestY
        return dx * dx + dy * dy <= r * r
    }

    private fun segmentIntersectsCircle(
        x1: Float, y1: Float, x2: Float, y2: Float,
        cx: Float, cy: Float, r: Float
    ): Boolean {
        val dx = x2 - x1
        val dy = y2 - y1
        val lenSq = dx * dx + dy * dy
        if (lenSq <= 0.0001f) return hypot(cx - x1, cy - y1) <= r
        val t = (((cx - x1) * dx + (cy - y1) * dy) / lenSq).coerceIn(0f, 1f)
        val projX = x1 + t * dx
        val projY = y1 + t * dy
        return hypot(cx - projX, cy - projY) <= r
    }

    // ==================== Визуальные эффекты и события ====================

    private fun isHighPriorityNetEvent(kind: String): Boolean = when (kind) {
        "CASE_DROP",
        ZombieSoundEvent.KILL.name,
        ZombieSoundEvent.EXPLOSION.name,
        ZombieSoundEvent.DISMEMBER.name,
        ZombieSoundEvent.REVIVE.name,
        ZombieSoundEvent.BOSS_ROAR.name,
        ZombieSoundEvent.SHOT_ROCKET.name,
        ZombieSoundEvent.WAVE_CLEAR.name -> true
        else -> false
    }

    private fun emitSound(ev: ZombieSoundEvent, events: MutableList<ZombieSoundEvent>, x: Float, y: Float) {
        events.add(ev)
        if (isCoopMatch && isAuthoritativeHost) {
            if (pendingNetEvents.size < 48) {
                pendingNetEvents.add(DiscreteNetEvent(ev.name, x, y))
            } else if (isHighPriorityNetEvent(ev.name)) {
                val dropIdx = pendingNetEvents.indexOfFirst { !isHighPriorityNetEvent(it.kind) }
                if (dropIdx >= 0) {
                    pendingNetEvents.removeAt(dropIdx)
                    pendingNetEvents.add(DiscreteNetEvent(ev.name, x, y))
                }
            }
        }
    }

    private fun spawnParticles(x: Float, y: Float, count: Int, color: Color, speedRange: ClosedFloatingPointRange<Float>) {
        repeat(count) {
            if (particles.size >= 210) particles.removeAt(0)
            val ang = random.nextFloat() * 2f * PI.toFloat()
            val spd = speedRange.start + random.nextFloat() * (speedRange.endInclusive - speedRange.start)
            val maxL = 0.22f + random.nextFloat() * 0.28f
            particles.add(
                ParticleEntity(
                    x = x, y = y,
                    vx = cos(ang) * spd, vy = sin(ang) * spd,
                    life = maxL, maxLife = maxL,
                    radius = 2.4f + random.nextFloat() * 3.4f,
                    color = color
                )
            )
        }
    }

    private fun spawnShockwave(x: Float, y: Float, maxRadius: Float, color: Color, life: Float = 0.34f) {
        if (shockwaves.size >= 20) shockwaves.removeAt(0)
        shockwaves.add(ShockwaveEntity(x, y, maxRadius, life, life, color))
    }

    private fun addDecal(
        x: Float,
        y: Float,
        radius: Float,
        color: Color,
        isCrater: Boolean = false,
        dirAngle: Float = Float.NaN
    ) {
        val cap = if (reducedEffects) 42 else 72
        while (decals.size >= cap) decals.removeAt(0)
        val life = if (isCrater) 22f else 14f
        decals.add(GroundDecal(x, y, radius, life, life, color, isCrater = isCrater, dirAngle = dirAngle))
    }

    private fun addPopup(x: Float, y: Float, text: String, color: Color, isCrit: Boolean = false) {
        val isNumericDmg = text.firstOrNull()?.isDigit() == true
        if (isNumericDmg && !isCrit) {
            // Сдерживаем плотное наложение обычных цифр урона в толпе
            for (i in popups.indices.reversed()) {
                val p = popups[i]
                if (!p.isCrit && p.life > 0.65f && hypot(p.x - x, p.y - y) < 22f) {
                    p.y -= 10f
                    break
                }
            }
            var plainDmgCount = 0
            for (i in popups.indices) {
                val p = popups[i]
                if (!p.isCrit && p.text.firstOrNull()?.isDigit() == true) plainDmgCount++
            }
            if (plainDmgCount >= 10) {
                val oldestIdx = popups.indexOfFirst { !it.isCrit && it.text.firstOrNull()?.isDigit() == true }
                if (oldestIdx >= 0) popups.removeAt(oldestIdx)
            }
        }
        if (popups.size >= 16) popups.removeAt(0)
        popups.add(FloatingPopup(x, y, text, color, 0.85f, 0.85f, isCrit))
    }

    private fun updateVisualEffects(dt: Float) {
        for (i in particles.indices.reversed()) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) particles.removeAt(i) else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vx *= (1f - 3.6f * dt).coerceAtLeast(0.3f)
                p.vy *= (1f - 3.6f * dt).coerceAtLeast(0.3f)
            }
        }
        for (i in shockwaves.indices.reversed()) {
            shockwaves[i].life -= dt
            if (shockwaves[i].life <= 0f) shockwaves.removeAt(i)
        }
        for (i in decals.indices.reversed()) {
            decals[i].life -= dt
            if (decals[i].life <= 0f) decals.removeAt(i)
        }
        for (i in gibs.indices.reversed()) {
            val g = gibs[i]
            g.life -= dt
            if (g.life <= 0f) {
                gibs.removeAt(i)
                continue
            }
            if (!g.settled) {
                val nx = (g.x + g.vx * dt).coerceIn(8f, WORLD_W - 8f)
                val ny = (g.y + g.vy * dt).coerceIn(8f, WORLD_H - 8f)
                var blockedX = false
                var blockedY = false
                for (obs in mapLayout.obstacles) {
                    if (!obs.blocksBullets) continue
                    if (circleIntersectsRect(nx, g.y, 3.5f, obs)) blockedX = true
                    if (circleIntersectsRect(g.x, ny, 3.5f, obs)) blockedY = true
                }
                if (blockedX) g.vx *= -0.45f else g.x = nx
                if (blockedY) g.vy *= -0.45f else g.y = ny

                g.vz -= 520f * dt
                g.height += g.vz * dt
                g.angle += g.angularVel * dt

                if (g.height <= 0f) {
                    g.height = 0f
                    if (abs(g.vz) > 48f) {
                        g.vz = -g.vz * 0.30f
                        g.vx *= 0.56f
                        g.vy *= 0.56f
                        g.angularVel *= 0.55f
                        if (g.kind != ZombieGibKind.SHIELD_SHARD) {
                            addDecal(g.x, g.y, g.radius * 0.72f, g.bloodColor.copy(alpha = 0.85f))
                        }
                    } else {
                        g.vz = 0f
                        g.vx *= (1f - 9f * dt).coerceAtLeast(0.2f)
                        g.vy *= (1f - 9f * dt).coerceAtLeast(0.2f)
                        g.angularVel *= (1f - 9f * dt).coerceAtLeast(0.2f)
                        if (hypot(g.vx, g.vy) < 12f) {
                            g.vx = 0f
                            g.vy = 0f
                            g.angularVel = 0f
                            g.settled = true
                            if (g.kind != ZombieGibKind.SHIELD_SHARD) {
                                addDecal(g.x, g.y, g.radius * 0.85f, g.bloodColor.copy(alpha = 0.82f))
                            }
                        }
                    }
                }
            }
        }
        for (i in explosions.indices.reversed()) {
            explosions[i].age += dt
            if (explosions[i].age >= explosions[i].duration) explosions.removeAt(i)
        }
        for (i in dashGhosts.indices.reversed()) {
            dashGhosts[i].life -= dt
            if (dashGhosts[i].life <= 0f) dashGhosts.removeAt(i)
        }
        for (i in popups.indices.reversed()) {
            val pop = popups[i]
            pop.life -= dt
            pop.y -= 32f * dt
            if (pop.life <= 0f) popups.removeAt(i)
        }
        tickCaseDrops(dt)
    }

    private fun tickCaseDrops(dt: Float) {
        for (i in bossCaseDrops.indices.reversed()) {
            val drop = bossCaseDrops[i]
            drop.age += dt
            if (drop.pickupAge < 0f) {
                val dx = drop.x - localPlayer.x
                val dy = drop.y - localPlayer.y
                if (dx * dx + dy * dy > 42f * 42f && drop.age < 2.5f) continue
                drop.pickupAge = 0f
                spawnShockwave(localPlayer.x, localPlayer.y, 52f, drop.tier.accentColor, life = 0.32f)
            }
            drop.pickupAge += dt
            if (drop.pickupAge >= 2f) bossCaseDrops.removeAt(i)
        }
    }

    // ==================== Снимки состояния для кооператива (M2) ====================

    internal fun setClientWaveBanner(text: String, duration: Float = 2.4f) {
        waveBannerText = text
        waveBannerTimer = duration
    }

    internal fun tickClientWaveBanner(dt: Float) {
        if (waveBannerTimer > 0f) {
            waveBannerTimer = max(0f, waveBannerTimer - dt)
            if (waveBannerTimer <= 0f) waveBannerText = null
        }
    }

    internal fun moveLocalPlayerPredicted(dx: Float, dy: Float) {
        val p = localPlayer
        if (abs(dx) < 1e-5f && abs(dy) < 1e-5f) return
        moveCircleWithObstacles(p.x, p.y, PLAYER_RADIUS, dx, dy) { nx, ny ->
            p.x = nx
            p.y = ny
        }
    }

    internal fun predictLocalGuestDashStart(): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        val p = localPlayer
        if (!p.alive || p.downed) return false
        if (p.dashTimer > 0f || p.dashCooldownTimer > 0f) return false

        val moveLen = hypot(p.moveInputX, p.moveInputY)
        if (moveLen > 0.15f) {
            p.dashDirX = p.moveInputX / moveLen
            p.dashDirY = p.moveInputY / moveLen
        } else {
            val dx = p.aimTargetX - p.x
            val dy = p.aimTargetY - p.y
            val angle = if (p.hasAimTarget && hypot(dx, dy) > 4f) atan2(dy, dx) else p.angle
            p.dashDirX = cos(angle)
            p.dashDirY = sin(angle)
        }
        p.dashTimer = DASH_DURATION_SEC
        p.dashCooldownTimer = p.computeDashCooldown()
        screenShake = max(screenShake, 0.16f)
        spawnParticles(p.x, p.y, 8, p.loadout.selectedClass.accentColor, 60f..170f)
        return true
    }

    internal fun stepLocalGuestDash(dt: Float): Boolean {
        val p = localPlayer
        if (p.dashTimer <= 0f) return false
        val dashDt = min(dt, p.dashTimer)
        p.dashTimer = max(0f, p.dashTimer - dashDt)
        var distance = DASH_SPEED * dashDt
        while (distance > 0f) {
            val stride = min(distance, PLAYER_RADIUS * 0.75f)
            moveCircleWithObstacles(
                p.x, p.y, PLAYER_RADIUS, p.dashDirX * stride, p.dashDirY * stride
            ) { nx, ny ->
                p.x = nx
                p.y = ny
            }
            distance -= stride
        }
        if (dashGhosts.size < 14) {
            dashGhosts.add(DashGhost(p.x, p.y, p.angle, 0.22f, color = p.loadout.selectedClass.accentColor))
        }
        return true
    }

    /**
     * Ежекадровое обновление визуального состояния на стороне гостя (60/120 Гц):
     * монотонные часы рендера/таймера, затухание тряски и вспышек, и плавная камера по dt.
     */
    internal fun tickClientPresentation(dt: Float, authoritativeElapsedSec: Float? = null) {
        if (dt > 0f) {
            val targetElapsed = authoritativeElapsedSec
            if (targetElapsed != null && targetElapsed.isFinite()) {
                val err = targetElapsed - elapsedSec
                if (abs(err) > 0.45f && targetElapsed > elapsedSec) {
                    elapsedSec = targetElapsed
                } else {
                    val rate = (1f + err * 1.5f).coerceIn(0.92f, 1.08f)
                    elapsedSec += dt * rate
                }
            } else {
                elapsedSec += dt
            }
            screenShake = max(0f, screenShake - dt * 2.5f)
            hurtFlash = max(0f, hurtFlash - dt * 2.6f)
            blastFlash = max(0f, blastFlash - dt * 6.8f)
            tickClientWaveBanner(dt)
            for (i in dashGhosts.indices.reversed()) {
                dashGhosts[i].life -= dt
                if (dashGhosts[i].life <= 0f) dashGhosts.removeAt(i)
            }
            tickCaseDrops(dt)
            for (i in players.indices) {
                val p = players[i]
                if (p.apAmmoTimer > 0f) p.apAmmoTimer = max(0f, p.apAmmoTimer - dt)
                if (p.punchTimer > 0f) p.punchTimer = max(0f, p.punchTimer - dt)
            }
            updateCameraForDt(dt)
        }
    }

    fun applyClientSnapshot(
        waveNum: Int,
        waveBreak: Float,
        nextStatus: ZombieGameStatus,
        nextScore: Int,
        applyState: (ZombieShooterEngine) -> Unit
    ) {
        val enteringGameOver = nextStatus == ZombieGameStatus.GAME_OVER && status != ZombieGameStatus.GAME_OVER
        wave = waveNum
        if (wave > bestWave) bestWave = wave
        waveBreakTimer = waveBreak
        score = nextScore
        if (score > bestScore) bestScore = score
        if (enteringGameOver && lastDeathFinaleSnapshot == null) {
            // На клиенте коопа определяем последнего стоявшего игрока ДО сброса флагов в applyState
            val lastStanding = players.firstOrNull { it.alive && !it.downed }
                ?: players.firstOrNull { it.downed }
            if (lastStanding != null) lastFallenPlayerIndex = lastStanding.index
        }
        applyState(this)
        if (waveNum > 1 || (waveNum == 1 && waveBreak > 0f)) grantStarterCase()
        if (enteringGameOver && lastDeathFinaleSnapshot == null) {
            lastDeathFinaleSnapshot = captureDeathFinaleSnapshot()
        }
        status = nextStatus
    }
}
