package com.myplayer.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.isActive
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val ZOMBIE_PREFS = "baka_backer_zombie_shooter_prefs"
private const val KEY_ZOMBIE_BEST_SCORE = "zombie_best_score"
private const val KEY_ZOMBIE_BEST_WAVE = "zombie_best_wave"
private const val KEY_ZOMBIE_TOTAL_KILLS = "zombie_total_kills"

// ==================== Модели оружия, зомби и эффектов ====================

enum class ZombieWeapon(
    val shortTitle: String,
    val fireIntervalSec: Float,
    val damage: Float,
    val bulletSpeed: Float,
    val pellets: Int,
    val spreadRad: Float,
    val knockback: Float,
    val piercing: Boolean,
    val pickupAmmo: Int,
    val tracerColor: Color
) {
    PISTOL(
        shortTitle = "Пистолет",
        fireIntervalSec = 0.28f,
        damage = 28f,
        bulletSpeed = 760f,
        pellets = 1,
        spreadRad = 0.04f,
        knockback = 95f,
        piercing = false,
        pickupAmmo = -1,
        tracerColor = Color(0xFFFFE066)
    ),
    SHOTGUN(
        shortTitle = "Дробовик",
        fireIntervalSec = 0.62f,
        damage = 22f,
        bulletSpeed = 690f,
        pellets = 5,
        spreadRad = 0.34f,
        knockback = 210f,
        piercing = false,
        pickupAmmo = 18,
        tracerColor = Color(0xFFFF9F1C)
    ),
    RIFLE(
        shortTitle = "Автомат",
        fireIntervalSec = 0.115f,
        damage = 21f,
        bulletSpeed = 860f,
        pellets = 1,
        spreadRad = 0.085f,
        knockback = 65f,
        piercing = false,
        pickupAmmo = 60,
        tracerColor = Color(0xFF4CC9F0)
    ),
    PLASMA(
        shortTitle = "Плазма",
        fireIntervalSec = 0.36f,
        damage = 64f,
        bulletSpeed = 940f,
        pellets = 1,
        spreadRad = 0.015f,
        knockback = 135f,
        piercing = true,
        pickupAmmo = 20,
        tracerColor = Color(0xFFE040FB)
    )
}

enum class ZombieKind(
    val radius: Float,
    val baseHp: Float,
    val baseSpeed: Float,
    val contactDamage: Int,
    val scoreReward: Int
) {
    WALKER(radius = 16.5f, baseHp = 52f, baseSpeed = 72f, contactDamage = 1, scoreReward = 15),
    RUNNER(radius = 13.5f, baseHp = 32f, baseSpeed = 128f, contactDamage = 1, scoreReward = 25),
    SPITTER(radius = 15.5f, baseHp = 48f, baseSpeed = 64f, contactDamage = 1, scoreReward = 35),
    BRUTE(radius = 23.5f, baseHp = 190f, baseSpeed = 48f, contactDamage = 2, scoreReward = 70),
    BOSS(radius = 33f, baseHp = 580f, baseSpeed = 58f, contactDamage = 2, scoreReward = 250)
}

enum class ZombiePickupKind(val label: String, val color: Color) {
    MEDKIT("+2 HP", Color(0xFF2EE59D)),
    SHOTGUN("Дробовик", Color(0xFFFF9F1C)),
    RIFLE("Автомат", Color(0xFF4CC9F0)),
    PLASMA("Плазма", Color(0xFFE040FB)),
    SHIELD("Щит", Color(0xFF38BDF8)),
    OVERDRIVE("2× Урон", Color(0xFFFFEA00))
}

enum class ZombieGameStatus {
    READY,
    RUNNING,
    PAUSED,
    GAME_OVER
}

enum class ZombieSoundEvent {
    SHOT,
    HIT,
    KILL,
    PICKUP,
    DASH,
    PLAYER_HIT,
    WAVE_CLEAR,
    GAME_OVER
}

// ==================== Игровой движок (60 FPS, независимая физика мира) ====================

class ZombieShooterEngine(
    private val random: Random = Random(System.nanoTime())
) {
    companion object {
        const val WORLD_W = 540f
        const val WORLD_H = 660f
        const val PLAYER_RADIUS = 16f
        const val PLAYER_SPEED = 205f
        const val PLAYER_MAX_HP = 6
        const val DASH_DURATION_SEC = 0.16f
        const val DASH_COOLDOWN_SEC = 2.0f
        const val DASH_SPEED = 590f
        const val OVERDRIVE_DURATION_SEC = 8.0f
    }

    data class ZombieEntity(
        val id: Int,
        var x: Float,
        var y: Float,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var angle: Float = 0f,
        val kind: ZombieKind,
        var hp: Float,
        val maxHp: Float,
        val speed: Float,
        var hitFlash: Float = 0f,
        var walkPhase: Float = 0f,
        var spitCooldown: Float = 1.6f
    )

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
        val piercing: Boolean,
        val color: Color,
        var life: Float = 1.25f,
        val hitIds: HashSet<Int> = HashSet()
    )

    data class AcidSpitEntity(
        var x: Float,
        var y: Float,
        val vx: Float,
        val vy: Float,
        val radius: Float = 7.5f,
        var life: Float = 2.8f
    )

    data class PickupEntity(
        val x: Float,
        val y: Float,
        val kind: ZombiePickupKind,
        var age: Float = 0f,
        val maxLife: Float = 13f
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

    data class GroundDecal(
        val x: Float,
        val y: Float,
        val radius: Float,
        var life: Float,
        val maxLife: Float,
        val color: Color
    )

    data class DashGhost(
        val x: Float,
        val y: Float,
        val angle: Float,
        var life: Float,
        val maxLife: Float = 0.24f
    )

    data class FloatingPopup(
        var x: Float,
        var y: Float,
        val text: String,
        val color: Color,
        var life: Float,
        val maxLife: Float = 0.95f
    )

    var status: ZombieGameStatus = ZombieGameStatus.READY
        private set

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
    var wave: Int = 1
        private set

    var playerX: Float = WORLD_W * 0.5f
        private set
    var playerY: Float = WORLD_H * 0.5f
        private set
    var playerAngle: Float = -PI.toFloat() * 0.5f
        private set
    var playerHp: Int = PLAYER_MAX_HP
        private set
    var playerShield: Int = 0
        private set
    var invulnTimer: Float = 0f
        private set
    var muzzleFlashTimer: Float = 0f
        private set
    var playerWalkPhase: Float = 0f
        private set

    var currentWeapon: ZombieWeapon = ZombieWeapon.PISTOL
        private set
    val ammoMap = HashMap<ZombieWeapon, Int>().apply {
        put(ZombieWeapon.PISTOL, -1)
        put(ZombieWeapon.SHOTGUN, 0)
        put(ZombieWeapon.RIFLE, 0)
        put(ZombieWeapon.PLASMA, 0)
    }

    var dashTimer: Float = 0f
        private set
    var dashCooldownTimer: Float = 0f
        private set
    private var dashDirX: Float = 0f
    private var dashDirY: Float = -1f

    var overdriveTimer: Float = 0f
        private set
    var screenShake: Float = 0f
        private set
    var hurtFlash: Float = 0f
        private set
    var waveBannerText: String? = null
        private set
    var waveBannerTimer: Float = 0f
        private set
    var elapsedSec: Float = 0f
        private set

    var autoAimEnabled: Boolean = true
    var moveInputX: Float = 0f
    var moveInputY: Float = 0f
    var aimInputX: Float = 0f
    var aimInputY: Float = 0f
    var manualFiring: Boolean = false

    /** Прицел мышью (Desktop): направление задано, но без [manualFiring] выстрела нет. */
    var pointerAiming: Boolean = false

    val zombies = ArrayList<ZombieEntity>(64)
    val bullets = ArrayList<BulletEntity>(96)
    val acidSpits = ArrayList<AcidSpitEntity>(32)
    val pickups = ArrayList<PickupEntity>(12)
    val particles = ArrayList<ParticleEntity>(180)
    val decals = ArrayList<GroundDecal>(48)
    val dashGhosts = ArrayList<DashGhost>(12)
    val popups = ArrayList<FloatingPopup>(16)

    private var nextZombieId = 1
    private var fireCooldown = 0f
    private var zombiesLeftToSpawn = 0
    private var spawnCooldown = 0f
    private var waveBreakTimer = 0f
    private var bossSpawnedThisWave = false

    fun loadStats(prefs: SharedPreferences) {
        bestScore = prefs.getInt(KEY_ZOMBIE_BEST_SCORE, 0)
        bestWave = prefs.getInt(KEY_ZOMBIE_BEST_WAVE, 1).coerceAtLeast(1)
        totalKillsAllTime = prefs.getInt(KEY_ZOMBIE_TOTAL_KILLS, 0)
    }

    fun saveStats(prefs: SharedPreferences) {
        val nextBestScore = max(bestScore, score)
        val nextBestWave = max(bestWave, wave)
        bestScore = nextBestScore
        bestWave = nextBestWave
        prefs.edit()
            .putInt(KEY_ZOMBIE_BEST_SCORE, nextBestScore)
            .putInt(KEY_ZOMBIE_BEST_WAVE, nextBestWave)
            .putInt(KEY_ZOMBIE_TOTAL_KILLS, totalKillsAllTime)
            .apply()
    }

    fun startNewRun() {
        status = ZombieGameStatus.RUNNING
        score = 0
        killsThisRun = 0
        wave = 1

        playerX = WORLD_W * 0.5f
        playerY = WORLD_H * 0.52f
        playerAngle = -PI.toFloat() * 0.5f
        playerHp = PLAYER_MAX_HP
        playerShield = 0
        invulnTimer = 0f
        muzzleFlashTimer = 0f
        dashTimer = 0f
        dashCooldownTimer = 0f
        overdriveTimer = 0f
        screenShake = 0f
        hurtFlash = 0f
        fireCooldown = 0f
        playerWalkPhase = 0f

        currentWeapon = ZombieWeapon.PISTOL
        ammoMap[ZombieWeapon.PISTOL] = -1
        ammoMap[ZombieWeapon.SHOTGUN] = 0
        ammoMap[ZombieWeapon.RIFLE] = 0
        ammoMap[ZombieWeapon.PLASMA] = 0

        zombies.clear()
        bullets.clear()
        acidSpits.clear()
        pickups.clear()
        particles.clear()
        decals.clear()
        dashGhosts.clear()
        popups.clear()

        setupWave(1)
    }

    fun togglePause() {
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
        if (status == ZombieGameStatus.RUNNING) {
            status = ZombieGameStatus.PAUSED
            clearStickInputs()
        }
    }

    fun clearStickInputs() {
        moveInputX = 0f
        moveInputY = 0f
        aimInputX = 0f
        aimInputY = 0f
        manualFiring = false
    }

    fun selectWeapon(weapon: ZombieWeapon): Boolean {
        val ammo = ammoMap[weapon] ?: 0
        if (weapon != ZombieWeapon.PISTOL && ammo <= 0) return false
        currentWeapon = weapon
        return true
    }

    fun ammoFor(weapon: ZombieWeapon): Int = ammoMap[weapon] ?: 0

    fun triggerDash(): Boolean {
        if (status != ZombieGameStatus.RUNNING) return false
        if (dashTimer > 0f || dashCooldownTimer > 0f) return false

        val moveLen = hypot(moveInputX, moveInputY)
        if (moveLen > 0.15f) {
            dashDirX = moveInputX / moveLen
            dashDirY = moveInputY / moveLen
        } else {
            dashDirX = cos(playerAngle)
            dashDirY = sin(playerAngle)
        }
        dashTimer = DASH_DURATION_SEC
        dashCooldownTimer = DASH_COOLDOWN_SEC
        invulnTimer = max(invulnTimer, DASH_DURATION_SEC + 0.12f)
        screenShake = max(screenShake, 0.22f)
        spawnParticles(playerX, playerY, 10, Color(0xFF70E4FF), speedRange = 60f..180f)
        return true
    }

    private fun setupWave(waveNum: Int) {
        wave = waveNum
        if (wave > bestWave) bestWave = wave
        zombiesLeftToSpawn = 7 + waveNum * 4 + (waveNum / 3) * 2
        spawnCooldown = 0.45f
        bossSpawnedThisWave = false
        val isBossWave = waveNum % 5 == 0
        waveBannerText = if (isBossWave) "БОСС-ВОЛНА $waveNum!" else "ВОЛНА $waveNum"
        waveBannerTimer = 2.0f
    }

    fun step(rawDt: Float): List<ZombieSoundEvent> {
        val dt = rawDt.coerceIn(0f, 0.05f)
        val events = ArrayList<ZombieSoundEvent>(4)
        elapsedSec += dt

        screenShake = max(0f, screenShake - dt * 2.8f)
        hurtFlash = max(0f, hurtFlash - dt * 2.6f)
        muzzleFlashTimer = max(0f, muzzleFlashTimer - dt)
        if (waveBannerTimer > 0f) {
            waveBannerTimer = max(0f, waveBannerTimer - dt)
            if (waveBannerTimer == 0f) waveBannerText = null
        }

        updateVisualEffects(dt)

        if (status != ZombieGameStatus.RUNNING) {
            return events
        }

        invulnTimer = max(0f, invulnTimer - dt)
        dashCooldownTimer = max(0f, dashCooldownTimer - dt)
        overdriveTimer = max(0f, overdriveTimer - dt)
        fireCooldown = max(0f, fireCooldown - dt)

        // 1. Движение игрока / Рывок
        if (dashTimer > 0f) {
            dashTimer = max(0f, dashTimer - dt)
            playerX = (playerX + dashDirX * DASH_SPEED * dt).coerceIn(PLAYER_RADIUS + 8f, WORLD_W - PLAYER_RADIUS - 8f)
            playerY = (playerY + dashDirY * DASH_SPEED * dt).coerceIn(PLAYER_RADIUS + 8f, WORLD_H - PLAYER_RADIUS - 8f)
            if (dashGhosts.size < 10) {
                dashGhosts.add(DashGhost(playerX, playerY, playerAngle, 0.22f))
            }
        } else {
            val len = hypot(moveInputX, moveInputY)
            if (len > 0.06f) {
                val clamped = min(1f, len)
                val nx = moveInputX / len
                val ny = moveInputY / len
                val spd = PLAYER_SPEED * clamped
                playerX = (playerX + nx * spd * dt).coerceIn(PLAYER_RADIUS + 8f, WORLD_W - PLAYER_RADIUS - 8f)
                playerY = (playerY + ny * spd * dt).coerceIn(PLAYER_RADIUS + 8f, WORLD_H - PLAYER_RADIUS - 8f)
                playerWalkPhase += dt * 11f * clamped
            }
        }

        // 2. Прицеливание и стрельба (ручной правый стик имеет приоритет над автоприцелом)
        val aimMag = hypot(aimInputX, aimInputY)
        var shouldShoot = false
        if (aimMag > 0.18f) {
            playerAngle = atan2(aimInputY, aimInputX)
            shouldShoot = manualFiring || (aimMag > 0.30f && !pointerAiming)
        } else if (autoAimEnabled) {
            val nearest = findNearestZombie(maxRange = 460f)
            if (nearest != null) {
                playerAngle = atan2(nearest.y - playerY, nearest.x - playerX)
                shouldShoot = true
            } else if (hypot(moveInputX, moveInputY) > 0.15f) {
                playerAngle = atan2(moveInputY, moveInputX)
            }
        } else if (hypot(moveInputX, moveInputY) > 0.15f) {
            playerAngle = atan2(moveInputY, moveInputX)
        }

        if (shouldShoot && fireCooldown <= 0f) {
            fireCurrentWeapon(events)
        }

        // 3. Спавн зомби и переходы волн
        if (waveBreakTimer > 0f) {
            waveBreakTimer = max(0f, waveBreakTimer - dt)
            if (waveBreakTimer == 0f) {
                setupWave(wave + 1)
            }
        } else {
            if (zombiesLeftToSpawn > 0) {
                spawnCooldown -= dt
                val maxOnScreen = (14 + wave * 2).coerceAtMost(38)
                if (spawnCooldown <= 0f && zombies.size < maxOnScreen) {
                    spawnZombie()
                    zombiesLeftToSpawn--
                    spawnCooldown = (0.98f - wave * 0.055f).coerceIn(0.24f, 0.98f)
                }
            } else if (zombies.isEmpty()) {
                // Волна пройдена! Небольшой бонус лечения и пауза перед следующей
                if (playerHp < PLAYER_MAX_HP) {
                    playerHp = min(PLAYER_MAX_HP, playerHp + 1)
                    addPopup(playerX, playerY - 26f, "+1 HP", Color(0xFF2EE59D))
                }
                score += wave * 50
                if (score > bestScore) bestScore = score
                events.add(ZombieSoundEvent.WAVE_CLEAR)
                waveBreakTimer = 1.65f
                waveBannerText = "ВОЛНА $wave ПРОЙДЕНА!"
                waveBannerTimer = 1.55f
            }
        }

        // 4. Обновление пуль и попадания по зомби
        updateBullets(dt, events)

        // 5. Обновление зомби, их расталкивание, плевки кислотой и урон игроку
        updateZombies(dt, events)

        // 6. Обновление кислотных сгустков плевателей
        updateAcidSpits(dt, events)

        // 7. Подбор лута (аптечки, пушки, щит, 2x урон)
        updatePickups(dt, events)

        return events
    }

    private fun fireCurrentWeapon(events: MutableList<ZombieSoundEvent>) {
        var weapon = currentWeapon
        if (weapon != ZombieWeapon.PISTOL) {
            val left = ammoMap[weapon] ?: 0
            if (left <= 0) {
                currentWeapon = ZombieWeapon.PISTOL
                weapon = ZombieWeapon.PISTOL
            }
        }

        val overdriveMul = if (overdriveTimer > 0f) 2f else 1f
        val rateMul = if (overdriveTimer > 0f) 0.78f else 1f
        fireCooldown = weapon.fireIntervalSec * rateMul
        muzzleFlashTimer = 0.06f

        val barrelDist = PLAYER_RADIUS + 10f
        val muzzleX = playerX + cos(playerAngle) * barrelDist
        val muzzleY = playerY + sin(playerAngle) * barrelDist

        val pellets = weapon.pellets
        for (i in 0 until pellets) {
            val fanOffset = if (pellets > 1) {
                ((i.toFloat() / (pellets - 1).toFloat()) - 0.5f) * weapon.spreadRad +
                        (random.nextFloat() - 0.5f) * 0.06f
            } else {
                (random.nextFloat() - 0.5f) * weapon.spreadRad
            }
            val ang = playerAngle + fanOffset
            val spd = weapon.bulletSpeed * (if (pellets > 1) 0.92f + random.nextFloat() * 0.16f else 1f)
            bullets.add(
                BulletEntity(
                    x = muzzleX,
                    y = muzzleY,
                    prevX = muzzleX,
                    prevY = muzzleY,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * spd,
                    damage = weapon.damage * overdriveMul,
                    knockback = weapon.knockback,
                    radius = if (weapon == ZombieWeapon.PLASMA) 6.5f else 4.2f,
                    piercing = weapon.piercing,
                    color = if (overdriveTimer > 0f) Color(0xFFFFEA00) else weapon.tracerColor
                )
            )
        }

        if (weapon == ZombieWeapon.SHOTGUN) {
            screenShake = max(screenShake, 0.24f)
        } else if (weapon == ZombieWeapon.PLASMA) {
            screenShake = max(screenShake, 0.18f)
        }

        if (weapon != ZombieWeapon.PISTOL) {
            val remaining = ((ammoMap[weapon] ?: 0) - 1).coerceAtLeast(0)
            ammoMap[weapon] = remaining
            if (remaining == 0) {
                // Плавно переключаемся на лучшее доступное оружие с патронами или на пистолет
                val fallback = listOf(ZombieWeapon.PLASMA, ZombieWeapon.RIFLE, ZombieWeapon.SHOTGUN)
                    .firstOrNull { (ammoMap[it] ?: 0) > 0 } ?: ZombieWeapon.PISTOL
                currentWeapon = fallback
            }
        }
        events.add(ZombieSoundEvent.SHOT)
    }

    private fun spawnZombie() {
        val kind = when {
            wave % 5 == 0 && !bossSpawnedThisWave && zombiesLeftToSpawn <= 3 -> {
                bossSpawnedThisWave = true
                ZombieKind.BOSS
            }
            wave >= 4 && random.nextFloat() < (0.11f + wave * 0.012f).coerceAtMost(0.24f) -> ZombieKind.BRUTE
            wave >= 3 && random.nextFloat() < 0.18f -> ZombieKind.SPITTER
            wave >= 2 && random.nextFloat() < (0.24f + wave * 0.02f).coerceAtMost(0.42f) -> ZombieKind.RUNNER
            else -> ZombieKind.WALKER
        }

        // Спавн по периметру арены чуть за границами
        val margin = kind.radius + 14f
        val side = random.nextInt(4)
        val sx: Float
        val sy: Float
        when (side) {
            0 -> { sx = random.nextFloat() * WORLD_W; sy = -margin }
            1 -> { sx = random.nextFloat() * WORLD_W; sy = WORLD_H + margin }
            2 -> { sx = -margin; sy = random.nextFloat() * WORLD_H }
            else -> { sx = WORLD_W + margin; sy = random.nextFloat() * WORLD_H }
        }

        val hpScale = 1f + (wave - 1) * 0.14f
        val spdScale = 1f + min(wave - 1, 14) * 0.032f
        val totalHp = kind.baseHp * hpScale

        zombies.add(
            ZombieEntity(
                id = nextZombieId++,
                x = sx,
                y = sy,
                kind = kind,
                hp = totalHp,
                maxHp = totalHp,
                speed = kind.baseSpeed * spdScale,
                walkPhase = random.nextFloat() * 6.28f,
                spitCooldown = 1.4f + random.nextFloat() * 1.4f
            )
        )
    }

    private fun updateBullets(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in bullets.indices.reversed()) {
            val b = bullets[i]
            b.prevX = b.x
            b.prevY = b.y
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt

            if (b.life <= 0f || b.x < -30f || b.x > WORLD_W + 30f || b.y < -30f || b.y > WORLD_H + 30f) {
                bullets.removeAt(i)
                continue
            }

            var bulletConsumed = false
            for (zi in zombies.indices.reversed()) {
                val z = zombies[zi]
                if (z.id in b.hitIds) continue
                val hitDist = z.kind.radius + b.radius
                val dx = z.x - b.x
                val dy = z.y - b.y
                if (dx * dx + dy * dy <= hitDist * hitDist) {
                    b.hitIds.add(z.id)
                    z.hp -= b.damage
                    z.hitFlash = 0.11f

                    val bSpd = hypot(b.vx, b.vy).coerceAtLeast(1f)
                    val kbScale = when (z.kind) {
                        ZombieKind.BOSS -> 0.12f
                        ZombieKind.BRUTE -> 0.35f
                        else -> 1f
                    }
                    z.vx += (b.vx / bSpd) * b.knockback * kbScale
                    z.vy += (b.vy / bSpd) * b.knockback * kbScale

                    spawnParticles(b.x, b.y, 4, Color(0xFF7CFC00), speedRange = 55f..155f)

                    if (z.hp <= 0f) {
                        handleZombieKilled(zi, events)
                    } else {
                        events.add(ZombieSoundEvent.HIT)
                    }

                    if (!b.piercing) {
                        bulletConsumed = true
                        break
                    }
                }
            }

            if (bulletConsumed) {
                bullets.removeAt(i)
            }
        }
    }

    private fun handleZombieKilled(index: Int, events: MutableList<ZombieSoundEvent>) {
        val z = zombies.removeAt(index)
        killsThisRun++
        totalKillsAllTime++
        val reward = z.kind.scoreReward
        score += reward
        if (score > bestScore) bestScore = score

        val splatColor = when (z.kind) {
            ZombieKind.BOSS -> Color(0xFFFF3864)
            ZombieKind.SPITTER -> Color(0xFFA3E635)
            ZombieKind.RUNNER -> Color(0xFFFFB703)
            else -> Color(0xFF4ADE80)
        }
        val burstCount = if (z.kind == ZombieKind.BOSS) 28 else if (z.kind == ZombieKind.BRUTE) 16 else 10
        spawnParticles(z.x, z.y, burstCount, splatColor, speedRange = 55f..230f)

        if (decals.size >= 40) decals.removeAt(0)
        decals.add(
            GroundDecal(
                x = z.x,
                y = z.y,
                radius = z.kind.radius * (0.85f + random.nextFloat() * 0.45f),
                life = 7.5f,
                maxLife = 7.5f,
                color = splatColor.copy(alpha = 0.28f)
            )
        )

        if (z.kind == ZombieKind.BOSS || z.kind == ZombieKind.BRUTE) {
            screenShake = max(screenShake, if (z.kind == ZombieKind.BOSS) 0.72f else 0.35f)
            addPopup(z.x, z.y - z.kind.radius, "+$reward", Color(0xFFFFE066))
        }

        maybeSpawnLoot(z)
        events.add(ZombieSoundEvent.KILL)
    }

    private fun maybeSpawnLoot(z: ZombieEntity) {
        if (pickups.size >= 5) return
        val dropChance = when (z.kind) {
            ZombieKind.BOSS -> 1.0f
            ZombieKind.BRUTE -> 0.52f
            ZombieKind.SPITTER -> 0.20f
            else -> 0.11f
        }
        if (random.nextFloat() > dropChance) return

        val roll = random.nextFloat()
        val kind = when {
            playerHp <= PLAYER_MAX_HP - 2 && roll < 0.34f -> ZombiePickupKind.MEDKIT
            roll < 0.24f -> ZombiePickupKind.SHOTGUN
            roll < 0.48f -> ZombiePickupKind.RIFLE
            roll < 0.64f && wave >= 2 -> ZombiePickupKind.PLASMA
            roll < 0.80f -> ZombiePickupKind.SHIELD
            roll < 0.92f -> ZombiePickupKind.OVERDRIVE
            else -> ZombiePickupKind.MEDKIT
        }
        val px = z.x.coerceIn(36f, WORLD_W - 36f)
        val py = z.y.coerceIn(36f, WORLD_H - 36f)
        pickups.add(PickupEntity(px, py, kind))
    }

    private fun updateZombies(dt: Float, events: MutableList<ZombieSoundEvent>) {
        // 1. Погоня за игроком + затухание отброса + плевки
        for (z in zombies) {
            z.hitFlash = max(0f, z.hitFlash - dt)
            z.walkPhase += dt * (z.speed / 12f)

            val dx = playerX - z.x
            val dy = playerY - z.y
            val dist = hypot(dx, dy).coerceAtLeast(1f)
            z.angle = atan2(dy, dx)

            val desiredSpeed = if (z.kind == ZombieKind.SPITTER && dist < 175f) {
                -z.speed * 0.45f
            } else if (z.kind == ZombieKind.SPITTER && dist < 245f) {
                0f
            } else {
                z.speed
            }

            z.x += ((dx / dist) * desiredSpeed + z.vx) * dt
            z.y += ((dy / dist) * desiredSpeed + z.vy) * dt
            z.vx *= (1f - 7.5f * dt).coerceIn(0.2f, 1f)
            z.vy *= (1f - 7.5f * dt).coerceIn(0.2f, 1f)

            // Кислотные плевки (Плеватель и Босс)
            if (z.kind == ZombieKind.SPITTER || z.kind == ZombieKind.BOSS) {
                z.spitCooldown -= dt
                if (z.spitCooldown <= 0f && dist < 440f) {
                    if (z.kind == ZombieKind.BOSS) {
                        z.spitCooldown = 2.6f
                        for (k in -1..1) {
                            val ang = z.angle + k * 0.24f
                            acidSpits.add(AcidSpitEntity(z.x, z.y, cos(ang) * 235f, sin(ang) * 235f, radius = 9f))
                        }
                    } else {
                        z.spitCooldown = 2.4f + random.nextFloat() * 0.9f
                        acidSpits.add(AcidSpitEntity(z.x, z.y, (dx / dist) * 245f, (dy / dist) * 245f))
                    }
                }
            }
        }

        // 2. Мягкое расталкивание зомби друг от друга, чтобы не слипались в одну точку
        val count = zombies.size
        for (i in 0 until count) {
            val a = zombies[i]
            for (j in i + 1 until count) {
                val b = zombies[j]
                val dx = b.x - a.x
                val dy = b.y - a.y
                val minDist = (a.kind.radius + b.kind.radius) * 0.92f
                val distSq = dx * dx + dy * dy
                if (distSq in 0.001f..(minDist * minDist)) {
                    val d = sqrt(distSq)
                    val overlap = (minDist - d) * 0.45f
                    val nx = dx / d
                    val ny = dy / d
                    a.x -= nx * overlap
                    a.y -= ny * overlap
                    b.x += nx * overlap
                    b.y += ny * overlap
                }
            }
        }

        // 3. Проверка столкновения зомби с игроком
        if (invulnTimer <= 0f) {
            for (z in zombies) {
                val touchDist = PLAYER_RADIUS + z.kind.radius - 3f
                val dx = playerX - z.x
                val dy = playerY - z.y
                if (dx * dx + dy * dy <= touchDist * touchDist) {
                    applyPlayerDamage(z.kind.contactDamage, z.x, z.y, events)
                    break
                }
            }
        }
    }

    private fun updateAcidSpits(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in acidSpits.indices.reversed()) {
            val s = acidSpits[i]
            s.x += s.vx * dt
            s.y += s.vy * dt
            s.life -= dt
            if (s.life <= 0f || s.x < -20f || s.x > WORLD_W + 20f || s.y < -20f || s.y > WORLD_H + 20f) {
                acidSpits.removeAt(i)
                continue
            }
            val hitDist = PLAYER_RADIUS + s.radius - 2f
            val dx = playerX - s.x
            val dy = playerY - s.y
            if (dx * dx + dy * dy <= hitDist * hitDist) {
                acidSpits.removeAt(i)
                if (invulnTimer <= 0f) {
                    applyPlayerDamage(1, s.x, s.y, events)
                }
            }
        }
    }

    private fun applyPlayerDamage(amount: Int, sourceX: Float, sourceY: Float, events: MutableList<ZombieSoundEvent>) {
        var remaining = amount
        if (playerShield > 0) {
            val absorbed = min(playerShield, remaining)
            playerShield -= absorbed
            remaining -= absorbed
            addPopup(playerX, playerY - 24f, "ЩИТ!", Color(0xFF38BDF8))
        }
        if (remaining > 0) {
            playerHp = (playerHp - remaining).coerceAtLeast(0)
            hurtFlash = 1f
        }
        invulnTimer = 0.95f
        screenShake = max(screenShake, 0.58f)
        spawnParticles(playerX, playerY, 14, Color(0xFFFF3B5C), speedRange = 80f..220f)

        // Отталкиваем ближайших зомби при получении удара, чтобы не зажали насмерть мгновенно
        for (z in zombies) {
            val dx = z.x - playerX
            val dy = z.y - playerY
            val d = hypot(dx, dy).coerceAtLeast(1f)
            if (d < 105f) {
                z.vx += (dx / d) * 240f
                z.vy += (dy / d) * 240f
            }
        }
        // Небольшой отскок игрока от источника удара
        val rx = playerX - sourceX
        val ry = playerY - sourceY
        val rd = hypot(rx, ry).coerceAtLeast(1f)
        playerX = (playerX + (rx / rd) * 14f).coerceIn(PLAYER_RADIUS + 8f, WORLD_W - PLAYER_RADIUS - 8f)
        playerY = (playerY + (ry / rd) * 14f).coerceIn(PLAYER_RADIUS + 8f, WORLD_H - PLAYER_RADIUS - 8f)

        if (playerHp <= 0) {
            status = ZombieGameStatus.GAME_OVER
            if (score > bestScore) bestScore = score
            clearStickInputs()
            events.add(ZombieSoundEvent.GAME_OVER)
        } else {
            events.add(ZombieSoundEvent.PLAYER_HIT)
        }
    }

    private fun updatePickups(dt: Float, events: MutableList<ZombieSoundEvent>) {
        for (i in pickups.indices.reversed()) {
            val p = pickups[i]
            p.age += dt
            if (p.age >= p.maxLife) {
                pickups.removeAt(i)
                continue
            }
            val dist = hypot(playerX - p.x, playerY - p.y)
            if (dist <= PLAYER_RADIUS + 18f) {
                pickups.removeAt(i)
                when (p.kind) {
                    ZombiePickupKind.MEDKIT -> {
                        playerHp = min(PLAYER_MAX_HP, playerHp + 2)
                    }
                    ZombiePickupKind.SHOTGUN -> {
                        ammoMap[ZombieWeapon.SHOTGUN] = (ammoMap[ZombieWeapon.SHOTGUN] ?: 0) + ZombieWeapon.SHOTGUN.pickupAmmo
                        if (currentWeapon == ZombieWeapon.PISTOL) currentWeapon = ZombieWeapon.SHOTGUN
                    }
                    ZombiePickupKind.RIFLE -> {
                        ammoMap[ZombieWeapon.RIFLE] = (ammoMap[ZombieWeapon.RIFLE] ?: 0) + ZombieWeapon.RIFLE.pickupAmmo
                        if (currentWeapon == ZombieWeapon.PISTOL) currentWeapon = ZombieWeapon.RIFLE
                    }
                    ZombiePickupKind.PLASMA -> {
                        ammoMap[ZombieWeapon.PLASMA] = (ammoMap[ZombieWeapon.PLASMA] ?: 0) + ZombieWeapon.PLASMA.pickupAmmo
                        currentWeapon = ZombieWeapon.PLASMA
                    }
                    ZombiePickupKind.SHIELD -> {
                        playerShield = min(3, playerShield + 2)
                    }
                    ZombiePickupKind.OVERDRIVE -> {
                        overdriveTimer = OVERDRIVE_DURATION_SEC
                    }
                }
                addPopup(p.x, p.y - 16f, p.kind.label, p.kind.color)
                spawnParticles(p.x, p.y, 12, p.kind.color, speedRange = 60f..170f)
                events.add(ZombieSoundEvent.PICKUP)
            }
        }
    }

    private fun findNearestZombie(maxRange: Float): ZombieEntity? {
        var best: ZombieEntity? = null
        var bestDistSq = maxRange * maxRange
        for (z in zombies) {
            val dx = z.x - playerX
            val dy = z.y - playerY
            val dSq = dx * dx + dy * dy
            if (dSq < bestDistSq) {
                bestDistSq = dSq
                best = z
            }
        }
        return best
    }

    private fun spawnParticles(x: Float, y: Float, count: Int, color: Color, speedRange: ClosedFloatingPointRange<Float>) {
        repeat(count) {
            if (particles.size >= 160) particles.removeAt(0)
            val ang = random.nextFloat() * 2f * PI.toFloat()
            val spd = speedRange.start + random.nextFloat() * (speedRange.endInclusive - speedRange.start)
            val maxL = 0.22f + random.nextFloat() * 0.28f
            particles.add(
                ParticleEntity(
                    x = x,
                    y = y,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * spd,
                    life = maxL,
                    maxLife = maxL,
                    radius = 2.4f + random.nextFloat() * 3.4f,
                    color = color
                )
            )
        }
    }

    private fun addPopup(x: Float, y: Float, text: String, color: Color) {
        if (popups.size >= 12) popups.removeAt(0)
        popups.add(FloatingPopup(x, y, text, color, 0.95f))
    }

    private fun updateVisualEffects(dt: Float) {
        for (i in particles.indices.reversed()) {
            val p = particles[i]
            p.life -= dt
            if (p.life <= 0f) {
                particles.removeAt(i)
            } else {
                p.x += p.vx * dt
                p.y += p.vy * dt
                p.vx *= (1f - 3.6f * dt).coerceAtLeast(0.3f)
                p.vy *= (1f - 3.6f * dt).coerceAtLeast(0.3f)
            }
        }
        for (i in decals.indices.reversed()) {
            decals[i].life -= dt
            if (decals[i].life <= 0f) decals.removeAt(i)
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
    }
}

internal object ZombieSession {
    private var engine: ZombieShooterEngine? = null

    fun getOrCreate(context: Context): ZombieShooterEngine {
        return engine ?: ZombieShooterEngine().also { created ->
            val prefs = context.applicationContext.getSharedPreferences(ZOMBIE_PREFS, Context.MODE_PRIVATE)
            created.loadStats(prefs)
            engine = created
        }
    }
}

// ==================== Палитра арены под темы мини-игр ====================

private data class ZombieArenaPalette(
    val screenBg: Color,
    val barBg: Color,
    val floorBg: Color,
    val floorGrid: Color,
    val borderColor: Color,
    val playerBody: Color,
    val playerAccent: Color,
    val walkerColor: Color,
    val runnerColor: Color,
    val spitterColor: Color,
    val bruteColor: Color,
    val bossColor: Color,
    val accent: Color,
    val onAccent: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val isNeon: Boolean
)

private fun buildZombiePalette(
    gameTheme: GameTheme,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    secondaryTheme: AppTheme,
    vividTheme: Boolean
): ZombieArenaPalette {
    val scheme = appThemeColorScheme(appTheme, amoledBlack, vividTheme)
    val secAccent = secondaryTheme.previewAccentFor(amoledBlack, vividTheme)
    return when (gameTheme) {
        GameTheme.CLASSIC -> ZombieArenaPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF0E1210),
            barBg = if (amoledBlack) Color(0xFF101512) else Color(0xFF171E1A),
            floorBg = if (amoledBlack) Color(0xFF090C0A) else Color(0xFF141B17),
            floorGrid = Color(0xFF28382F).copy(alpha = 0.45f),
            borderColor = if (vividTheme) Color(0xFF00FF44).copy(alpha = 0.72f) else Color(0xFF52796F),
            playerBody = Color(0xFF38BDF8),
            playerAccent = Color(0xFFE0F2FE),
            walkerColor = if (vividTheme) Color(0xFF00FF44) else Color(0xFF52B788),
            runnerColor = if (vividTheme) Color(0xFFFFEA00) else Color(0xFFF4A261),
            spitterColor = Color(0xFFA3E635),
            bruteColor = if (vividTheme) Color(0xFFFF0033) else Color(0xFFE76F51),
            bossColor = Color(0xFFFF1E56),
            accent = if (vividTheme) Color(0xFF00FF44) else Color(0xFF74C69D),
            onAccent = Color(0xFF061A0E),
            textPrimary = Color(0xFFECFDF3),
            textMuted = Color(0xFF93ADA0),
            isNeon = vividTheme
        )
        GameTheme.NEON -> ZombieArenaPalette(
            screenBg = if (amoledBlack) Color.Black else Color(0xFF070912),
            barBg = Color(0xFF101526),
            floorBg = Color(0xFF0A0D1A),
            floorGrid = scheme.primary.copy(alpha = 0.14f),
            borderColor = scheme.primary.copy(alpha = if (vividTheme) 0.85f else 0.58f),
            playerBody = scheme.primary,
            playerAccent = Color.White,
            walkerColor = Color(0xFF39FF14),
            runnerColor = Color(0xFFFFEA00),
            spitterColor = Color(0xFFB8FF00),
            bruteColor = secAccent,
            bossColor = Color(0xFFFF0055),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            textPrimary = Color(0xFFEAF0FF),
            textMuted = Color(0xFF8F9BB8),
            isNeon = true
        )
        GameTheme.SIMPLE -> ZombieArenaPalette(
            screenBg = if (amoledBlack) Color.Black else scheme.background,
            barBg = scheme.surface,
            floorBg = lerp(scheme.background, scheme.surface, 0.65f),
            floorGrid = scheme.onBackground.copy(alpha = 0.08f),
            borderColor = scheme.primary.copy(alpha = if (vividTheme) 0.62f else 0.35f),
            playerBody = scheme.primary,
            playerAccent = scheme.onPrimary,
            walkerColor = Color(0xFF4ADE80),
            runnerColor = Color(0xFFFBBF24),
            spitterColor = Color(0xFFA3E635),
            bruteColor = secAccent,
            bossColor = Color(0xFFEF4444),
            accent = scheme.primary,
            onAccent = scheme.onPrimary,
            textPrimary = scheme.onBackground,
            textMuted = scheme.onSurfaceVariant,
            isNeon = vividTheme
        )
    }
}

// ==================== Отрисовка арены шутера на Canvas ====================

@Composable
private fun ZombieArenaCanvas(
    engine: ZombieShooterEngine,
    frameTickProvider: () -> Int,
    palette: ZombieArenaPalette,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        @Suppress("UNUSED_EXPRESSION")
        frameTickProvider()

        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val sx = size.width / ZombieShooterEngine.WORLD_W
        val sy = size.height / ZombieShooterEngine.WORLD_H
        val s = min(sx, sy)

        val shakePx = engine.screenShake * 10.dp.toPx()
        val shakeX = if (shakePx > 0.2f) sin(engine.elapsedSec * 85f) * shakePx else 0f
        val shakeY = if (shakePx > 0.2f) cos(engine.elapsedSec * 97f) * shakePx else 0f

        drawRect(palette.floorBg)

        withTransform({
            if (shakeX != 0f || shakeY != 0f) translate(shakeX, shakeY)
        }) {
            // 1. Тактическая сетка пола
            val gridStep = 45f
            var gx = gridStep
            while (gx < ZombieShooterEngine.WORLD_W) {
                drawLine(palette.floorGrid, Offset(gx * sx, 0f), Offset(gx * sx, size.height), strokeWidth = 1f)
                gx += gridStep
            }
            var gy = gridStep
            while (gy < ZombieShooterEngine.WORLD_H) {
                drawLine(palette.floorGrid, Offset(0f, gy * sy), Offset(size.width, gy * sy), strokeWidth = 1f)
                gy += gridStep
            }

            // 2. Следы на полу от поверженных зомби
            for (d in engine.decals) {
                val a = (d.life / d.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                drawCircle(
                    color = d.color.copy(alpha = d.color.alpha * a),
                    radius = (d.radius * s).coerceAtLeast(2f),
                    center = Offset(d.x * sx, d.y * sy)
                )
            }

            // 3. Лут (аптечки, оружие, щит, 2x урон)
            for (p in engine.pickups) {
                val pulse = 1f + 0.14f * sin(engine.elapsedSec * 7f + p.age)
                val blink = p.maxLife - p.age < 2.5f && ((p.age * 10f).toInt() % 2 == 0)
                if (blink) continue
                val px = p.x * sx
                val py = p.y * sy
                val r = (12.5f * s * pulse).coerceAtLeast(4f)
                drawCircle(
                    color = p.kind.color.copy(alpha = 0.26f),
                    radius = r * 1.65f,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = palette.barBg,
                    radius = r,
                    center = Offset(px, py)
                )
                drawCircle(
                    color = p.kind.color,
                    radius = r,
                    center = Offset(px, py),
                    style = Stroke(width = (2.2f * s).coerceAtLeast(1.5f))
                )
                when (p.kind) {
                    ZombiePickupKind.MEDKIT -> {
                        val arm = r * 0.52f
                        val thick = (r * 0.30f).coerceAtLeast(2f)
                        drawLine(p.kind.color, Offset(px - arm, py), Offset(px + arm, py), thick, StrokeCap.Round)
                        drawLine(p.kind.color, Offset(px, py - arm), Offset(px, py + arm), thick, StrokeCap.Round)
                    }
                    ZombiePickupKind.SHIELD -> {
                        drawCircle(p.kind.color.copy(alpha = 0.55f), r * 0.55f, Offset(px, py))
                    }
                    else -> {
                        // Ромб патронов / усиления
                        val d = r * 0.52f
                        val diamond = Path().apply {
                            moveTo(px, py - d)
                            lineTo(px + d, py)
                            lineTo(px, py + d)
                            lineTo(px - d, py)
                            close()
                        }
                        drawPath(diamond, color = p.kind.color)
                    }
                }
            }

            // 4. Призрачный след рывка игрока
            for (g in engine.dashGhosts) {
                val a = (g.life / g.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                drawCircle(
                    color = palette.playerBody.copy(alpha = a * 0.36f),
                    radius = (ZombieShooterEngine.PLAYER_RADIUS * s * (0.7f + 0.3f * a)).coerceAtLeast(2f),
                    center = Offset(g.x * sx, g.y * sy)
                )
            }

            // 5. Кислотные снаряды плевателей
            for (spit in engine.acidSpits) {
                val cx = spit.x * sx
                val cy = spit.y * sy
                val r = (spit.radius * s).coerceAtLeast(2.5f)
                drawCircle(Color(0xFFA3E635).copy(alpha = 0.32f), r * 1.8f, Offset(cx, cy))
                drawCircle(Color(0xFFA3E635), r, Offset(cx, cy))
                drawCircle(Color(0xFFECFCCB), r * 0.45f, Offset(cx, cy))
            }

            // 6. Трассеры пуль
            for (b in engine.bullets) {
                val p1 = Offset(b.prevX * sx, b.prevY * sy)
                val p2 = Offset(b.x * sx, b.y * sy)
                val thick = (b.radius * s * 1.15f).coerceAtLeast(2f)
                drawLine(b.color.copy(alpha = 0.42f), p1, p2, strokeWidth = thick * 2.1f, cap = StrokeCap.Round)
                drawLine(b.color, p1, p2, strokeWidth = thick, cap = StrokeCap.Round)
                drawCircle(Color.White, (b.radius * s * 0.55f).coerceAtLeast(1.5f), p2)
            }

            // 7. Зомби (вид сверху: вытянутые руки, плечи, голова, полоска HP у элитных)
            for (z in engine.zombies) {
                drawTopDownZombie(z, sx, sy, s, palette)
            }

            // 8. Игрок (лазерный прицел, корпус, руки с оружием, вспышка выстрела и щит)
            val blinkHide = engine.invulnTimer > 0f && engine.dashTimer <= 0f && ((engine.invulnTimer * 18f).toInt() % 2 == 0)
            if (!blinkHide) {
                drawTopDownPlayer(engine, sx, sy, s, palette)
            }

            // 9. Частицы
            for (pt in engine.particles) {
                val a = (pt.life / pt.maxLife.coerceAtLeast(0.01f)).coerceIn(0f, 1f)
                drawCircle(
                    color = pt.color.copy(alpha = a * 0.92f),
                    radius = (pt.radius * s * (0.4f + 0.6f * a)).coerceAtLeast(1.2f),
                    center = Offset(pt.x * sx, pt.y * sy)
                )
            }
        }

        // Красная вспышка по краям при получении урона
        if (engine.hurtFlash > 0.01f) {
            val rad = max(size.width, size.height) * 0.72f
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(0xFFFF1E42).copy(alpha = engine.hurtFlash * 0.48f)),
                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                    radius = rad.coerceAtLeast(2f)
                )
            )
        }
    }
}

private fun DrawScope.drawTopDownZombie(
    z: ZombieShooterEngine.ZombieEntity,
    sx: Float,
    sy: Float,
    s: Float,
    palette: ZombieArenaPalette
) {
    val cx = z.x * sx
    val cy = z.y * sy
    val r = (z.kind.radius * s).coerceAtLeast(4f)
    val baseColor = when (z.kind) {
        ZombieKind.WALKER -> palette.walkerColor
        ZombieKind.RUNNER -> palette.runnerColor
        ZombieKind.SPITTER -> palette.spitterColor
        ZombieKind.BRUTE -> palette.bruteColor
        ZombieKind.BOSS -> palette.bossColor
    }
    val bodyColor = if (z.hitFlash > 0f) Color.White else baseColor
    val darkOutline = lerp(baseColor, Color.Black, 0.55f)
    val deg = z.angle * (180f / PI.toFloat())
    val sway = sin(z.walkPhase) * r * 0.16f

    withTransform({
        rotate(degrees = deg, pivot = Offset(cx, cy))
    }) {
        if (palette.isNeon || z.kind == ZombieKind.BOSS) {
            drawCircle(baseColor.copy(alpha = 0.22f), r * 1.38f, Offset(cx, cy))
        }
        // Вытянутые вперёд руки зомби
        val armLen = r * 1.12f
        val armSpread = r * 0.62f
        val armW = (r * 0.34f).coerceAtLeast(2.5f)
        drawLine(
            color = bodyColor,
            start = Offset(cx + r * 0.15f, cy - armSpread),
            end = Offset(cx + armLen + sway, cy - armSpread * 0.72f),
            strokeWidth = armW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = bodyColor,
            start = Offset(cx + r * 0.15f, cy + armSpread),
            end = Offset(cx + armLen - sway, cy + armSpread * 0.72f),
            strokeWidth = armW,
            cap = StrokeCap.Round
        )

        // Тело и плечи
        drawCircle(color = bodyColor, radius = r, center = Offset(cx, cy))
        drawCircle(
            color = darkOutline,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = (1.6f * s).coerceAtLeast(1.2f))
        )

        // Голова и светящиеся глаза
        val headR = r * 0.62f
        drawCircle(color = lerp(bodyColor, Color.Black, 0.18f), radius = headR, center = Offset(cx + r * 0.08f, cy))
        val eyeColor = if (z.kind == ZombieKind.BOSS) Color(0xFFFFEA00) else Color(0xFFFF2A55)
        drawCircle(eyeColor, (r * 0.13f).coerceAtLeast(1.5f), Offset(cx + r * 0.44f, cy - r * 0.22f))
        drawCircle(eyeColor, (r * 0.13f).coerceAtLeast(1.5f), Offset(cx + r * 0.44f, cy + r * 0.22f))
    }

    // Полоска HP у Танков, Боссов или раненых зомби
    if (z.hp < z.maxHp || z.kind == ZombieKind.BOSS || z.kind == ZombieKind.BRUTE) {
        val barW = r * 2.1f
        val barH = (3.4f * s).coerceAtLeast(2.5f)
        val left = cx - barW * 0.5f
        val top = cy - r - barH - 4f * s
        val frac = (z.hp / z.maxHp.coerceAtLeast(1f)).coerceIn(0f, 1f)
        drawRoundRect(
            color = Color.Black.copy(alpha = 0.65f),
            topLeft = Offset(left, top),
            size = Size(barW, barH),
            cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f)
        )
        drawRoundRect(
            color = if (z.kind == ZombieKind.BOSS) Color(0xFFFF1E56) else baseColor,
            topLeft = Offset(left, top),
            size = Size(barW * frac, barH),
            cornerRadius = CornerRadius(barH * 0.5f, barH * 0.5f)
        )
    }
}

private fun DrawScope.drawTopDownPlayer(
    engine: ZombieShooterEngine,
    sx: Float,
    sy: Float,
    s: Float,
    palette: ZombieArenaPalette
) {
    val cx = engine.playerX * sx
    val cy = engine.playerY * sy
    val r = (ZombieShooterEngine.PLAYER_RADIUS * s).coerceAtLeast(5f)
    val deg = engine.playerAngle * (180f / PI.toFloat())

    // Аура 2× Урона
    if (engine.overdriveTimer > 0f) {
        drawCircle(
            color = Color(0xFFFFEA00).copy(alpha = 0.22f + 0.10f * sin(engine.elapsedSec * 14f)),
            radius = r * 1.72f,
            center = Offset(cx, cy),
            style = Stroke(width = (2.4f * s).coerceAtLeast(1.8f))
        )
    }

    // Кольцо щита
    if (engine.playerShield > 0) {
        drawCircle(
            color = Color(0xFF38BDF8).copy(alpha = 0.20f),
            radius = r * 1.48f,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = Color(0xFF38BDF8).copy(alpha = 0.85f),
            radius = r * 1.48f,
            center = Offset(cx, cy),
            style = Stroke(width = (2.2f * s).coerceAtLeast(1.8f))
        )
    }

    withTransform({
        rotate(degrees = deg, pivot = Offset(cx, cy))
    }) {
        // Тонкий лазерный луч прицела
        val laserLen = 115f * s
        drawLine(
            brush = Brush.horizontalGradient(
                colors = listOf(engine.currentWeapon.tracerColor.copy(alpha = 0.42f), Color.Transparent),
                startX = cx + r,
                endX = cx + r + laserLen
            ),
            start = Offset(cx + r, cy),
            end = Offset(cx + r + laserLen, cy),
            strokeWidth = (1.5f * s).coerceAtLeast(1.1f)
        )

        // Ствол оружия
        val gunLen = when (engine.currentWeapon) {
            ZombieWeapon.PISTOL -> r * 1.38f
            ZombieWeapon.SHOTGUN -> r * 1.65f
            ZombieWeapon.RIFLE -> r * 1.75f
            ZombieWeapon.PLASMA -> r * 1.68f
        }
        val gunThick = when (engine.currentWeapon) {
            ZombieWeapon.SHOTGUN -> r * 0.42f
            ZombieWeapon.PLASMA -> r * 0.46f
            else -> r * 0.30f
        }
        drawLine(
            color = Color(0xFF2B3242),
            start = Offset(cx + r * 0.25f, cy),
            end = Offset(cx + gunLen, cy),
            strokeWidth = (gunThick * 1.3f).coerceAtLeast(3f),
            cap = StrokeCap.Round
        )
        drawLine(
            color = engine.currentWeapon.tracerColor,
            start = Offset(cx + r * 0.55f, cy),
            end = Offset(cx + gunLen, cy),
            strokeWidth = (gunThick * 0.55f).coerceAtLeast(1.8f),
            cap = StrokeCap.Round
        )

        // Вспышка выстрела на дуле
        if (engine.muzzleFlashTimer > 0f) {
            val flashR = r * 0.72f
            drawCircle(
                color = engine.currentWeapon.tracerColor.copy(alpha = 0.85f),
                radius = flashR,
                center = Offset(cx + gunLen + flashR * 0.4f, cy)
            )
            drawCircle(
                color = Color.White,
                radius = flashR * 0.45f,
                center = Offset(cx + gunLen + flashR * 0.3f, cy)
            )
        }

        // Корпус выжившего
        if (palette.isNeon) {
            drawCircle(palette.playerBody.copy(alpha = 0.26f), r * 1.35f, Offset(cx, cy))
        }
        drawCircle(color = palette.playerBody, radius = r, center = Offset(cx, cy))
        drawCircle(
            color = palette.playerAccent,
            radius = r,
            center = Offset(cx, cy),
            style = Stroke(width = (1.8f * s).coerceAtLeast(1.4f))
        )
        // Визор / шлем
        drawRoundRect(
            color = palette.playerAccent,
            topLeft = Offset(cx + r * 0.10f, cy - r * 0.44f),
            size = Size(r * 0.50f, r * 0.88f),
            cornerRadius = CornerRadius(r * 0.22f, r * 0.22f)
        )
    }
}

// ==================== Виртуальный джойстик (независимый мультитач) ====================

@Composable
private fun VirtualJoystick(
    sizeDp: Dp,
    baseColor: Color,
    ringColor: Color,
    knobColor: Color,
    centerIcon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    enabled: Boolean,
    onMove: (x: Float, y: Float, active: Boolean) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isActive by remember { mutableStateOf(false) }

    LaunchedEffect(enabled) {
        if (!enabled) {
            knobOffset = Offset.Zero
            isActive = false
            onMove(0f, 0f, false)
        }
    }

    Box(
        modifier = Modifier
            .size(sizeDp)
            .clip(CircleShape)
            .background(baseColor)
            .border(
                width = if (isActive) 2.dp else 1.4.dp,
                color = if (isActive) knobColor else ringColor,
                shape = CircleShape
            )
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val centerX = size.width * 0.5f
                    val centerY = size.height * 0.5f
                    val maxRadius = (size.width * 0.34f).coerceAtLeast(10f)

                    fun update(pos: Offset) {
                        val dx = pos.x - centerX
                        val dy = pos.y - centerY
                        val dist = hypot(dx, dy)
                        val clamped = min(dist, maxRadius)
                        val nx = if (dist > 0.001f) dx / dist else 0f
                        val ny = if (dist > 0.001f) dy / dist else 0f
                        knobOffset = Offset(nx * clamped, ny * clamped)
                        val mag = clamped / maxRadius
                        onMove(nx * mag, ny * mag, true)
                    }

                    isActive = true
                    down.consume()
                    update(down.position)

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                            ?: event.changes.firstOrNull()
                        if (change == null || change.changedToUpIgnoreConsumed() || !change.pressed) {
                            break
                        }
                        change.consume()
                        update(change.position)
                    }

                    isActive = false
                    knobOffset = Offset.Zero
                    onMove(0f, 0f, false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val knobR = size.width * 0.22f
            drawCircle(
                color = ringColor.copy(alpha = 0.24f),
                radius = size.width * 0.34f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.2.dp.toPx())
            )
            val kx = cx + knobOffset.x
            val ky = cy + knobOffset.y
            drawCircle(
                color = knobColor.copy(alpha = if (isActive) 0.92f else 0.52f),
                radius = knobR,
                center = Offset(kx, ky)
            )
        }
        if (!isActive) {
            Icon(
                imageVector = centerIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/** Слот полосы оружия для клавиш 1–4. */
private fun weaponSlot(key: Key): Int = when (key) {
    Key.One -> 0
    Key.Two -> 1
    Key.Three -> 2
    else -> 3
}

// ==================== Основной экран «Зомби-шутер» ====================

@Composable
fun ZombieShooterScreen(
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    appTheme: AppTheme,
    amoledBlack: Boolean,
    gameTheme: GameTheme,
    gameSecondaryTheme: AppTheme,
    onSelectGameTheme: (GameTheme) -> Unit,
    onSelectGameSecondaryTheme: (AppTheme) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val vividTheme = LocalIsVividTheme.current
    val prefs = remember(context) { context.getSharedPreferences(ZOMBIE_PREFS, Context.MODE_PRIVATE) }
    val palette = remember(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme) {
        buildZombiePalette(gameTheme, appTheme, amoledBlack, gameSecondaryTheme, vividTheme)
    }

    val engine = remember { ZombieSession.getOrCreate(context) }

    var statusState by remember { mutableStateOf(engine.status) }
    var scoreState by remember { mutableIntStateOf(engine.score) }
    var bestScoreState by remember { mutableIntStateOf(engine.bestScore) }
    var waveState by remember { mutableIntStateOf(engine.wave) }
    var hpState by remember { mutableIntStateOf(engine.playerHp) }
    var shieldState by remember { mutableIntStateOf(engine.playerShield) }
    var activeWeaponState by remember { mutableStateOf(engine.currentWeapon) }
    var autoAimState by remember { mutableStateOf(engine.autoAimEnabled) }
    var dashReadyFrac by remember { mutableFloatStateOf(1f) }
    var bannerTextState by remember { mutableStateOf(engine.waveBannerText) }
    var weaponHudNonce by remember { mutableIntStateOf(0) }
    val frameTickState = remember { mutableIntStateOf(0) }

    // Desktop: клавиатура и мышь вместо стиков
    val keyboardControl = AppPlatform.current.handlesGameKeys
    val keys = remember { MoveKeys() }
    val aim = remember { MouseAim() }

    /** Курсор над ареной задаёт направление; с включённым автоприцелом мышь вмешивается, только пока жата ЛКМ. */
    fun refreshAim() {
        val cursor = aim.normalized ?: return
        val dx = cursor.x * ZombieShooterEngine.WORLD_W - engine.playerX
        val dy = cursor.y * ZombieShooterEngine.WORLD_H - engine.playerY
        val len = hypot(dx, dy)
        engine.pointerAiming = true
        if (len < 0.001f || (engine.autoAimEnabled && !aim.firing)) {
            engine.aimInputX = 0f
            engine.aimInputY = 0f
        } else {
            engine.aimInputX = dx / len
            engine.aimInputY = dy / len
        }
        engine.manualFiring = aim.firing
    }

    fun refreshMoveInput() {
        engine.moveInputX = keys.x
        engine.moveInputY = keys.y
    }

    fun selectWeapon(weapon: ZombieWeapon) {
        if (engine.selectWeapon(weapon)) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            activeWeaponState = weapon
            weaponHudNonce++
        }
    }

    /** Колесо мыши перебирает оружие, которое есть (пистолет или патроны). */
    fun cycleWeapon(forward: Boolean) {
        val available = ZombieWeapon.entries.filter { it == ZombieWeapon.PISTOL || engine.ammoFor(it) > 0 }
        if (available.size < 2) return
        val index = available.indexOf(engine.currentWeapon).coerceAtLeast(0)
        selectWeapon(available[(index + if (forward) 1 else available.size - 1) % available.size])
    }

    fun syncHudFromEngine() {
        statusState = engine.status
        scoreState = engine.score
        bestScoreState = engine.bestScore
        waveState = engine.wave
        hpState = engine.playerHp
        shieldState = engine.playerShield
        activeWeaponState = engine.currentWeapon
        bannerTextState = engine.waveBannerText
        dashReadyFrac = (1f - (engine.dashCooldownTimer / ZombieShooterEngine.DASH_COOLDOWN_SEC)).coerceIn(0f, 1f)
        weaponHudNonce++
    }

    fun startFreshRun() {
        engine.startNewRun()
        syncHudFromEngine()
        frameTickState.intValue++
    }

    val lifecycleOwner: LifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, engine) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                engine.pause()
                engine.saveStats(prefs)
                GlobalLeaderboardManager.submitScore(context, LeaderboardGame.ZOMBIE, engine.bestScore, "Волна ${engine.bestWave}")
                syncHudFromEngine()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(obs)
            engine.pause()
            engine.saveStats(prefs)
            GlobalLeaderboardManager.submitScore(context, LeaderboardGame.ZOMBIE, engine.bestScore, "Волна ${engine.bestWave}")
        }
    }

    // 60 FPS цикл только во время игры
    LaunchedEffect(statusState) {
        if (statusState != ZombieGameStatus.RUNNING) return@LaunchedEffect
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { nanos ->
                if (lastNanos == 0L) lastNanos = nanos
                val dt = (nanos - lastNanos) / 1_000_000_000f
                lastNanos = nanos

                val events = engine.step(dt)
                // игрок сдвинулся — прицел следует за курсором, а не за старым направлением
                if (keyboardControl) {
                    refreshAim()
                    refreshMoveInput()
                }
                for (ev in events) {
                    when (ev) {
                        ZombieSoundEvent.PICKUP, ZombieSoundEvent.DASH ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        ZombieSoundEvent.PLAYER_HIT, ZombieSoundEvent.WAVE_CLEAR ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        ZombieSoundEvent.GAME_OVER -> {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            engine.saveStats(prefs)
                            GlobalLeaderboardManager.submitScore(context, LeaderboardGame.ZOMBIE, engine.bestScore, "Волна ${engine.bestWave}")
                        }
                        else -> Unit
                    }
                }

                if (statusState != engine.status) statusState = engine.status
                if (scoreState != engine.score) scoreState = engine.score
                if (bestScoreState != engine.bestScore) bestScoreState = engine.bestScore
                if (waveState != engine.wave) waveState = engine.wave
                if (hpState != engine.playerHp) hpState = engine.playerHp
                if (shieldState != engine.playerShield) shieldState = engine.playerShield
                if (activeWeaponState != engine.currentWeapon) {
                    activeWeaponState = engine.currentWeapon
                    weaponHudNonce++
                }
                if (bannerTextState != engine.waveBannerText) bannerTextState = engine.waveBannerText
                dashReadyFrac = (1f - (engine.dashCooldownTimer / ZombieShooterEngine.DASH_COOLDOWN_SEC)).coerceIn(0f, 1f)
                if (events.contains(ZombieSoundEvent.SHOT) || events.contains(ZombieSoundEvent.PICKUP)) {
                    weaponHudNonce++
                }
                frameTickState.intValue++
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .gameKeys(
                onReleaseAll = {
                    keys.clear()
                    refreshMoveInput()
                    aim.firing = false
                    engine.manualFiring = false
                }
            ) { event ->
                when {
                    // 1–4 — оружие из полосы, только с патронами
                    event.pressed(Key.One, Key.Two, Key.Three, Key.Four) -> {
                        if (statusState == ZombieGameStatus.RUNNING) selectWeapon(ZombieWeapon.entries[weaponSlot(event.key)])
                        true
                    }
                    // Пробел и Shift — рывок; на заставке и после гибели Пробел начинает забег
                    event.pressed(Key.Spacebar, Key.ShiftLeft, Key.ShiftRight) -> {
                        when (statusState) {
                            ZombieGameStatus.RUNNING -> if (engine.triggerDash()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            ZombieGameStatus.READY, ZombieGameStatus.GAME_OVER -> if (event.key == Key.Spacebar) startFreshRun()
                            else -> Unit
                        }
                        true
                    }
                    // E или Tab — автоприцел
                    event.pressed(Key.E, Key.Tab) -> {
                        autoAimState = !autoAimState
                        engine.autoAimEnabled = autoAimState
                        refreshAim()
                        true
                    }
                    // P — пауза и продолжение, Enter — старт и продолжение
                    event.pressed(Key.P, Key.Enter) -> {
                        when (statusState) {
                            ZombieGameStatus.RUNNING -> if (event.key == Key.P) {
                                engine.pause()
                                syncHudFromEngine()
                            }
                            ZombieGameStatus.PAUSED -> {
                                engine.togglePause()
                                syncHudFromEngine()
                            }
                            ZombieGameStatus.READY, ZombieGameStatus.GAME_OVER -> if (event.key == Key.Enter) startFreshRun()
                        }
                        true
                    }
                    keys.onKey(event) -> {
                        refreshMoveInput()
                        true
                    }
                    else -> false
                }
            },
        color = palette.screenBg
    ) {
        AdaptiveGameScaffold(
            playfieldAspectRatio = ZombieShooterEngine.WORLD_W / ZombieShooterEngine.WORLD_H,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            top = {
                // Верхняя панель в едином стиле со всеми мини-играми
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            engine.pause()
                            engine.saveStats(prefs)
                            onClose()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Закрыть", tint = palette.textPrimary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = "Зомби-шутер",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentTrack != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = palette.accent
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = currentTrack.title,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    if (currentTrack != null) {
                        IconButton(onClick = onTogglePlayPause, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Музыка",
                                tint = palette.accent
                            )
                        }
                        IconButton(onClick = onSkipNext, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Следующий трек",
                                tint = palette.textMuted
                            )
                        }
                    }
                    GameMenuIconButton(
                        currentTheme = gameTheme,
                        currentSecondaryTheme = gameSecondaryTheme,
                        amoledBlack = amoledBlack,
                        onSelectTheme = onSelectGameTheme,
                        onSelectSecondaryTheme = onSelectGameSecondaryTheme,
                        tint = palette.accent,
                        leaderboardGame = LeaderboardGame.ZOMBIE,
                        onRestart = { startFreshRun() },
                        restartLabel = "Заново",
                        onMenuOpened = {
                            if (engine.status == ZombieGameStatus.RUNNING) {
                                engine.pause()
                                engine.saveStats(prefs)
                                syncHudFromEngine()
                            }
                        },
                        isPaused = statusState == ZombieGameStatus.PAUSED,
                        onResume = {
                            engine.togglePause()
                            syncHudFromEngine()
                        }
                    )
                }

                Spacer(Modifier.height(4.dp))

                // HUD: Здоровье / Щит | Волна | Счёт и Рекорд
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.barBg)
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(ZombieShooterEngine.PLAYER_MAX_HP) { i ->
                            Icon(
                                imageVector = Icons.Rounded.Favorite,
                                contentDescription = null,
                                tint = if (i < hpState) Color(0xFFFF3B5C) else palette.textMuted.copy(alpha = 0.25f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (shieldState > 0) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "$shieldState",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF38BDF8)
                            )
                        }
                    }

                    Text(
                        text = "ВОЛНА $waveState",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.accent
                    )

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = String.format(Locale.US, "%04d", scoreState),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = palette.textPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = Color(0xFFFFD54F),
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(2.dp))
                        Text(
                            text = "$bestScoreState",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = palette.textMuted
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

            },
            controls = {

                Spacer(Modifier.height(6.dp))

                // Полоса выбора оружия (показывает патроны)
                @Suppress("UNUSED_EXPRESSION")
                weaponHudNonce
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    ZombieWeapon.entries.forEach { w ->
                        val ammo = engine.ammoFor(w)
                        val available = w == ZombieWeapon.PISTOL || ammo > 0
                        val selected = activeWeaponState == w
                        val bg = when {
                            selected -> w.tracerColor.copy(alpha = 0.24f)
                            available -> palette.barBg
                            else -> palette.barBg.copy(alpha = 0.45f)
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(bg)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) w.tracerColor else palette.borderColor.copy(alpha = 0.22f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable(enabled = available && statusState == ZombieGameStatus.RUNNING) {
                                    if (engine.selectWeapon(w)) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        activeWeaponState = w
                                        weaponHudNonce++
                                    }
                                }
                                .padding(vertical = 4.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = w.shortTitle,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (available) palette.textPrimary else palette.textMuted.copy(alpha = 0.45f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (w == ZombieWeapon.PISTOL) "∞" else "$ammo",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (available) w.tracerColor else palette.textMuted.copy(alpha = 0.38f)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Нижняя панель управления: Левый джойстик | Рывок + Автоприцел | Правый джойстик
                val controlsActive = statusState == ZombieGameStatus.RUNNING
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    if (keyboardControl) {
                        GameKeyHints(
                            hints = listOf("WASD" to "движение", "Пробел" to "рывок"),
                            capColor = palette.screenBg,
                            borderColor = palette.borderColor,
                            textColor = palette.textMuted
                        )
                    } else {
                        VirtualJoystick(
                            sizeDp = 114.dp,
                            baseColor = palette.barBg,
                            ringColor = palette.borderColor.copy(alpha = 0.55f),
                            knobColor = palette.accent,
                            centerIcon = Icons.Rounded.MyLocation,
                            iconTint = palette.textMuted,
                            enabled = controlsActive
                        ) { x, y, _ ->
                            engine.moveInputX = x
                            engine.moveInputY = y
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Кнопка рывка с индикатором перезарядки
                        val dashReady = dashReadyFrac >= 0.99f && controlsActive
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(if (dashReady) palette.accent else palette.barBg)
                                .clickable(enabled = dashReady) {
                                    if (engine.triggerDash()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawArc(
                                    color = palette.accent,
                                    startAngle = -90f,
                                    sweepAngle = 360f * dashReadyFrac,
                                    useCenter = false,
                                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = Icons.Rounded.Bolt,
                                    contentDescription = "Рывок",
                                    tint = if (dashReady) palette.onAccent else palette.textMuted,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = "РЫВОК",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Black,
                                    color = if (dashReady) palette.onAccent else palette.textMuted
                                )
                            }
                        }

                        // Переключатель автоприцела
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (autoAimState) palette.accent.copy(alpha = 0.22f) else palette.barBg,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (autoAimState) palette.accent else palette.borderColor.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    autoAimState = !autoAimState
                                    engine.autoAimEnabled = autoAimState
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                        ) {
                            Text(
                                text = if (autoAimState) "АВТО: ВКЛ" else "АВТО: ВЫКЛ",
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (autoAimState) palette.accent else palette.textMuted,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (keyboardControl) {
                        GameKeyHints(
                            hints = listOf("ЛКМ" to "огонь", "1–4" to "оружие", "E" to "автоприцел", "P" to "пауза"),
                            capColor = palette.screenBg,
                            borderColor = palette.borderColor,
                            textColor = palette.textMuted
                        )
                    } else {
                        VirtualJoystick(
                            sizeDp = 114.dp,
                            baseColor = palette.barBg,
                            ringColor = activeWeaponState.tracerColor.copy(alpha = 0.55f),
                            knobColor = activeWeaponState.tracerColor,
                            centerIcon = Icons.Rounded.GpsFixed,
                            iconTint = palette.textMuted,
                            enabled = controlsActive
                        ) { x, y, active ->
                            engine.aimInputX = x
                            engine.aimInputY = y
                            engine.manualFiring = active
                        }
                    }
                }
            }
        ) {
            // Игровая арена (занимает всё доступное пространство по центру)
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val targetRatio = ZombieShooterEngine.WORLD_W / ZombieShooterEngine.WORLD_H
                val wByH = maxHeight * targetRatio
                val arenaW = minOf(maxWidth, wByH)
                val arenaH = arenaW / targetRatio

                Box(
                    modifier = Modifier
                        .size(width = arenaW, height = arenaH)
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.8.dp, palette.borderColor, RoundedCornerShape(16.dp))
                        .testTag("zombie-arena")
                        .mouseAim(
                            enabled = statusState == ZombieGameStatus.RUNNING,
                            onAim = { pos, arenaSize ->
                                aim.position = pos
                                aim.size = arenaSize
                                refreshAim()
                            },
                            onFire = { firing ->
                                aim.firing = firing
                                refreshAim()
                            }
                        )
                        .mouseWheel(enabled = statusState == ZombieGameStatus.RUNNING) { delta ->
                            cycleWeapon(forward = delta > 0f)
                        }
                ) {
                    ZombieArenaCanvas(
                        engine = engine,
                        frameTickProvider = { frameTickState.intValue },
                        palette = palette,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Баннер волны
                    bannerTextState?.let { banner ->
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 14.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.screenBg.copy(alpha = 0.78f))
                                .border(1.2.dp, palette.accent, RoundedCornerShape(12.dp))
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = banner,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 1.2.sp,
                                color = palette.accent
                            )
                        }
                    }

                    // Индикатор 2× Урона
                    if (engine.overdriveTimer > 0f && statusState == ZombieGameStatus.RUNNING) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xCC291F00))
                                .border(1.dp, Color(0xFFFFEA00), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "2× УРОН ${engine.overdriveTimer.toInt() + 1}с",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFFFFEA00)
                            )
                        }
                    }

                    // Всплывающие подписи подборов (рисуются поверх поля)
                    if (engine.popups.isNotEmpty() && statusState == ZombieGameStatus.RUNNING) {
                        val pop = engine.popups.lastOrNull()
                        if (pop != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 10.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.screenBg.copy(alpha = 0.72f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = pop.text,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = pop.color
                                )
                            }
                        }
                    }

                    // Оверлеи Старта / Паузы / Конца игры
                    if (statusState != ZombieGameStatus.RUNNING) {
                        val isOver = statusState == ZombieGameStatus.GAME_OVER
                        val isReady = statusState == ZombieGameStatus.READY
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.screenBg.copy(alpha = 0.84f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(20.dp)
                            ) {
                                Text(
                                    text = when {
                                        isReady -> "ЗОМБИ-ШУТЕР"
                                        isOver -> "ВЫ ПОГИБЛИ"
                                        else -> "ПАУЗА"
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 22.sp,
                                    color = if (isOver) Color(0xFFFF3B5C) else palette.accent
                                )
                                Text(
                                    text = when {
                                        isReady -> if (keyboardControl) {
                                            "WASD — движение, мышь — прицел, ЛКМ — огонь.\nСобирай ящики с пушками, аптечками и щитом!"
                                        } else {
                                            "Левый стик — движение, правый — прицел и огонь.\nСобирай ящики с пушками, аптечками и щитом!"
                                        }
                                        isOver -> "Волна: $waveState • Убито: ${engine.killsThisRun}\nСчёт: $scoreState • Рекорд: $bestScoreState"
                                        else -> "Волна: $waveState • Счёт: $scoreState"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = {
                                        if (isReady || isOver) startFreshRun()
                                        else {
                                            engine.togglePause()
                                            syncHudFromEngine()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = palette.accent,
                                        contentColor = palette.onAccent
                                    ),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isOver) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            isReady -> "В бой!"
                                            isOver -> "Играть снова"
                                            else -> "Продолжить"
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

