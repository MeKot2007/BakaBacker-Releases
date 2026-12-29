package com.myplayer.app

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZombieShooterEngineTest {

    @Test
    fun fullCrowdChainFromBurnFinishesInOneTickWithoutDuplicateRewards() {
        val engine = ZombieShooterEngine(Random(61))
        engine.startNewRun(seed = 61)
        engine.autoAimEnabled = false
        val count = ZombieShooterEngine.MAX_ACTIVE_ZOMBIES
        repeat(count) {
            engine.spawnDebugZombie(ZombieKind.BLOATER, 630f + it % 8, 205f + it / 8, hpOverride = 1f)
        }
        engine.zombies.first().apply {
            burnTimer = 1f
            burnDps = 120f
        }
        engine.step(1f / 60)
        assertEquals(count, engine.localPlayer.kills)
        assertEquals(16, engine.hazardPools.size) // Ограничено лимитом 16 органических кислотных луж для стабильного FPS
        assertEquals(count * ZombieKind.BLOATER.xpReward + 20, engine.earnedRunXp())
        assertTrue(engine.zombies.none { it.dead })
        assertTrue(engine.particles.size <= 210)
        repeat(90) { engine.step(1f / 60) }
        assertEquals(count, engine.localPlayer.kills)
        assertEquals(ZombieGameStatus.RUNNING, engine.status)
    }

    @Test
    fun grenadeKeepsItsTargetBouncesAndDetonatesOnceAcrossFrameRates() {
        for (fps in listOf(20, 30, 60, 120)) {
            val engine = ZombieShooterEngine(Random(51))
            engine.startNewRun(loadout = testLoadout(ZombieClass.ASSAULT), seed = 51)
            engine.autoAimEnabled = false
            val p = engine.localPlayer
            // 1. Assault E activates exact 5.0s AP rounds across all frame rates and freezes cleanly on pause
            assertTrue(engine.triggerSkillE())
            assertFalse(engine.triggerSkillE())
            assertEquals(5.0f, p.apAmmoTimer, 0.001f)
            engine.pause()
            repeat(10) { engine.step(0.05f) }
            assertEquals(5.0f, p.apAmmoTimer, 0.001f)
            engine.togglePause()
            repeat(fps * 2) { engine.step(1f / fps) }
            assertEquals(3.0f, p.apAmmoTimer, 0.08f, "fps=$fps AP timer after 2s")

            // 2. Direct FragGrenade physics bounces and detonates strictly once across frame rates
            val target = p.x + 220f
            val travel = ZombieShooterEngine.FragGrenade.travelTime(ZombieShooterEngine.FragGrenade.FUSE)
            val g = ZombieShooterEngine.FragGrenade(p.x, p.y, (target - p.x) / travel, 0f, 0f, 0, 160f)
            engine.grenades.add(g)
            var explosions = 0
            var apex = 0f
            var bounce = 0f
            repeat(fps) {
                val events = engine.step(1f / fps)
                explosions += events.count { it == ZombieSoundEvent.EXPLOSION }
                if (g.age < 0.54f) apex = maxOf(apex, g.height)
                else bounce = maxOf(bounce, g.height)
                if (it + 1 < 0.84f * fps) assertEquals(0, explosions)
            }
            assertTrue(apex > 50f && bounce in 6f..8f)
            assertEquals(target, g.x, 0.05f)
            assertEquals(1, explosions)
            assertTrue(engine.grenades.isEmpty())
        }
    }

    @Test
    fun stickThrowReflectsFromConcreteAndRestartClearsFuse() {
        val engine = ZombieShooterEngine(Random(52))
        engine.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = testLoadout(ZombieClass.MEDIC), seed = 52)
        val p = engine.localPlayer
        p.x = 280f
        p.y = 300f
        p.angle = 0f
        p.aimInputY = -1f
        assertTrue(engine.triggerSkillE())
        assertTrue(engine.activeFields.any { it.kind == ZombieShooterEngine.ActiveFieldKind.CRYO_ZONE && it.y < p.y })
        val travel = ZombieShooterEngine.FragGrenade.travelTime(ZombieShooterEngine.FragGrenade.FUSE)
        val g = ZombieShooterEngine.FragGrenade(p.x, p.y, 0f, -185f / travel, 0f, 0, 160f)
        engine.grenades.add(g)
        assertTrue(g.vy < 0f)
        repeat(8) { engine.step(0.05f) }
        assertTrue(g.y > 219f && g.vy > 0f)
        engine.startNewRun(seed = 53)
        assertTrue(engine.grenades.isEmpty())
        assertTrue(engine.activeFields.isEmpty())
        assertEquals(0, engine.earnedRunXp())
    }

    @Test
    fun grenadeChainReactionCountsEachVictimOnceAndCombatContinues() {
        val engine = ZombieShooterEngine(Random(93))
        engine.startNewRun(loadout = testLoadout(ZombieClass.ASSAULT), seed = 93)
        clearInitialWaveSpawns(engine)
        val player = engine.localPlayer
        engine.autoAimEnabled = false
        player.angle = 0f
        val x = player.x + 185f
        engine.spawnDebugZombie(ZombieKind.SHAMBLER, x, player.y, hpOverride = 10f)
        repeat(3) {
            engine.spawnDebugZombie(ZombieKind.BLOATER, x + it * 10f, player.y, hpOverride = 10f)
        }
        val victims = engine.zombies.toList()
        assertTrue(engine.triggerSkillE())
        player.pointerAiming = true
        player.aimInputX = 1f
        player.aimInputY = 0f
        player.manualFiring = true
        repeat(18) {
            engine.step(0.05f)
            player.manualFiring = false
        }
        assertTrue(victims.all { it.dead && it !in engine.zombies })
        assertEquals(4, player.kills)
        assertEquals(3, engine.hazardPools.size)
        assertEquals(ZombieKind.SHAMBLER.xpReward + 3 * ZombieKind.BLOATER.xpReward, player.xpEarned)
        engine.moveInputX = 1f
        val start = player.x
        engine.step(1f / 60)
        assertTrue(player.x > start)
    }

    @Test
    fun dashCoversSameDistanceAtDifferentFrameRatesAndMovementContinues() {
        for (fps in listOf(20, 30, 60, 120)) {
            val engine = ZombieShooterEngine(Random(91))
            engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 91)
            val x = engine.playerX
            engine.moveInputX = 1f
            assertTrue(engine.triggerDash())
            repeat(fps / 5) {
                if (engine.dashTimer > 0f) engine.step(1f / fps)
            }
            assertEquals(0f, engine.dashTimer)
            assertEquals(99.2f, engine.playerX - x, 0.05f, "fps=$fps")
            assertFalse(engine.triggerDash())
            val after = engine.playerX
            engine.step(1f / fps)
            assertTrue(engine.playerX > after)
        }
    }

    @Test
    fun autoAimResumesAfterManualShotAndMouseExitWithoutStoppingMovement() {
        val engine = ZombieShooterEngine(Random(12))
        engine.startNewRun(loadout = testLoadout(ZombieClass.ASSAULT), seed = 12)
        engine.setViewportSize(960f, 640f, compactPhone = false)
        engine.autoAimEnabled = true
        engine.moveInputX = 1f
        engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 140f, engine.playerY, hpOverride = 500f)
        engine.updateMouseAim(0.1f, 0.5f, true)
        engine.step(0.016f)
        assertTrue(abs(engine.playerAngle) > 2f)
        val shots = engine.localPlayer.shotsFired
        assertTrue(shots > 0)
        engine.updateMouseAim(0.1f, 0.5f, false)
        repeat(22) { engine.step(0.016f) }
        assertTrue(abs(engine.playerAngle) < 0.3f)
        assertTrue(engine.localPlayer.shotsFired > shots)
        engine.clearMouseAim()
        assertFalse(engine.localPlayer.hasAimTarget)
        assertFalse(engine.pointerAiming)
        assertEquals(1f, engine.moveInputX)
    }

    private fun newInMemoryPrefs(): SharedPreferences {
        val data = LinkedHashMap<String, Any?>()

        fun makeEditor(): SharedPreferences.Editor {
            val pending = LinkedHashMap<String, Any?>()
            var clearAll = false
            val sentinel = Any()
            lateinit var proxy: SharedPreferences.Editor
            proxy = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java)
            ) { _, method, args ->
                when (method.name) {
                    "putString", "putInt", "putLong", "putFloat", "putBoolean" -> {
                        pending[args[0] as String] = args[1]
                        proxy
                    }
                    "putStringSet" -> {
                        @Suppress("UNCHECKED_CAST")
                        pending[args[0] as String] = (args[1] as? Set<String>)?.toSet()
                        proxy
                    }
                    "remove" -> {
                        pending[args[0] as String] = sentinel
                        proxy
                    }
                    "clear" -> {
                        clearAll = true
                        proxy
                    }
                    "commit", "apply" -> {
                        if (clearAll) data.clear()
                        for ((k, v) in pending) {
                            if (v === sentinel) data.remove(k) else data[k] = v
                        }
                        if (method.name == "commit") true else Unit
                    }
                    else -> null
                }
            } as SharedPreferences.Editor
            return proxy
        }

        return Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getAll" -> data.toMap()
                "getString" -> (data[args[0] as? String] as? String) ?: args[1]
                "getStringSet" -> (data[args[0] as? String] as? Set<*>) ?: args[1]
                "getInt" -> (data[args[0] as? String] as? Int) ?: args[1]
                "getLong" -> (data[args[0] as? String] as? Long) ?: args[1]
                "getFloat" -> (data[args[0] as? String] as? Float) ?: args[1]
                "getBoolean" -> (data[args[0] as? String] as? Boolean) ?: args[1]
                "contains" -> data.containsKey(args[0] as? String)
                "edit" -> makeEditor()
                "registerOnSharedPreferenceChangeListener",
                "unregisterOnSharedPreferenceChangeListener" -> Unit
                else -> null
            }
        } as SharedPreferences
    }

    private fun defaultSlot0For(cls: ZombieClass): ZombieWeaponDef = when (cls) {
        ZombieClass.ASSAULT -> ZombieWeaponDef.HVM_001_PISTOL
        ZombieClass.MEDIC -> ZombieWeaponDef.MP5_KRAKEN
        ZombieClass.HEAVY -> ZombieWeaponDef.HOTSPOT_LMG
    }

    private fun defaultSlot1For(cls: ZombieClass): ZombieWeaponDef = when (cls) {
        ZombieClass.ASSAULT -> ZombieWeaponDef.MIXMASTER_AR
        ZombieClass.MEDIC -> ZombieWeaponDef.STRIPPER_SHOTGUN
        ZombieClass.HEAVY -> ZombieWeaponDef.GIGAVOLT_LAUNCHER
    }

    private fun testLoadout(
        cls: ZombieClass = ZombieClass.ASSAULT,
        slot1: ZombieWeaponDef? = null,
        slot2: ZombieWeaponDef? = null,
        tier: ZombieItemTier = ZombieItemTier.STANDARD,
        weaponLevel: Int = 1,
        skillRanks: IntArray = IntArray(4)
    ): ZombieLoadout {
        val s0 = defaultSlot0For(cls)
        val s1 = slot1 ?: defaultSlot1For(cls)
        val s2 = slot2
        val slots = listOf(s0, if (s1 == s0) null else s1, if (s2 == s0 || s2 == s1) null else s2)
        val tiers = HashMap<ZombieWeaponDef, ZombieItemTier>()
        val levels = HashMap<ZombieWeaponDef, Int>()
        slots.filterNotNull().forEach {
            tiers[it] = tier
            levels[it] = weaponLevel
        }
        return ZombieLoadout(
            selectedClass = cls,
            equippedWeapons = slots,
            weaponTiers = tiers,
            weaponLevels = levels,
            skillRanks = skillRanks
        )
    }

    private fun clearInitialWaveSpawns(engine: ZombieShooterEngine) {
        engine.zombies.clear()
    }

    // ==================== 1. Классы, навыки Q/E, XP и дерево прокачки ====================

    @Test
    fun allThreeClassesExposeDistinctBaseStatsAndActiveTacticalSkills() {
        assertEquals(listOf(ZombieClass.ASSAULT, ZombieClass.MEDIC, ZombieClass.HEAVY), ZombieClass.entries)
        assertTrue(ZombieClass.HEAVY.maxHp > ZombieClass.ASSAULT.maxHp)
        assertTrue(ZombieClass.MEDIC.baseSpeed > ZombieClass.ASSAULT.baseSpeed)
        assertTrue(ZombieClass.ASSAULT.damageMul > ZombieClass.MEDIC.damageMul)
        assertTrue(ZombieClass.HEAVY.armorBonus > ZombieClass.ASSAULT.armorBonus)

        // ASSAULT: Q = Adrenaline (+fireRate, +moveSpeed, +reload), E = 5.0s Armor-Piercing Rounds
        run {
            val engine = ZombieShooterEngine(Random(11))
            engine.startNewRun(loadout = testLoadout(ZombieClass.ASSAULT), seed = 11)
            clearInitialWaveSpawns(engine)
            val baseSpeed = engine.localPlayer.computeMoveSpeed()
            val baseRpm = engine.localPlayer.computeFireRateMul()
            val baseRel = engine.localPlayer.computeReloadMul()

            assertTrue(engine.triggerSkillQ())
            assertTrue(engine.skillQActiveTimer > 0f)
            assertTrue(engine.skillQCooldown > 0f)
            assertTrue(engine.localPlayer.computeMoveSpeed() > baseSpeed * 1.25f)
            assertTrue(engine.localPlayer.computeFireRateMul() > baseRpm + 0.40f)
            assertTrue(engine.localPlayer.computeReloadMul() > baseRel * 1.35f)

            // E = 5.0s Armor-Piercing Rounds (ignores shield, pierces row)
            engine.autoAimEnabled = false
            engine.selectSlot(0)
            val z1 = engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, engine.playerX + 100f, engine.playerY, hpOverride = 400f)
            val z2 = engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 150f, engine.playerY, hpOverride = 400f)
            z1.angle = kotlin.math.PI.toFloat()
            assertTrue(engine.triggerSkillE())
            assertEquals(5.0f, engine.apAmmoTimer, 0.001f)
            engine.pointerAiming = true
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true
            repeat(18) {
                engine.step(1f / 60f)
                engine.manualFiring = false
            }
            assertTrue(z1.hp < 400f && z2.hp < 400f, "Assault 5s AP rounds must pierce through Riot Shield into row behind")
        }

        // MEDIC: Q = Healing Field (heals allies, cleanses acid, damages zombies), E = Cryo Bomb (slows zombies)
        run {
            val engine = ZombieShooterEngine(Random(22))
            engine.startNewRun(loadout = testLoadout(ZombieClass.MEDIC), seed = 22)
            clearInitialWaveSpawns(engine)
            engine.localPlayer.hp = 50
            engine.localPlayer.acidSlowTimer = 2.0f
            val zInField = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 95f, engine.playerY, hpOverride = 200f)
            zInField.stunTimer = 2.0f

            assertTrue(engine.triggerSkillQ())
            assertEquals(0f, engine.localPlayer.acidSlowTimer, 0.001f)
            assertEquals(1, engine.activeFields.size)
            assertEquals(ZombieShooterEngine.ActiveFieldKind.HEALING_FIELD, engine.activeFields.first().kind)

            engine.autoAimEnabled = false
            repeat(90) { engine.step(1f / 60f) } // ~1.5s
            assertTrue(engine.localPlayer.hp > 50, "Healing field should heal allies over time")
            assertTrue(zInField.hp < 200f, "Healing field should deal DPS to zombies inside")

            // E = Cryo Bomb
            val zCryo = engine.spawnDebugZombie(ZombieKind.RUNNER, engine.playerX + 100f, engine.playerY, hpOverride = 200f)
            engine.localPlayer.aimTargetX = zCryo.x
            engine.localPlayer.aimTargetY = zCryo.y
            engine.localPlayer.hasAimTarget = true
            assertTrue(engine.triggerSkillE())
            assertTrue(zCryo.cryoTimer > 1f, "Cryo bomb should chill target zombies")
            assertTrue(engine.activeFields.any { it.kind == ZombieShooterEngine.ActiveFieldKind.CRYO_ZONE })
        }

        // HEAVY: Q = Fortress Shield (+75 shield, damage reduction, knockback immunity, +25% heavy dmg), E = Auto-Turret
        run {
            val engine = ZombieShooterEngine(Random(33))
            val loadout = testLoadout(ZombieClass.HEAVY, slot1 = ZombieWeaponDef.GIGAVOLT_LAUNCHER)
            engine.startNewRun(loadout = loadout, seed = 33)
            clearInitialWaveSpawns(engine)
            val baseHeavyDmg = engine.localPlayer.computeDamageMul(ZombieWeaponDef.GIGAVOLT_LAUNCHER)
            val baseResist = engine.localPlayer.computeArmorResist(0f)

            assertTrue(engine.triggerSkillQ())
            assertEquals(75, engine.playerShield)
            assertTrue(engine.localPlayer.isKnockbackImmune())
            assertTrue(engine.localPlayer.computeArmorResist(0f) > baseResist + 0.2f)
            assertTrue(engine.localPlayer.computeDamageMul(ZombieWeaponDef.GIGAVOLT_LAUNCHER) > baseHeavyDmg * 1.2f)

            // E = Auto-Turret targets and fires at nearby zombies
            assertTrue(engine.triggerSkillE())
            assertEquals(1, engine.activeTurrets.size)
            val target = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 140f, engine.playerY, hpOverride = 300f)
            engine.autoAimEnabled = false
            repeat(30) { engine.step(1f / 60f) }
            assertTrue(target.hp < 300f || engine.bullets.isNotEmpty(), "Deployed turret should fire at nearby zombies")
        }
    }

    @Test
    fun xpLevelingAndFourNodeSkillAllocationScaleStatsAndRespectCaps() {
        assertEquals(150 + 110 + 15, ZombiePlayerProfile.xpForNextLevel(1))
        var profile = ZombiePlayerProfile(skillPoints = 0, level = 1, xp = 0)
        val need1 = profile.xpNeededForNext()
        val (leveled, gained) = profile.grantRewards(xpEarned = need1 + 25, creditsEarned = 500)
        assertEquals(2, leveled.level)
        assertEquals(1, gained)
        assertEquals(1, leveled.skillPoints)
        assertEquals(25, leveled.xp)
        assertEquals(500, leveled.credits)

        // Allocate across all 4 nodes up to rank 5
        profile = leveled.copy(skillPoints = 25)
        for (node in 0..3) {
            assertEquals(4, zombieClassSkillNodes(ZombieClass.HEAVY).size)
            repeat(ZOMBIE_MAX_SKILL_RANK) {
                profile = assertNotNull(profile.allocateSkillPoint(ZombieClass.HEAVY, node))
            }
            assertNull(profile.allocateSkillPoint(ZombieClass.HEAVY, node), "Node $node must cap at rank 5")
        }
        assertEquals(5, profile.skillPoints)

        val maxedLoadout = profile.toLoadout(ZombieClass.HEAVY)
        val zeroLoadout = ZombieLoadout(selectedClass = ZombieClass.HEAVY)
        val engineMax = ZombieShooterEngine(Random(1)).apply { startNewRun(loadout = maxedLoadout, seed = 1) }
        val engineZero = ZombieShooterEngine(Random(1)).apply { startNewRun(loadout = zeroLoadout, seed = 1) }

        assertTrue(engineMax.localPlayer.computeMaxHp() > engineZero.localPlayer.computeMaxHp())
        assertTrue(engineMax.localPlayer.computeArmorResist(0f) > engineZero.localPlayer.computeArmorResist(0f))
        assertTrue(engineMax.localPlayer.computeMoveSpeed() > engineZero.localPlayer.computeMoveSpeed())
        assertTrue(engineMax.localPlayer.computeReloadMul() > engineZero.localPlayer.computeReloadMul())
        assertTrue(engineMax.localPlayer.computeSkillCdMul() < engineZero.localPlayer.computeSkillCdMul())
        assertTrue(engineMax.localPlayer.computeCritChance(ZombieWeaponDef.HVM_001_PISTOL) >
            engineZero.localPlayer.computeCritChance(ZombieWeaponDef.HVM_001_PISTOL))

        // Level cap check at 30
        val nearMax = ZombiePlayerProfile(level = ZOMBIE_MAX_PLAYER_LEVEL, xp = 0, skillPoints = 0)
        val (stillMax, gainedAtCap) = nearMax.grantRewards(xpEarned = 500_000, creditsEarned = 100)
        assertEquals(ZOMBIE_MAX_PLAYER_LEVEL, stillMax.level)
        assertEquals(0, gainedAtCap)
    }

    // ==================== 2. Арсенал (8 категорий, 18 пушек), тиры, апгрейды и 4 слота брони ====================

    @Test
    fun allEightWeaponsFireReloadRespectReserveAndAmmoCrates() {
        assertEquals(8, ZombieWeaponCategory.entries.size)
        assertEquals(18, ZombieWeaponDef.entries.size)
        for (weapon in ZombieWeaponDef.entries) {
            val cls = weapon.category.allowedClasses.first()
            val engine = ZombieShooterEngine(Random(77))
            val loadout = ZombieLoadout(
                selectedClass = cls,
                equippedWeapons = listOf(weapon, null, null),
                weaponTiers = mapOf(weapon to ZombieItemTier.STANDARD),
                weaponLevels = mapOf(weapon to 1)
            )
            engine.startNewRun(loadout = loadout, seed = 77)
            clearInitialWaveSpawns(engine)
            val expectedSlot = 0
            assertEquals(expectedSlot, engine.currentSlot)
            assertEquals(weapon, engine.currentWeapon)

            val magSize = engine.localPlayer.maxMagFor(expectedSlot)
            assertEquals(magSize, engine.ammoInMag(expectedSlot))
            assertEquals(weapon.reserveMax, engine.ammoReserve(expectedSlot))

            // Fire until magazine hits 0 and triggers reload
            engine.autoAimEnabled = false
            engine.pointerAiming = false
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true

            var sawShot = false
            var sawAutoReload = false
            var ticks = 0
            while (!sawAutoReload && ticks++ < 1500) {
                val evs = engine.step(1f / 60f)
                if (weapon.soundEvent in evs) sawShot = true
                if (ZombieSoundEvent.RELOAD in evs || engine.reloadTimer > 0f) sawAutoReload = true
            }
            assertTrue(sawShot, "Weapon $weapon must emit ${weapon.soundEvent}")
            assertTrue(sawAutoReload, "Weapon $weapon must auto-reload when magazine reaches 0")

            // Complete reload (clear aimInput so !pointerAiming doesn't auto-fire after reload completes)
            engine.manualFiring = false
            engine.aimInputX = 0f
            engine.aimInputY = 0f
            var reloadTicks = 0
            while (engine.reloadTimer > 0f && reloadTicks++ < 400) {
                engine.step(1f / 60f)
            }
            assertEquals(0f, engine.reloadTimer, 0.001f)
            assertEquals(magSize, engine.ammoInMag(expectedSlot))
            if (weapon.reserveMax < 0) {
                assertEquals(-1, engine.ammoReserve(expectedSlot))
            } else {
                assertEquals(weapon.reserveMax - magSize, engine.ammoReserve(expectedSlot))
                // Ammo crate pickup refills reserve
                engine.giveAmmo(expectedSlot, mag = 1, reserve = 0)
                engine.pickups.add(
                    ZombieShooterEngine.PickupEntity(999, engine.playerX, engine.playerY, ZombiePickupKind.AMMO_CRATE)
                )
                engine.step(1f / 60f)
                assertTrue(engine.ammoReserve(expectedSlot) > 0, "$weapon reserve should replenish from AMMO_CRATE")
            }
        }
    }

    @Test
    fun piercingSniperPlasmaBurnAndGigavoltLauncherAoEWorkAsSpecified() {
        // JUPITER_SNIPER (pierce = 4) penetrates 4 aligned zombies in one shot
        run {
            val engine = ZombieShooterEngine(Random(101))
            engine.startNewRun(loadout = testLoadout(slot1 = ZombieWeaponDef.JUPITER_SNIPER), seed = 101)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            engine.pointerAiming = true
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true

            val targets = (1..4).map { idx ->
                engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 75f * idx, engine.playerY, hpOverride = 500f)
            }
            repeat(35) {
                engine.step(1f / 60f)
                engine.manualFiring = false
            }
            assertTrue(targets.all { it.hp < 500f }, "Jupiter Sniper should pierce through all 4 aligned zombies")
        }

        // SHOCKFIELD_PLASMA (pierce = 3, plasma burn DoT)
        run {
            val engine = ZombieShooterEngine(Random(102))
            engine.startNewRun(loadout = testLoadout(slot1 = ZombieWeaponDef.SHOCKFIELD_PLASMA), seed = 102)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            engine.pointerAiming = true
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true

            val targets = (1..3).map { idx ->
                engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 70f * idx, engine.playerY, hpOverride = 400f)
            }
            repeat(20) {
                engine.step(1f / 60f)
                engine.manualFiring = false
            }
            assertTrue(targets.all { it.hp < 400f && it.burnTimer > 0f }, "Shockfield Plasma should pierce and ignite")
            val hpAfterHit = targets.first().hp
            repeat(60) { engine.step(1f / 60f) }
            assertTrue(targets.first().hp < hpAfterHit, "Plasma burn should deal ongoing DoT")
        }

        // GIGAVOLT_LAUNCHER AoE blast (98f radius, Heavy class weapon)
        run {
            val engine = ZombieShooterEngine(Random(103))
            engine.startNewRun(
                loadout = ZombieLoadout(
                    selectedClass = ZombieClass.HEAVY,
                    equippedWeapons = listOf(ZombieWeaponDef.GIGAVOLT_LAUNCHER, null, null)
                ),
                seed = 103
            )
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            engine.pointerAiming = true
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true

            val direct = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 130f, engine.playerY, hpOverride = 600f)
            val splash = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 130f, engine.playerY + 60f, hpOverride = 600f)
            repeat(30) {
                engine.step(1f / 60f)
                engine.manualFiring = false
            }
            assertTrue(direct.hp < 600f && splash.hp < 600f, "Gigavolt Launcher must damage clustered enemies via AoE")
        }
    }

    @Test
    fun weaponTiersUpgradesAndFourSlotArmorScaleLoadoutAndProfile() {
        val w = ZombieWeaponDef.MIXMASTER_AR
        val stdDmg = w.effectiveDamage(ZombieItemTier.STANDARD, 1)
        val redDmg = w.effectiveDamage(ZombieItemTier.RED, 1)
        val blkDmg = w.effectiveDamage(ZombieItemTier.BLACK, 1)
        assertEquals(stdDmg * 1.20f, redDmg, 0.01f)
        assertEquals(stdDmg * 1.45f, blkDmg, 0.01f)
        assertTrue(w.effectiveDamage(ZombieItemTier.BLACK, 10) > blkDmg * 1.65f)
        assertTrue(w.effectiveFireInterval(ZombieItemTier.BLACK, 10) < w.effectiveFireInterval(ZombieItemTier.STANDARD, 1))
        assertTrue(w.effectiveReloadSec(ZombieItemTier.BLACK, 10) < w.effectiveReloadSec(ZombieItemTier.STANDARD, 1))
        assertTrue(w.effectiveMagSize(ZombieItemTier.BLACK, 10) > w.effectiveMagSize(ZombieItemTier.STANDARD, 1))

        var profile = ZombiePlayerProfile(
            credits = 50_000,
            materials = 500,
            selectedClass = ZombieClass.ASSAULT,
            unlockedWeapons = setOf(w),
            equippedWeapons = listOf(w, null, null),
            unlockedArmors = setOf(
                ZombieArmorDef.DRAGONFLY_HELM,
                ZombieArmorDef.TITAN_PLATE,
                ZombieArmorDef.CERBERUS_GAUNTLETS,
                ZombieArmorDef.SHADOW_BOOTS
            )
        )
        repeat(9) { profile = assertNotNull(profile.upgradeWeapon(w)) }
        assertEquals(10, profile.weaponLevel(w))
        assertNull(profile.upgradeWeapon(w))
        val matBefore = profile.materials
        profile = assertNotNull(profile.upgradeWeaponTier(w))
        assertEquals(ZombieItemTier.RED, profile.weaponTier(w))
        assertEquals(matBefore - ZombieItemTier.RED.upgradeCostMaterials, profile.materials)
        profile = assertNotNull(profile.upgradeWeaponTier(w))
        assertEquals(ZombieItemTier.BLACK, profile.weaponTier(w))
        assertNull(profile.upgradeWeaponTier(w))

        // Upgrade & equip all 4 BLACK armor pieces obtained from boss cases
        val blackArmors = listOf(
            ZombieArmorDef.DRAGONFLY_HELM,
            ZombieArmorDef.TITAN_PLATE,
            ZombieArmorDef.CERBERUS_GAUNTLETS,
            ZombieArmorDef.SHADOW_BOOTS
        )
        for (piece in blackArmors) {
            profile = assertNotNull(profile.upgradeArmor(piece))
            profile = profile.equipArmor(piece)
        }
        val upgradedEngine = ZombieShooterEngine(Random(1)).apply {
            startNewRun(loadout = profile.toLoadout(), seed = 1)
        }
        val starterEngine = ZombieShooterEngine(Random(1)).apply {
            startNewRun(loadout = ZombieLoadout(), seed = 1)
        }
        assertTrue(upgradedEngine.playerMaxHp > starterEngine.playerMaxHp)
        assertTrue(upgradedEngine.localPlayer.computeArmorResist(0f) > starterEngine.localPlayer.computeArmorResist(0f))
        assertTrue(upgradedEngine.localPlayer.computeCritChance(w) > starterEngine.localPlayer.computeCritChance(w))
        assertTrue(upgradedEngine.localPlayer.computeReloadMul() > starterEngine.localPlayer.computeReloadMul())
        assertTrue(upgradedEngine.localPlayer.computeFireRateMul() > starterEngine.localPlayer.computeFireRateMul())
        assertTrue(upgradedEngine.localPlayer.computeMoveSpeed() > starterEngine.localPlayer.computeMoveSpeed())
        assertTrue(upgradedEngine.localPlayer.computeDashCooldown() < starterEngine.localPlayer.computeDashCooldown())
    }

    // ==================== 3. Локации, препятствия, бочки, клапаны и терминалы ====================

    @Test
    fun allFourLocationsHaveObstaclesCollisionBulletBlockingBarrelsVentsAndPads() {
        for (loc in ZombieLocation.entries) {
            val layout = loc.layout()
            assertTrue(layout.obstacles.isNotEmpty(), "$loc must have obstacles")
            assertTrue(layout.barrels.isNotEmpty(), "$loc must have barrels")
            assertTrue(layout.pads.isNotEmpty(), "$loc must have interactive pads")
            assertTrue(layout.enemySpawns.isNotEmpty(), "$loc must have enemy spawns")
            assertTrue(layout.playerSpawns.size >= 4, "$loc must have 4 player spawns")
        }
        assertTrue(ZombieLocation.MELTDOWN_LAB.layout().vents.isNotEmpty())
        assertTrue(ZombieLocation.VACCINE_SUBWAY.layout().vents.isNotEmpty())

        // OUTPOST_7: obstacle blocks movement and bullets; explosive barrel detonates; ammo terminal refills
        run {
            val engine = ZombieShooterEngine(Random(50))
            engine.startNewRun(
                location = ZombieLocation.OUTPOST_7,
                loadout = testLoadout(slot1 = ZombieWeaponDef.MIXMASTER_AR),
                seed = 50
            )
            clearInitialWaveSpawns(engine)
            val wall = engine.mapLayout.obstacles.first() // (210, 175, 140, 44)
            engine.localPlayer.x = wall.x - ZombieShooterEngine.PLAYER_RADIUS - 4f
            engine.localPlayer.y = wall.y + wall.h * 0.5f
            engine.autoAimEnabled = false
            engine.pointerAiming = true
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.moveInputX = 1f
            engine.moveInputY = 0f

            val shieldedBehindWall = engine.spawnDebugZombie(
                ZombieKind.SHAMBLER,
                wall.x + wall.w + 45f,
                wall.y + wall.h * 0.5f,
                hpOverride = 200f
            )
            engine.manualFiring = true
            repeat(25) { engine.step(1f / 60f) }
            assertTrue(engine.playerX <= wall.x - ZombieShooterEngine.PLAYER_RADIUS + 1f, "Player must collide with obstacle")
            assertEquals(200f, shieldedBehindWall.hp, 0.01f, "Obstacle must block bullets")

            // Explosive barrel detonation damages nearby zombie
            engine.manualFiring = false
            val barrel = engine.barrels.first { it.kind == ZombieBarrelKind.EXPLOSIVE }
            val nearBarrelZombie = engine.spawnDebugZombie(ZombieKind.BLOATER, barrel.x + 55f, barrel.y, hpOverride = 350f)
            engine.localPlayer.x = barrel.x - 105f
            engine.localPlayer.y = barrel.y
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true
            var barrelTicks = 0
            while (barrel.intact && barrelTicks++ < 120) {
                engine.step(1f / 60f)
            }
            assertFalse(barrel.intact, "Shooting explosive barrel must detonate it")
            assertTrue(nearBarrelZombie.hp < 350f, "Explosive barrel blast must damage nearby zombies")

            // Ammo Terminal interaction
            engine.manualFiring = false
            val ammoPad = engine.pads.first { it.def.kind == ZombiePadKind.AMMO_TERMINAL }
            engine.giveAmmo(1, mag = 0, reserve = 0)
            engine.localPlayer.x = ammoPad.def.x
            engine.localPlayer.y = ammoPad.def.y
            assertTrue(engine.triggerInteract())
            assertEquals(engine.localPlayer.maxMagFor(1), engine.ammoInMag(1))
            assertEquals(ZombieWeaponDef.MIXMASTER_AR.reserveMax, engine.ammoReserve(1))
            assertFalse(engine.triggerInteract(), "Ammo terminal should respect cooldown")
        }

        // MELTDOWN_LAB: vents cycle active & cryo barrel chills zombies
        run {
            val engine = ZombieShooterEngine(Random(51))
            engine.startNewRun(location = ZombieLocation.MELTDOWN_LAB, seed = 51)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            val vent = engine.vents.first()
            val zOnVent = engine.spawnDebugZombie(ZombieKind.BLOATER, vent.def.x, vent.def.y, hpOverride = 300f)
            var sawActiveVent = false
            repeat(600) {
                engine.step(1f / 60f)
                if (vent.isActive) sawActiveVent = true
                zOnVent.x = vent.def.x
                zOnVent.y = vent.def.y
            }
            assertTrue(sawActiveVent, "Meltdown Lab hazard vent must become active during its cycle")
            assertTrue(zOnVent.hp < 300f, "Active hazard vent must damage zombies inside")
        }

        // ONSLAUGHT_HELIPAD: turret pads require credits and spawn turret
        run {
            val engine = ZombieShooterEngine(Random(52))
            engine.startNewRun(location = ZombieLocation.ONSLAUGHT_HELIPAD, seed = 52)
            clearInitialWaveSpawns(engine)
            val turretPad = engine.pads.first { it.def.kind == ZombiePadKind.TURRET_PAD }
            engine.localPlayer.x = turretPad.def.x
            engine.localPlayer.y = turretPad.def.y
            engine.localPlayer.creditsEarned = 0
            assertFalse(engine.triggerInteract(), "Turret pad requires credits when cost > 0")
            engine.localPlayer.creditsEarned = turretPad.def.costCredits
            assertTrue(engine.triggerInteract())
            assertEquals(0, engine.localPlayer.creditsEarned)
            assertEquals(1, engine.activeTurrets.size)
        }
    }

    // ==================== 4. Бестиарий (7 архетипов) и 3 босса ====================

    @Test
    fun allSevenZombieArchetypesExhibitDistinctCombatBehaviors() {
        assertEquals(7, ZombieKind.entries.size)

        // BLOATER explodes on death -> acid pool + radial damage
        run {
            val engine = ZombieShooterEngine(Random(60))
            engine.startNewRun(loadout = testLoadout(slot1 = ZombieWeaponDef.JUPITER_SNIPER), seed = 60)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            engine.pointerAiming = true
            val bloater = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 70f, engine.playerY, hpOverride = 20f)
            val bystander = engine.spawnDebugZombie(ZombieKind.SHAMBLER, bloater.x + 50f, bloater.y, hpOverride = 200f)
            val hpBefore = engine.playerHp
            engine.aimInputX = 1f
            engine.aimInputY = 0f
            engine.manualFiring = true
            repeat(10) {
                engine.step(1f / 60f)
                engine.manualFiring = false
            }
            assertFalse(bloater in engine.zombies)
            assertTrue(engine.hazardPools.any { it.kind == ZombieShooterEngine.HazardPoolKind.ACID })
            assertTrue(engine.playerHp < hpBefore, "Bloater death burst should damage nearby player")
            assertTrue(bystander.hp < 200f, "Bloater death burst should damage nearby zombie")
        }

        // RIOT_SHIELD: frontal non-piercing reduced by 60% vs flank and piercing full damage
        run {
            // Frontal non-piercing (PISTOL) vs Flank non-piercing
            val frontEngine = ZombieShooterEngine(Random(61))
            frontEngine.startNewRun(loadout = testLoadout(slot1 = ZombieWeaponDef.HVM_001_PISTOL), seed = 61)
            clearInitialWaveSpawns(frontEngine)
            frontEngine.autoAimEnabled = false
            frontEngine.pointerAiming = true
            // Place player at x=400, riot zombie at x=500 facing left (angle=PI) -> bullet goes +X -> frontal hit!
            frontEngine.localPlayer.x = 400f
            frontEngine.localPlayer.y = 430f
            val frontZombie = frontEngine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 500f, 430f, hpOverride = 1000f)
            frontZombie.angle = kotlin.math.PI.toFloat()
            frontEngine.aimInputX = 1f
            frontEngine.aimInputY = 0f
            frontEngine.manualFiring = true
            repeat(15) {
                frontEngine.step(1f / 60f)
                frontEngine.manualFiring = false
                frontZombie.angle = kotlin.math.PI.toFloat()
            }
            val frontDamage = 1000f - frontZombie.hp

            val flankEngine = ZombieShooterEngine(Random(61))
            flankEngine.startNewRun(loadout = testLoadout(slot1 = ZombieWeaponDef.HVM_001_PISTOL), seed = 61)
            clearInitialWaveSpawns(flankEngine)
            flankEngine.autoAimEnabled = false
            flankEngine.pointerAiming = true
            flankEngine.localPlayer.x = 400f
            flankEngine.localPlayer.y = 430f
            val flankZombie = flankEngine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 500f, 430f, hpOverride = 1000f)
            flankZombie.angle = 0f // facing away (+X) -> bullet hits from behind
            flankEngine.aimInputX = 1f
            flankEngine.aimInputY = 0f
            flankEngine.manualFiring = true
            repeat(15) {
                flankEngine.step(1f / 60f)
                flankEngine.manualFiring = false
                flankZombie.angle = 0f
            }
            val flankDamage = 1000f - flankZombie.hp
            assertTrue(frontDamage < flankDamage * 0.55f, "Frontal non-pierce ($frontDamage) should be ~40% of flank ($flankDamage)")

            // Piercing sniper ignores frontal shield
            val pierceEngine = ZombieShooterEngine(Random(61))
            pierceEngine.startNewRun(loadout = testLoadout(slot1 = ZombieWeaponDef.JUPITER_SNIPER), seed = 61)
            clearInitialWaveSpawns(pierceEngine)
            pierceEngine.autoAimEnabled = false
            pierceEngine.pointerAiming = true
            pierceEngine.localPlayer.x = 400f
            pierceEngine.localPlayer.y = 430f
            val pierceZombie = pierceEngine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 500f, 430f, hpOverride = 1000f)
            pierceZombie.angle = kotlin.math.PI.toFloat()
            pierceEngine.aimInputX = 1f
            pierceEngine.aimInputY = 0f
            pierceEngine.manualFiring = true
            repeat(15) {
                pierceEngine.step(1f / 60f)
                pierceEngine.manualFiring = false
            }
            assertTrue(1000f - pierceZombie.hp >= ZombieWeaponDef.JUPITER_SNIPER.baseDamage * 0.95f)
        }

        // STALKER telegraphs then lunges; NECRO_SPAWNER heals allies and spawns 2 RUNNER minions; SPITTER spits acid pool
        run {
            val engine = ZombieShooterEngine(Random(62))
            engine.startNewRun(seed = 62)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false

            val stalker = engine.spawnDebugZombie(ZombieKind.STALKER, engine.playerX + 170f, engine.playerY, hpOverride = 300f)
            stalker.attackCooldown = 0f
            var sawTelegraph = false
            var sawLunge = false
            repeat(90) {
                engine.step(1f / 60f)
                if (stalker.stalkerTelegraphTimer > 0f) sawTelegraph = true
                if (stalker.stalkerLungeTimer > 0f) sawLunge = true
            }
            assertTrue(sawTelegraph && sawLunge, "Stalker must telegraph and execute lunge")

            clearInitialWaveSpawns(engine)
            val necro = engine.spawnDebugZombie(ZombieKind.NECRO_SPAWNER, engine.playerX + 310f, engine.playerY, hpOverride = 500f)
            val injured = engine.spawnDebugZombie(ZombieKind.SHAMBLER, necro.x + 40f, necro.y, hpOverride = 200f)
            injured.hp = 100f
            necro.attackCooldown = 0f
            necro.secondaryCooldown = 0f
            // Некромант последовательно выполняет каст призыва и каст лечения без перекрытия
            repeat(95) { engine.step(1f / 60f) }
            assertTrue(injured.hp > 100f, "Necro Spawner must heal nearby ally zombie")
            assertEquals(2, engine.zombies.count { it.kind == ZombieKind.RUNNER }, "Necro Spawner must summon 2 RUNNER minions")

            clearInitialWaveSpawns(engine)
            val spitter = engine.spawnDebugZombie(ZombieKind.SPITTER, engine.playerX + 260f, engine.playerY, hpOverride = 200f)
            spitter.attackCooldown = 0f
            // Плеватель завершает замах головы (280ms) и выпускает снаряд в момент распрямления
            repeat(24) { engine.step(1f / 60f) }
            assertEquals(1, engine.enemyProjectiles.size, "Spitter must fire acid projectile")
            assertTrue(engine.enemyProjectiles.first().leavesAcidPool)
            repeat(180) { engine.step(1f / 60f) }
            assertTrue(engine.hazardPools.any { it.kind == ZombieShooterEngine.HazardPoolKind.ACID })
        }
    }

    @Test
    fun allThreeBossesTransitionToPhase2AtThresholdAndEmitBossRoar() {
        assertEquals(ZombieBossType.SCAVENGER_BRUTE, ZombieBossType.forWave(1))
        assertEquals(ZombieBossType.REGURGITATOR, ZombieBossType.forWave(5))
        assertEquals(ZombieBossType.DEVASTATOR, ZombieBossType.forWave(10))
        assertEquals(ZombieBossType.WICKER_APEX, ZombieBossType.forWave(15))

        for (bossType in ZombieBossType.entries) {
            val engine = ZombieShooterEngine(Random(70 + bossType.ordinal))
            engine.startNewRun(seed = 70L + bossType.ordinal)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false

            val boss = engine.spawnDebugZombie(
                ZombieKind.RIOT_SHIELD,
                engine.playerX + 260f,
                engine.playerY,
                bossType = bossType
            )
            assertEquals(boss, engine.activeBoss)
            assertFalse(boss.bossPhase2)

            // Drop HP strictly below phase2Threshold (0.50f / 0.55f)
            boss.hp = boss.maxHp * (bossType.phase2Threshold - 0.05f)
            val evs = engine.step(1f / 60f)

            assertTrue(boss.bossPhase2, "$bossType must enter phase 2 below ${bossType.phase2Threshold}")
            assertTrue(ZombieSoundEvent.BOSS_ROAR in evs, "$bossType phase 2 must emit BOSS_ROAR")
            when (bossType) {
                ZombieBossType.SCAVENGER_BRUTE -> assertTrue(boss.bossPhase2)
                ZombieBossType.REGURGITATOR -> assertEquals(2, engine.zombies.count { it.kind == ZombieKind.BLOATER })
                ZombieBossType.DEVASTATOR -> assertTrue(boss.bossShieldTimer > 0f)
                ZombieBossType.WICKER_APEX -> assertEquals(2, engine.zombies.count { it.kind == ZombieKind.STALKER })
            }
        }
    }

    // ==================== 5. Co-op Downed/Revive, Scaling, Solo Kit & PointerAiming ====================

    @Test
    fun soloEmergencyReviveKitSavesOnceThenTriggersGameOver() {
        val engine = ZombieShooterEngine(Random(80))
        engine.startNewRun(seed = 80)
        clearInitialWaveSpawns(engine)
        engine.autoAimEnabled = false
        assertTrue(engine.localPlayer.emergencyReviveAvailable)

        // Spawn a heavy hitter right next to player; touch alone must NOT instant-kill before windup finishes
        val boss = engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, engine.playerX + 42f, engine.playerY, bossType = ZombieBossType.WICKER_APEX)
        engine.localPlayer.hp = 1
        val ev1 = ArrayList<ZombieSoundEvent>()
        var revived = false
        repeat(60) {
            ev1.addAll(engine.step(1f / 60f))
            if (!engine.localPlayer.emergencyReviveAvailable) {
                revived = true
                return@repeat
            }
        }
        assertTrue(revived, "Boss melee strike must trigger solo emergency revive once windup lands")
        assertEquals(ZombieGameStatus.RUNNING, engine.status)
        assertFalse(engine.localPlayer.emergencyReviveAvailable)
        assertTrue(engine.playerHp >= (engine.playerMaxHp * 0.45f).roundToInt())
        assertTrue(engine.playerShield >= 35)
        assertTrue(ZombieSoundEvent.REVIVE in ev1)

        // Expire invulnerability & deplete shield/HP for second lethal hit -> GAME_OVER
        engine.localPlayer.invulnTimer = 0f
        engine.localPlayer.shield = 0
        engine.localPlayer.hp = 1
        boss.x = engine.playerX + 42f
        boss.y = engine.playerY
        boss.attackPhase = ZombieAttackPhase.IDLE
        boss.meleeCooldown = 0f
        val ev2 = ArrayList<ZombieSoundEvent>()
        repeat(60) {
            if (engine.status != ZombieGameStatus.GAME_OVER) {
                ev2.addAll(engine.step(1f / 60f))
            }
        }
        assertEquals(ZombieGameStatus.GAME_OVER, engine.status)
        assertTrue(ZombieSoundEvent.GAME_OVER in ev2)
    }

    @Test
    fun coopDownedReviveBleedoutWaveRespawnAndAllDeadGameOver() {
        val medicLoadout = testLoadout(cls = ZombieClass.MEDIC, skillRanks = intArrayOf(0, 3, 0, 0))
        val assaultLoadout = testLoadout(cls = ZombieClass.ASSAULT)
        val engine = ZombieShooterEngine(Random(81))
        engine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 81,
            localLoadout = assaultLoadout,
            localName = "P1",
            localPeerId = "p1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("p2", "Medic", medicLoadout)),
            isCoop = true,
            authoritativeHost = true
        )
        clearInitialWaveSpawns(engine)
        engine.players.forEach { it.autoAimEnabled = false }
        val p1 = engine.players[0]
        val medic = engine.players[1]
        assertFalse(p1.emergencyReviveAvailable)

        // Down P1 by melee strike while Medic is far away
        p1.hp = 1
        val attacker = engine.spawnDebugZombie(ZombieKind.BLOATER, p1.x + 36f, p1.y, hpOverride = 500f)
        medic.x = p1.x + 250f
        repeat(60) { if (!p1.downed) engine.step(1f / 60f) }
        assertTrue(p1.downed && p1.alive)
        assertEquals(ZombieShooterEngine.DOWNED_BLEEDOUT_SEC, p1.bleedoutTimer, 0.3f)

        // Move Medic within REVIVE_RANGE -> fast Medic revive
        clearInitialWaveSpawns(engine)
        medic.x = p1.x + 20f
        medic.y = p1.y
        var sawRevive = false
        repeat(120) {
            val evs = engine.step(1f / 60f)
            if (ZombieSoundEvent.REVIVE in evs) {
                sawRevive = true
                return@repeat
            }
        }
        assertTrue(sawRevive)
        assertFalse(p1.downed)
        assertTrue(p1.alive)
        assertTrue(p1.shield >= 35, "Medic Field Triage should grant bonus shield on revive")

        // Down P1 again and let bleedout expire -> dead until wave end -> respawns at wave clear
        p1.invulnTimer = 0f
        p1.shield = 0
        p1.hp = 1
        medic.x = p1.x + 300f
        engine.spawnDebugZombie(ZombieKind.BLOATER, p1.x + 36f, p1.y, hpOverride = 500f)
        repeat(60) { if (!p1.downed) engine.step(1f / 60f) }
        assertTrue(p1.downed)
        clearInitialWaveSpawns(engine)
        repeat(1150) {
            medic.invulnTimer = 1f // keep standing teammate alive during P1 bleedout
            engine.step(1f / 60f)
        } // > 18s
        assertFalse(p1.downed)
        assertFalse(p1.alive)
        assertEquals(ZombieGameStatus.RUNNING, engine.status)

        // Simulate clearing wave: exhaust remaining wave spawns
        var clearSafety = 0
        while (engine.waveBreakTimer <= 0f && clearSafety++ < 500) {
            engine.zombies.clear()
            medic.invulnTimer = 1f
            engine.step(0.05f)
        }
        assertTrue(engine.waveBreakTimer > 0f, "Wave should clear when spawns exhausted")
        assertTrue(p1.alive && !p1.downed, "Dead teammate must respawn at wave end")

        // All downed/dead simultaneously -> GAME_OVER
        p1.invulnTimer = 0f; p1.hp = 1; p1.shield = 0
        medic.invulnTimer = 0f; medic.hp = 1; medic.shield = 0
        engine.spawnDebugZombie(ZombieKind.BLOATER, p1.x + 36f, p1.y)
        engine.spawnDebugZombie(ZombieKind.BLOATER, medic.x + 36f, medic.y)
        repeat(70) { if (engine.status != ZombieGameStatus.GAME_OVER) engine.step(1f / 60f) }
        assertEquals(ZombieGameStatus.GAME_OVER, engine.status)
    }

    @Test
    fun waveScalingAndPointerAimingSemanticsWorkDeterministically() {
        val hpByPlayerCount = (1..4).map { count ->
            val engine = ZombieShooterEngine(Random(90))
            val remotes = (2..count).map { idx ->
                ZombieShooterEngine.RemotePlayerInit("p$idx", "P$idx", ZombieLoadout())
            }
            engine.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 90,
                localLoadout = ZombieLoadout(),
                localName = "P1",
                localPeerId = "p1",
                remotePlayers = remotes,
                isCoop = count > 1
            )
            repeat(35) { engine.step(1f / 60f) }
            engine.zombies.first().maxHp / engine.zombies.first().kind.baseHp
        }
        assertTrue(hpByPlayerCount[1] > hpByPlayerCount[0])
        assertTrue(hpByPlayerCount[2] > hpByPlayerCount[1])
        assertTrue(hpByPlayerCount[3] > hpByPlayerCount[2])

        // pointerAiming holds fire until manualFiring = true; right-stick (!pointerAiming) auto-fires > 0.30f
        val aimEngine = ZombieShooterEngine(Random(91))
        aimEngine.startNewRun(loadout = testLoadout(ZombieClass.ASSAULT), seed = 91)
        clearInitialWaveSpawns(aimEngine)
        aimEngine.setViewportSize(960f, 640f, compactPhone = false)
        val (centerX, centerY) = aimEngine.screenToWorld(0.5f, 0.5f)
        assertEquals(aimEngine.cameraRect.centerX, centerX, 0.01f)
        assertEquals(aimEngine.cameraRect.centerY, centerY, 0.01f)

        aimEngine.autoAimEnabled = false
        aimEngine.pointerAiming = true
        aimEngine.manualFiring = false
        aimEngine.aimAtNormalizedScreen(0.85f, 0.5f)
        aimEngine.step(1f / 60f)
        assertTrue(abs(aimEngine.playerAngle) < 0.2f, "Mouse aim should orient player toward right side of screen")
        assertTrue(aimEngine.bullets.isEmpty(), "pointerAiming=true must NOT fire without LMB (manualFiring)")

        aimEngine.manualFiring = true
        aimEngine.step(1f / 60f)
        assertTrue(aimEngine.bullets.isNotEmpty(), "pointerAiming=true must fire when manualFiring=true")

        // Touch right-stick (!pointerAiming) fires automatically above 0.30f
        aimEngine.bullets.clear()
        aimEngine.pointerAiming = false
        aimEngine.manualFiring = false
        aimEngine.aimInputX = 0f
        aimEngine.aimInputY = 0.75f
        repeat(20) { aimEngine.step(1f / 60f) }
        assertTrue(aimEngine.bullets.isNotEmpty(), "Touch right-stick above 0.30f must auto-fire")
    }

    // ==================== 6. ZombieProfileStore: Round-Trip, Corrupt JSON & Bounds ====================

    @Test
    fun profileStoreRoundTripsRecoversCorruptJsonAndClampsBounds() {
        val prefs = newInMemoryPrefs()
        val initial = ZombiePlayerProfile(
            playerName = "BakaTester",
            credits = 4200,
            xp = 180,
            level = 7,
            skillPoints = 3,
            selectedClass = ZombieClass.MEDIC,
            selectedLocation = ZombieLocation.MELTDOWN_LAB,
            selectedDifficulty = ZombieDifficulty.NIGHTMARE,
            classSkillRanks = ZombieClass.entries.associateWith {
                if (it == ZombieClass.MEDIC) listOf(4, 2, 1, 3) else listOf(0, 0, 0, 0)
            },
            unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.JUPITER_SNIPER),
            weaponTiers = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD,
                ZombieWeaponDef.JUPITER_SNIPER to ZombieItemTier.BLACK
            ),
            weaponLevels = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to 3,
                ZombieWeaponDef.JUPITER_SNIPER to 8
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.JUPITER_SNIPER,
                ZombieWeaponDef.HVM_001_PISTOL
            ),
            unlockedArmors = ZombieArmorSlot.entries.map { ZombieArmorDef.starterFor(it) }.toSet() + ZombieArmorDef.TITAN_PLATE,
            armorLevels = mapOf(ZombieArmorDef.TITAN_PLATE to 6),
            equippedArmor = ZombieArmorSlot.entries.associateWith { ZombieArmorDef.starterFor(it) } +
                (ZombieArmorSlot.VEST to ZombieArmorDef.TITAN_PLATE),
            bestScore = 123_456,
            bestWave = 14,
            totalKills = 987,
            audioEnabled = false,
            autoAimEnabled = false
        )

        ZombieProfileStore.save(prefs, initial)
        assertEquals(123_456, prefs.getInt(KEY_ZOMBIE_BEST_SCORE, -1))
        assertEquals(14, prefs.getInt(KEY_ZOMBIE_BEST_WAVE, -1))
        assertEquals(987, prefs.getInt(KEY_ZOMBIE_TOTAL_KILLS, -1))

        val loaded = ZombieProfileStore.load(prefs)
        assertEquals("BakaTester", loaded.playerName)
        assertEquals(4200, loaded.credits)
        assertEquals(7, loaded.level)
        assertEquals(ZombieClass.MEDIC, loaded.selectedClass)
        assertEquals(ZombieLocation.MELTDOWN_LAB, loaded.selectedLocation)
        assertEquals(ZombieDifficulty.NIGHTMARE, loaded.selectedDifficulty)
        assertTrue(intArrayOf(4, 2, 1, 3).contentEquals(loaded.skillRanksFor(ZombieClass.MEDIC)))
        assertEquals(ZombieItemTier.BLACK, loaded.weaponTier(ZombieWeaponDef.JUPITER_SNIPER))
        assertEquals(8, loaded.weaponLevel(ZombieWeaponDef.JUPITER_SNIPER))
        assertEquals(ZombieArmorDef.TITAN_PLATE, loaded.equippedArmor[ZombieArmorSlot.VEST])
        assertEquals(6, loaded.armorLevel(ZombieArmorDef.TITAN_PLATE))
        assertEquals(123_456, loaded.bestScore)
        assertEquals(14, loaded.bestWave)
        assertEquals(987, loaded.totalKills)
        assertFalse(loaded.audioEnabled)
        assertFalse(loaded.autoAimEnabled)

        // Corrupt JSON recovery preserves legacy scores
        prefs.edit().putString("zombie_profile_v2", "{corrupted_json").commit()
        val recovered = ZombieProfileStore.load(prefs)
        assertEquals(1, recovered.level)
        assertEquals(123_456, recovered.bestScore)
        assertEquals(14, recovered.bestWave)
        assertEquals(987, recovered.totalKills)

        // Out-of-bounds values get clamped cleanly
        val unboundedJson = """
            {
              "level": 999,
              "credits": -500,
              "skillPoints": 9999,
              "classSkillRanks": {"ASSAULT": [99, -5, 6, 3]},
              "unlockedWeapons": ["HVM_001_PISTOL", "MIXMASTER_AR"],
              "weaponLevels": {"MIXMASTER_AR": 99},
              "bestScore": 999999999,
              "bestWave": 0,
              "totalKills": -10
            }
        """.trimIndent()
        prefs.edit()
            .putInt(KEY_ZOMBIE_BEST_SCORE, 0)
            .putInt(KEY_ZOMBIE_BEST_WAVE, 1)
            .putInt(KEY_ZOMBIE_TOTAL_KILLS, 0)
            .putString("zombie_profile_v2", unboundedJson)
            .commit()
        val clamped = ZombieProfileStore.load(prefs)
        assertEquals(ZOMBIE_MAX_PLAYER_LEVEL, clamped.level)
        assertEquals(0, clamped.credits)
        assertTrue(intArrayOf(5, 0, 5, 3).contentEquals(clamped.skillRanksFor(ZombieClass.ASSAULT)))
        assertEquals(ZOMBIE_MAX_ITEM_LEVEL, clamped.weaponLevel(ZombieWeaponDef.MIXMASTER_AR))
        assertEquals(ZOMBIE_MAX_LEADERBOARD_SCORE, clamped.bestScore)
        assertEquals(1, clamped.bestWave)
        assertEquals(0, clamped.totalKills)
    }

    @Test
    fun removePlayerByPeerIdReindexesRemainingPlayersAndRemapsOwnerIndices() {
        val engine = ZombieShooterEngine(Random(303))
        val hostLoadout = testLoadout(cls = ZombieClass.ASSAULT, slot1 = ZombieWeaponDef.MIXMASTER_AR)
        val g1Loadout = testLoadout(cls = ZombieClass.HEAVY, slot1 = ZombieWeaponDef.HOTSPOT_LMG)
        val g2Loadout = testLoadout(
            cls = ZombieClass.MEDIC,
            slot1 = ZombieWeaponDef.STRIPPER_SHOTGUN,
            slot2 = ZombieWeaponDef.SCALPEL_FLECHETTE
        )
        val g3Loadout = testLoadout(
            cls = ZombieClass.HEAVY,
            slot1 = ZombieWeaponDef.GIGAVOLT_LAUNCHER,
            slot2 = ZombieWeaponDef.ROTARY_MINIGUN
        )
        engine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 303L,
            localLoadout = hostLoadout,
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(
                ZombieShooterEngine.RemotePlayerInit("g1", "MiddleG1", g1Loadout),
                ZombieShooterEngine.RemotePlayerInit("g2", "G2Medic", g2Loadout),
                ZombieShooterEngine.RemotePlayerInit("g3", "G3Heavy", g3Loadout)
            ),
            isCoop = true,
            authoritativeHost = true
        )
        clearInitialWaveSpawns(engine)
        engine.players.forEach { p ->
            p.autoAimEnabled = false
            p.pointerAiming = true
            p.aimInputX = 1f
            p.aimInputY = 0f
            p.manualFiring = true
        }

        // Create bullets from all 4 players (0..3), turret from g1(1) & g3(3), field from g2(2)
        assertTrue(engine.triggerSkillE(1)) // g1 turret (ownerIndex = 1)
        assertTrue(engine.triggerSkillQ(2)) // g2 field (ownerIndex = 2)
        assertTrue(engine.triggerSkillE(3)) // g3 turret (ownerIndex = 3)
        engine.step(1f / 60f)
        engine.players.forEach { it.manualFiring = false }

        val ownersBefore = engine.bullets.map { it.ownerIndex }.toSet()
        assertEquals(setOf(0, 1, 2, 3), ownersBefore)
        assertEquals(listOf(1, 3), engine.activeTurrets.map { it.ownerIndex })
        assertEquals(listOf(2), engine.activeFields.map { it.ownerIndex })

        // Remove middle player g1 (index 1)
        engine.removePlayerByPeerId("g1")

        assertEquals(listOf("host" to 0, "g2" to 1, "g3" to 2), engine.players.map { it.peerId to it.index })
        assertEquals(0, engine.localPlayerIndex)
        assertEquals(setOf(0, -1, 1, 2), engine.bullets.map { it.ownerIndex }.toSet())
        assertEquals(listOf(-1, 2), engine.activeTurrets.map { it.ownerIndex })
        assertEquals(listOf(1), engine.activeFields.map { it.ownerIndex })

        // Verify g2 (new index 1) and g3 (new index 2) actions & kill attribution work cleanly
        val g2 = engine.players[1]
        val g3 = engine.players[2]
        assertTrue(engine.selectSlot(2, g2.index))
        assertEquals(ZombieWeaponDef.SCALPEL_FLECHETTE, g2.currentWeapon)
        g2.magAmmo[2] = g2.maxMagFor(2) - 1
        assertTrue(engine.triggerReload(g2.index))
        assertTrue(engine.triggerDash(g2.index))
        g2.skillQCooldown = 0f
        assertTrue(engine.triggerSkillQ(g2.index))
        assertTrue(engine.triggerSkillE(g2.index))

        assertTrue(engine.selectSlot(2, g3.index))
        assertEquals(ZombieWeaponDef.ROTARY_MINIGUN, g3.currentWeapon)
        g3.skillQCooldown = 0f
        assertTrue(engine.triggerSkillQ(g3.index))

        engine.bullets.clear()
        engine.activeTurrets.clear()
        g3.fireCooldown = 0f
        val victim = engine.spawnDebugZombie(ZombieKind.SHAMBLER, g3.x + 80f, g3.y, hpOverride = 10f)
        g3.aimInputX = 1f
        g3.aimInputY = 0f
        g3.manualFiring = true
        repeat(15) {
            engine.step(1f / 60f)
            g3.manualFiring = false
        }
        assertFalse(victim in engine.zombies)
        assertEquals(1, g3.kills, "Kill after middle-peer removal must attribute to re-indexed g3")
        assertEquals(0, g2.kills)
    }

    // ==================== P0: Рывок, автоогонь/мышь, приоритет F и контрольная арифметика ====================

    @Test
    fun p0DashHandlesDiagonalWallsCornersStationaryCursorAndFallback() {
        // 1. W+D diagonal dash covers 99.2 units and stops on release
        run {
            val engine = ZombieShooterEngine(Random(91))
            engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 91)
            clearInitialWaveSpawns(engine)
            val startX = engine.playerX
            val startY = engine.playerY
            engine.moveInputX = 1f
            engine.moveInputY = -1f
            assertTrue(engine.triggerDash())
            assertFalse(engine.triggerDash(), "Repeat dash during cooldown must be ignored")
            repeat(12) {
                if (engine.dashTimer > 0f) engine.step(1f / 60f)
            }
            val dist = hypot(engine.playerX - startX, engine.playerY - startY)
            assertEquals(99.2f, dist, 0.25f)
            assertTrue(engine.playerX > startX + 65f && engine.playerY < startY - 65f)
            engine.moveInputX = 0f
            engine.moveInputY = 0f
            val stopX = engine.playerX
            val stopY = engine.playerY
            repeat(5) { engine.step(1f / 60f) }
            assertEquals(stopX, engine.playerX, 0.001f)
            assertEquals(stopY, engine.playerY, 0.001f)
        }

        // 2. Dash into a solid wall and corner never penetrates geometry
        run {
            val engine = ZombieShooterEngine(Random(92))
            engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 92)
            clearInitialWaveSpawns(engine)
            val wall = engine.mapLayout.obstacles.first()
            engine.localPlayer.x = wall.x - ZombieShooterEngine.PLAYER_RADIUS - 6f
            engine.localPlayer.y = wall.y + wall.h * 0.5f
            engine.moveInputX = 1f
            engine.moveInputY = 0f
            assertTrue(engine.triggerDash())
            repeat(15) { engine.step(1f / 60f) }
            assertTrue(
                engine.playerX <= wall.x - ZombieShooterEngine.PLAYER_RADIUS + 0.5f,
                "Wall must not let dash penetrate: playerX=${engine.playerX}, wallLeft=${wall.x}"
            )
            // Corner slide along arena edge
            engine.localPlayer.dashCooldownTimer = 0f
            engine.localPlayer.x = 30f
            engine.localPlayer.y = 30f
            engine.moveInputX = -1f
            engine.moveInputY = -1f
            assertTrue(engine.triggerDash())
            repeat(15) { engine.step(1f / 60f) }
            assertTrue(engine.playerX >= ZombieShooterEngine.PLAYER_RADIUS + 7.5f)
            assertTrue(engine.playerY >= ZombieShooterEngine.PLAYER_RADIUS + 7.5f)
        }

        // 3. Stationary dash aims toward active cursor; fallback uses facing angle when cursor absent
        run {
            val engine = ZombieShooterEngine(Random(93))
            engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 93)
            clearInitialWaveSpawns(engine)
            engine.setViewportSize(1167f, 754f, compactPhone = false)
            engine.localPlayer.angle = 0f
            engine.updateMouseAim(0.5f, 0.1f, firing = false) // cursor above player
            val y0 = engine.playerY
            assertTrue(engine.triggerDash())
            repeat(12) { if (engine.dashTimer > 0f) engine.step(1f / 60f) }
            assertTrue(engine.playerY < y0 - 85f, "Stationary dash must go toward active cursor")

            engine.localPlayer.dashCooldownTimer = 0f
            engine.clearMouseAim()
            engine.localPlayer.angle = kotlin.math.PI.toFloat() // facing left
            val x0 = engine.playerX
            assertTrue(engine.triggerDash())
            repeat(12) { if (engine.dashTimer > 0f) engine.step(1f / 60f) }
            assertTrue(engine.playerX < x0 - 85f, "Without cursor, stationary dash must use facing angle")
        }
    }

    @Test
    fun p0AutoAimHoverPressReleaseExitAndCameraScalingWorkWithoutWastingAmmo() {
        val engine = ZombieShooterEngine(Random(14))
        engine.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = testLoadout(ZombieClass.ASSAULT), seed = 14)
        clearInitialWaveSpawns(engine)
        engine.setViewportSize(1167f, 754f, compactPhone = false)
        engine.autoAimEnabled = true
        val rightEnemy = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 160f, engine.playerY, hpOverride = 800f)

        // Hover cursor on left with auto-aim ON -> still auto-fires at visible enemy on right
        engine.updateMouseAim(0.12f, 0.5f, firing = false)
        repeat(15) { engine.step(1f / 60f) }
        assertTrue(abs(engine.playerAngle) < 0.3f, "Hover must not hijack auto-aim")
        assertTrue(rightEnemy.hp < 800f, "Auto-aim must damage right enemy during hover")

        // Press LMB on left -> immediate priority to cursor on left
        val shotsBeforeLmb = engine.localPlayer.shotsFired
        engine.updateMouseAim(0.12f, 0.5f, firing = true)
        repeat(15) { engine.step(1f / 60f) }
        assertTrue(abs(engine.playerAngle) > 2.2f, "Held LMB must aim toward left cursor")
        assertTrue(engine.localPlayer.shotsFired > shotsBeforeLmb)

        // Release LMB -> auto-aim resumes right on next available shot
        val hpBeforeResume = rightEnemy.hp
        engine.updateMouseAim(0.12f, 0.5f, firing = false)
        repeat(24) { engine.step(1f / 60f) }
        assertTrue(abs(engine.playerAngle) < 0.35f, "Auto-aim must return after LMB release")
        assertTrue(rightEnemy.hp < hpBeforeResume, "Auto-aim must resume firing after LMB release")

        // Auto OFF -> pure mouse movement spends zero ammo
        engine.autoAimEnabled = false
        val ammoBeforeHover = engine.ammoInMag(engine.currentSlot)
        engine.updateMouseAim(0.85f, 0.25f, firing = false)
        repeat(30) { engine.step(1f / 60f) }
        assertEquals(ammoBeforeHover, engine.ammoInMag(engine.currentSlot), "Hover with auto OFF must not spend ammo")

        // Press E on Assault activates 5s AP rounds immediately; on Medic uses exact current cursor coordinates
        assertTrue(engine.triggerSkillE())
        assertEquals(5.0f, engine.apAmmoTimer, 0.001f)

        val medicEng = ZombieShooterEngine(Random(15))
        medicEng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = testLoadout(ZombieClass.MEDIC), seed = 15)
        clearInitialWaveSpawns(medicEng)
        medicEng.setViewportSize(1167f, 754f, compactPhone = false)
        medicEng.autoAimEnabled = false
        val cryoVictim = medicEng.spawnDebugZombie(ZombieKind.BLOATER, medicEng.playerX - 140f, medicEng.playerY, hpOverride = 500f)
        medicEng.updateMouseAim(0.28f, 0.5f, firing = false)
        assertTrue(medicEng.triggerSkillE())
        assertTrue(cryoVictim.cryoTimer > 1f, "Medic Cryo-Bomb must land at cursor position at key press")
    }

    @Test
    fun p0ReviveTakesPriorityOverPaidTurretPadAndPersistsBoostAcrossTicks() {
        // Exact Codex reproduction: ONSLAUGHT_HELIPAD, NORMAL, seed 91, 2 players
        val engine = ZombieShooterEngine(Random(91))
        engine.configureMatch(
            location = ZombieLocation.ONSLAUGHT_HELIPAD,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 91L,
            localLoadout = testLoadout(ZombieClass.ASSAULT),
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(
                ZombieShooterEngine.RemotePlayerInit("g1", "Ally", testLoadout(ZombieClass.MEDIC))
            ),
            isCoop = true,
            authoritativeHost = true
        )
        clearInitialWaveSpawns(engine)
        val host = engine.players[0]
        val ally = engine.players[1]
        host.x = 430f
        host.y = 430f
        host.creditsEarned = 100
        ally.x = 450f
        ally.y = 430f
        ally.downed = true
        ally.hp = 0
        ally.bleedoutTimer = 15f
        ally.reviveProgress = 0f

        assertNotNull(engine.findRevivableTeammate(0), "Downed ally must be revivable at (450,430)")
        val target = engine.findInteractionTarget(0)
        assertTrue(target is ZombieShooterEngine.InteractionTarget.Revive, "Prompt priority must be Revive over turret pad")

        assertTrue(engine.triggerInteract(0))
        assertEquals(100, host.creditsEarned, "F near downed ally and turret pad must NOT spend turret credits")
        assertEquals(0, engine.activeTurrets.size, "F near downed ally must NOT spawn a turret")
        assertTrue(host.reviveBoostTimer > 1.0f, "Revive boost must persist longer than a single tick")

        // Compare revive progress WITH F boost vs passive proximity WITHOUT F
        repeat(30) { engine.step(1f / 60f) } // 0.5s
        val boostedProgress = ally.reviveProgress

        val passiveEngine = ZombieShooterEngine(Random(91))
        passiveEngine.configureMatch(
            location = ZombieLocation.ONSLAUGHT_HELIPAD,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 91L,
            localLoadout = testLoadout(ZombieClass.ASSAULT),
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(
                ZombieShooterEngine.RemotePlayerInit("g1", "Ally", testLoadout(ZombieClass.MEDIC))
            ),
            isCoop = true,
            authoritativeHost = true
        )
        clearInitialWaveSpawns(passiveEngine)
        passiveEngine.players[0].apply { x = 430f; y = 430f; creditsEarned = 100 }
        passiveEngine.players[1].apply { x = 450f; y = 430f; downed = true; hp = 0; bleedoutTimer = 15f; reviveProgress = 0f }
        repeat(30) { passiveEngine.step(1f / 60f) }
        val passiveProgress = passiveEngine.players[1].reviveProgress
        assertTrue(boostedProgress > passiveProgress * 1.18f, "F boost ($boostedProgress) must substantially exceed passive revive ($passiveProgress)")

        // Once ally is up, turret pad at 79 credits fails cleanly, at 80 credits spends 80 and deploys 1 turret once
        ally.downed = false
        ally.hp = ally.maxHp
        host.creditsEarned = 79
        val lockedTarget = engine.findInteractionTarget(0)
        assertTrue(lockedTarget is ZombieShooterEngine.InteractionTarget.TurretPad && !lockedTarget.canAfford)
        assertFalse(engine.triggerInteract(0))
        assertEquals(79, host.creditsEarned)
        assertEquals(0, engine.activeTurrets.size)

        host.creditsEarned = 80
        val readyTarget = engine.findInteractionTarget(0)
        assertTrue(readyTarget is ZombieShooterEngine.InteractionTarget.TurretPad && readyTarget.canAfford)
        assertTrue(engine.triggerInteract(0))
        assertEquals(0, host.creditsEarned)
        assertEquals(1, engine.activeTurrets.size)
        assertFalse(engine.triggerInteract(0), "Immediate repeat F on cooldown must not double-trigger")
    }

    @Test
    fun p0ReviveRangeBoundaryMatchesPromptActionAndProgressAcross68To85() {
        fun setupHelipadPair(hostX: Float, hostY: Float, guestX: Float, guestY: Float, credits: Int = 0): ZombieShooterEngine {
            val engine = ZombieShooterEngine(Random(91))
            engine.configureMatch(
                location = ZombieLocation.ONSLAUGHT_HELIPAD,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 91L,
                localLoadout = testLoadout(ZombieClass.ASSAULT),
                localName = "Host",
                localPeerId = "host",
                remotePlayers = listOf(
                    ZombieShooterEngine.RemotePlayerInit("g1", "Guest", testLoadout(ZombieClass.ASSAULT))
                ),
                isCoop = true,
                authoritativeHost = true
            )
            clearInitialWaveSpawns(engine)
            engine.players[0].apply { x = hostX; y = hostY; creditsEarned = credits }
            engine.players[1].apply {
                x = guestX; y = guestY
                downed = true; hp = 0; bleedoutTimer = 30f; reviveProgress = 0f
            }
            return engine
        }

        // d = 68 (внутри REVIVE_RANGE): подсказка есть, пассивный прогресс ~0.20, с F быстрее и без промаха
        val at68Passive = setupHelipadPair(640f, 430f, 640f + 68f, 430f)
        assertNotNull(at68Passive.findRevivableTeammate(0), "d=68 must be revivable")
        assertTrue(at68Passive.findInteractionTarget(0) is ZombieShooterEngine.InteractionTarget.Revive)
        repeat(30) { at68Passive.step(1f / 60f) }
        val passive68 = at68Passive.players[1].reviveProgress
        assertEquals(0.20f, passive68, 0.02f, "d=68 passive revive over 0.5s must be ~0.20")

        val at68Boosted = setupHelipadPair(640f, 430f, 640f + 68f, 430f)
        assertTrue(at68Boosted.triggerInteract(0), "d=68 F must trigger revive boost")
        repeat(30) { at68Boosted.step(1f / 60f) }
        assertTrue(
            at68Boosted.players[1].reviveProgress > passive68 * 1.18f,
            "d=68 F boost (${at68Boosted.players[1].reviveProgress}) must boost revive over passive ($passive68)"
        )

        // d = 69, 76, 84, 85 (снаружи REVIVE_RANGE): ни подсказки, ни срабатывания F в пустоту, прогресс строго 0
        for (d in listOf(69f, 76f, 84f, 85f)) {
            val outside = setupHelipadPair(640f, 430f, 640f + d, 430f)
            assertNull(outside.findRevivableTeammate(0), "d=$d must NOT report revivable ally")
            assertNull(outside.findInteractionTarget(0), "d=$d must NOT show revive prompt")
            assertFalse(outside.triggerInteract(0), "d=$d F must NOT trigger into empty air")
            repeat(30) { outside.step(1f / 60f) }
            assertEquals(0f, outside.players[1].reviveProgress, 0.0001f, "d=$d progress must remain 0")
        }

        // Граница рядом с платной турелью (430,430, 100 кр.):
        // d = 68 -> приоритет поднятия, F не списывает 80 кр. и ускоряет поднятие
        val padBoundary68 = setupHelipadPair(430f, 430f, 430f + 68f, 430f, credits = 100)
        assertTrue(padBoundary68.findInteractionTarget(0) is ZombieShooterEngine.InteractionTarget.Revive)
        assertTrue(padBoundary68.triggerInteract(0))
        assertEquals(100, padBoundary68.players[0].creditsEarned)
        assertEquals(0, padBoundary68.activeTurrets.size)
        repeat(30) { padBoundary68.step(1f / 60f) }
        assertTrue(padBoundary68.players[1].reviveProgress > 0.22f)

        // d = 69 -> поднятие недоступно, подсказка честно показывает турель (без ложной подсказки поднятия)
        val padBoundary69 = setupHelipadPair(430f, 430f, 430f + 69f, 430f, credits = 100)
        assertNull(padBoundary69.findRevivableTeammate(0))
        assertTrue(padBoundary69.findInteractionTarget(0) is ZombieShooterEngine.InteractionTarget.TurretPad)
    }

    @Test
    fun p0ControlRewardArithmeticLevelingAndProfileReloadMatchSpec() {
        val prefs = newInMemoryPrefs()
        val start = ZombiePlayerProfile()
        assertEquals(0, start.credits)
        assertEquals(0, start.materials)
        assertTrue(start.unlockedWeapons.isEmpty())
        assertTrue(start.unlockedArmors.isEmpty())
        assertEquals(1, start.level)
        assertEquals(0, start.xp)

        // 0 + 248 = 248; 522 XP -> Level 2, 247/430
        val (afterRun1, lvl1) = start.grantRewards(xpEarned = 522, creditsEarned = 248)
        assertEquals(1, lvl1)
        assertEquals(248, afterRun1.credits)
        assertEquals(2, afterRun1.level)
        assertEquals(247, afterRun1.xp)
        assertEquals(430, afterRun1.xpNeededForNext())

        // Earn and open free first boss case -> guaranteed compatible Assault weapon, then upgrade Lv.1 -> Lv.2 ($193)
        val withCase = afterRun1.grantCase(ZombieLootCase("case_test_1", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1))
        val (openedProfile, openRes) = assertNotNull(withCase.openCase("case_test_1", Random(7)))
        assertTrue(openRes.starterGuaranteed)
        val starterWeapon = (openRes.item as ZombieCaseDropItem.Weapon).weapon
        assertTrue(starterWeapon.isCompatibleWith(ZombieClass.ASSAULT))
        val equippedProfile = openedProfile.equipWeaponFirstAvailable(starterWeapon)
        val afterUpgrade = assertNotNull(equippedProfile.upgradeWeapon(starterWeapon))
        assertEquals(248 - starterWeapon.upgradeCost(1), afterUpgrade.credits)
        assertEquals(2, afterUpgrade.weaponLevel(starterWeapon))

        // +168 credits; +354 XP -> Level 3, 171/615
        val (afterRun2, lvl2) = afterUpgrade.grantRewards(xpEarned = 354, creditsEarned = 168)
        assertEquals(1, lvl2)
        assertEquals(afterUpgrade.credits + 168, afterRun2.credits)
        assertEquals(3, afterRun2.level)
        assertEquals(171, afterRun2.xp)
        assertEquals(615, afterRun2.xpNeededForNext())

        val persisted = afterRun2.copy(audioEnabled = false, autoAimEnabled = false, bestScore = 945, bestWave = 3, totalKills = 40)
        ZombieProfileStore.save(prefs, persisted)
        val reloaded = ZombieProfileStore.load(prefs)
        assertEquals(afterRun2.credits, reloaded.credits)
        assertEquals(3, reloaded.level)
        assertEquals(171, reloaded.xp)
        assertTrue(starterWeapon in reloaded.unlockedWeapons)
        assertEquals(starterWeapon, reloaded.equippedWeapons[0])
        assertEquals(945, reloaded.bestScore)
        assertEquals(3, reloaded.bestWave)
        assertEquals(40, reloaded.totalKills)
        assertFalse(reloaded.audioEnabled)
        assertFalse(reloaded.autoAimEnabled)
        assertEquals(945, prefs.getInt(KEY_ZOMBIE_BEST_SCORE, -1))
    }

    // ==================== P1: Прямая видимость, телеграфы боссов, дубли слотов и аудит карт ====================

    @Test
    fun p1LineOfSightSkipsWallBlockedEnemySavesAmmoAndCoversTurretAndManualBarrels() {
        // 1. MELTDOWN_LAB: близкий зомби за реактором (585..695, 375..485), второй видимый сверху
        val engine = ZombieShooterEngine(Random(51))
        engine.startNewRun(
            location = ZombieLocation.MELTDOWN_LAB,
            loadout = testLoadout(ZombieClass.ASSAULT, slot1 = ZombieWeaponDef.MIXMASTER_AR),
            seed = 51
        )
        clearInitialWaveSpawns(engine)
        engine.autoAimEnabled = true
        engine.localPlayer.x = 500f
        engine.localPlayer.y = 430f

        val behindReactor = engine.spawnDebugZombie(ZombieKind.BLOATER, 730f, 430f, hpOverride = 500f) // dist=230, blocked
        val visibleTop = engine.spawnDebugZombie(ZombieKind.BLOATER, 500f, 170f, hpOverride = 500f)    // dist=260, clear LOS

        assertFalse(engine.hasLineOfSight(500f, 430f, behindReactor.x, behindReactor.y, 3.6f, behindReactor.radius))
        assertTrue(engine.hasLineOfSight(500f, 430f, visibleTop.x, visibleTop.y, 3.6f, visibleTop.radius))

        val picked = engine.findBestAutoAimTarget(500f, 430f, 500f, 3.6f)
        assertEquals(visibleTop.id, picked?.id, "Auto-aim must choose visible enemy over closer wall-blocked enemy")

        // 2. Если доступных целей нет — автоогонь НЕ тратит магазин в стену!
        engine.zombies.remove(visibleTop)
        behindReactor.stunTimer = 5f // freeze behind reactor
        val magBefore = engine.ammoInMag(1)
        val resBefore = engine.ammoReserve(1)
        repeat(60) { engine.step(1f / 60f) }
        assertEquals(0, engine.localPlayer.shotsFired, "Auto-aim must not waste ammo into solid cover")
        assertEquals(0, engine.wallHitCount, "Wall hits should remain zero when only wall-blocked targets exist")
        assertEquals(magBefore, engine.ammoInMag(1))
        assertEquals(resBefore, engine.ammoReserve(1))

        // 3. Турель подчиняется тому же правилу видимости
        val heavyEngine = ZombieShooterEngine(Random(52))
        heavyEngine.startNewRun(
            location = ZombieLocation.MELTDOWN_LAB,
            loadout = testLoadout(ZombieClass.HEAVY, slot1 = ZombieWeaponDef.HOTSPOT_LMG),
            seed = 52
        )
        clearInitialWaveSpawns(heavyEngine)
        heavyEngine.autoAimEnabled = false
        heavyEngine.localPlayer.x = 500f
        heavyEngine.localPlayer.y = 430f
        assertTrue(heavyEngine.triggerSkillE())
        val blocked = heavyEngine.spawnDebugZombie(ZombieKind.BLOATER, 730f, 430f, hpOverride = 400f)
        blocked.stunTimer = 5f
        repeat(45) { heavyEngine.step(1f / 60f) }
        assertTrue(heavyEngine.bullets.isEmpty(), "Turret must not fire through solid reactor wall")
        val openTarget = heavyEngine.spawnDebugZombie(ZombieKind.BLOATER, 500f, 220f, hpOverride = 400f)
        openTarget.stunTimer = 5f
        repeat(30) { heavyEngine.step(1f / 60f) }
        assertTrue(openTarget.hp < 400f || heavyEngine.bullets.isNotEmpty(), "Turret must fire at unobstructed enemy")

        // 4. Ручной выстрел по взрывной бочке на Аванпосте не блокируется
        val barrelEngine = ZombieShooterEngine(Random(53))
        barrelEngine.startNewRun(
            location = ZombieLocation.OUTPOST_7,
            loadout = testLoadout(ZombieClass.ASSAULT, slot1 = ZombieWeaponDef.MIXMASTER_AR),
            seed = 53
        )
        clearInitialWaveSpawns(barrelEngine)
        val barrel = barrelEngine.barrels.first()
        barrelEngine.localPlayer.x = barrel.x - 110f
        barrelEngine.localPlayer.y = barrel.y
        barrelEngine.autoAimEnabled = false
        barrelEngine.pointerAiming = true
        barrelEngine.aimInputX = 1f
        barrelEngine.aimInputY = 0f
        barrelEngine.manualFiring = true
        repeat(40) { barrelEngine.step(1f / 60f) }
        assertFalse(barrel.intact, "Manual shot must still detonate barrels cleanly")

        // 5. Гистерезис на близких дистанциях не дёргает прицел при равных расстояниях
        val zA = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 500f, 300f, hpOverride = 200f) // d=130
        val zB = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 500f, 558f, hpOverride = 200f) // d=128
        val sticky = engine.findBestAutoAimTarget(500f, 430f, 460f, 3.6f, preferredTargetId = zA.id)
        assertEquals(zA.id, sticky?.id, "Hysteresis keeps locked target when competitor is nearly equidistant")
        assertNotNull(zB)
    }

    @Test
    fun p1AllThreeBossesTelegraphBeforeImpactAndTransitionPhasesOnWaves5_10_15() {
        assertEquals(ZombieBossType.REGURGITATOR, ZombieBossType.forWave(5))
        assertEquals(ZombieBossType.DEVASTATOR, ZombieBossType.forWave(10))
        assertEquals(ZombieBossType.WICKER_APEX, ZombieBossType.forWave(15))

        for (bossType in listOf(ZombieBossType.REGURGITATOR, ZombieBossType.DEVASTATOR, ZombieBossType.WICKER_APEX)) {
            val engine = ZombieShooterEngine(Random(61 + bossType.ordinal))
            engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 61L + bossType.ordinal)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            engine.localPlayer.invulnTimer = 30f
            engine.localPlayer.x = 640f
            engine.localPlayer.y = 430f

            val boss = engine.spawnDebugZombie(
                ZombieKind.RIOT_SHIELD,
                x = 400f,
                y = 430f,
                bossType = bossType,
                hpOverride = bossType.baseHp
            )
            boss.attackCooldown = 0.05f
            boss.secondaryCooldown = 0.05f

            var sawTelegraphBeforeAttack = false
            var sawAttackEffect = false
            var telegraphActiveAtCheck = false
            repeat(120) {
                engine.step(1f / 60f)
                if (boss.bossTelegraphTimer > 0f || boss.bossSecondaryTelegraphTimer > 0f) {
                    sawTelegraphBeforeAttack = true
                    telegraphActiveAtCheck = true
                }
                if (telegraphActiveAtCheck && (engine.enemyProjectiles.isNotEmpty() || boss.bossChargeTimer > 0f || engine.shockwaves.isNotEmpty())) {
                    sawAttackEffect = true
                }
            }
            assertTrue(sawTelegraphBeforeAttack, "$bossType must enter telegraph state before striking")
            assertTrue(sawAttackEffect, "$bossType must execute attack after telegraph expires")

            // Phase 2 transition
            boss.hp = boss.maxHp * (bossType.phase2Threshold - 0.05f)
            val evs = engine.step(1f / 60f)
            assertTrue(boss.bossPhase2, "$bossType must enter phase 2 below threshold")
            assertTrue(ZombieSoundEvent.BOSS_ROAR in evs, "$bossType phase 2 must trigger BOSS_ROAR")
        }
    }

    @Test
    fun p1EquipWeaponSlotSwapsWithoutDuplicatingReserveAndStatBreakdownMatchesEngine() {
        val prefs = newInMemoryPrefs()
        val profile = ZombiePlayerProfile(
            credits = 5000,
            selectedClass = ZombieClass.ASSAULT,
            unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.VALKYRIE_CARBINE, ZombieWeaponDef.MIXMASTER_AR),
            equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.VALKYRIE_CARBINE, null)
        )
        assertEquals(listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.VALKYRIE_CARBINE, null), profile.equippedWeapons)

        // Assigning VALKYRIE_CARBINE to slot 3 swaps with empty slot 2 — never duplicates in both slots!
        val movedToSlot3 = profile.equipWeaponSlot(2, ZombieWeaponDef.VALKYRIE_CARBINE)
        assertEquals(listOf(ZombieWeaponDef.HVM_001_PISTOL, null, ZombieWeaponDef.VALKYRIE_CARBINE), movedToSlot3.equippedWeapons)

        // With two rifles equipped, equipping slot 3's weapon into slot 2 cleanly swaps them
        val withTwo = movedToSlot3.equipWeaponSlot(1, ZombieWeaponDef.MIXMASTER_AR)
        assertEquals(listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.VALKYRIE_CARBINE), withTwo.equippedWeapons)
        val swapped = withTwo.equipWeaponSlot(1, ZombieWeaponDef.VALKYRIE_CARBINE)
        assertEquals(listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.VALKYRIE_CARBINE, ZombieWeaponDef.MIXMASTER_AR), swapped.equippedWeapons)

        // Legacy profile JSON with duplicate [PISTOL, MIXMASTER_AR, MIXMASTER_AR] auto-normalizes on load without losing weapon
        val dupJson = """
            {
              "credits": 500,
              "selectedClass": "ASSAULT",
              "unlockedWeapons": ["HVM_001_PISTOL", "MIXMASTER_AR"],
              "equippedWeapons": ["HVM_001_PISTOL", "MIXMASTER_AR", "MIXMASTER_AR"]
            }
        """.trimIndent()
        prefs.edit().putString("zombie_profile_v2", dupJson).commit()
        val healed = ZombieProfileStore.load(prefs)
        assertTrue(ZombieWeaponDef.MIXMASTER_AR in healed.unlockedWeapons)
        assertEquals(listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, null), healed.equippedWeapons)

        // Stat breakdown matches engine formulas exactly with strict survivability ordering ASSAULT < MEDIC < HEAVY
        val vestOwned = setOf(ZombieArmorDef.HVM_VEST)
        val vestEquipped = mapOf(ZombieArmorSlot.VEST to ZombieArmorDef.HVM_VEST)
        val assaultProfile = ZombiePlayerProfile(
            selectedClass = ZombieClass.ASSAULT,
            unlockedArmors = vestOwned,
            equippedArmor = vestEquipped,
            classSkillRanks = ZombieClass.entries.associateWith { if (it == ZombieClass.ASSAULT) listOf(0, 0, 1, 0) else listOf(0, 0, 0, 0) }
        )
        val assaultStats = assaultProfile.computeStatBreakdown(ZombieClass.ASSAULT)
        assertEquals(100, assaultStats.baseHp)
        assertEquals(15, assaultStats.armorHp)
        assertEquals(8, assaultStats.skillHp)
        assertEquals(123, assaultStats.totalHp)
        assertEquals(123, ZombieShooterEngine(Random(1)).apply { startNewRun(loadout = assaultProfile.toLoadout()) }.playerMaxHp)

        val heavyProfile = ZombiePlayerProfile(
            selectedClass = ZombieClass.HEAVY,
            unlockedArmors = vestOwned,
            equippedArmor = vestEquipped,
            classSkillRanks = ZombieClass.entries.associateWith { if (it == ZombieClass.HEAVY) listOf(1, 0, 0, 0) else listOf(0, 0, 0, 0) }
        )
        val heavyStats = heavyProfile.computeStatBreakdown(ZombieClass.HEAVY)
        assertEquals(175, heavyStats.baseHp)
        assertEquals(15, heavyStats.armorHp)
        assertEquals(10, heavyStats.skillHp)
        assertEquals(200, heavyStats.totalHp)
        assertEquals(200, ZombieShooterEngine(Random(1)).apply { startNewRun(loadout = heavyProfile.toLoadout()) }.playerMaxHp)

        val medicProfile = ZombiePlayerProfile(
            selectedClass = ZombieClass.MEDIC,
            unlockedArmors = vestOwned,
            equippedArmor = vestEquipped
        )
        val medicStats = medicProfile.computeStatBreakdown(ZombieClass.MEDIC)
        assertEquals(140, medicStats.totalHp)
        assertEquals(140, ZombieShooterEngine(Random(1)).apply { startNewRun(loadout = medicProfile.toLoadout()) }.playerMaxHp)
        assertTrue(assaultStats.effectiveHp < medicStats.effectiveHp && medicStats.effectiveHp < heavyStats.effectiveHp)

        // Locked / unaffordable upgrades spend 0 credits
        val poor = ZombiePlayerProfile(credits = 100, unlockedWeapons = setOf(ZombieWeaponDef.MIXMASTER_AR))
        assertNull(poor.upgradeWeapon(ZombieWeaponDef.MIXMASTER_AR))
        assertNull(poor.upgradeWeaponTier(ZombieWeaponDef.MIXMASTER_AR))
        assertEquals(100, poor.credits)
    }

    @Test
    fun p1AllFourMapsPassGeometryReachabilityAndSeededWave1To3BalanceAudit() {
        // 1. Geometry & reachability audit for all 4 locations
        for (loc in ZombieLocation.entries) {
            val layout = loc.layout()
            fun insideSolid(x: Float, y: Float, r: Float): Boolean = layout.obstacles.any { o ->
                val cx = x.coerceIn(o.x, o.x + o.w)
                val cy = y.coerceIn(o.y, o.y + o.h)
                hypot(x - cx, y - cy) < r - 0.5f
            }
            for ((px, py) in layout.playerSpawns) {
                assertFalse(insideSolid(px, py, ZombieShooterEngine.PLAYER_RADIUS), "$loc player spawn ($px,$py) inside obstacle")
            }
            for (pad in layout.pads) {
                assertFalse(insideSolid(pad.x, pad.y, ZombieShooterEngine.PLAYER_RADIUS), "$loc pad ${pad.id} unreachable inside obstacle")
            }
            for (b in layout.barrels) {
                assertFalse(insideSolid(b.x, b.y, 14f), "$loc barrel ${b.id} inside obstacle")
            }
        }
        // Specific map features: Outpost barrels, Omega vents, Subway train passage width, Helipad 2 turrets
        assertEquals(5, ZombieLocation.OUTPOST_7.layout().barrels.size)
        assertEquals(3, ZombieLocation.MELTDOWN_LAB.layout().vents.size)
        val subwayObs = ZombieLocation.VACCINE_SUBWAY.layout().obstacles
        val topTrainBottom = subwayObs.first { it.id == 1 }.let { it.y + it.h } // 289
        val botTrainTop = subwayObs.first { it.id == 3 }.y // 575
        assertTrue(botTrainTop - topTrainBottom >= ZombieShooterEngine.PLAYER_RADIUS * 6f, "Subway central aisle wide enough")
        val leftTrainRight = subwayObs.first { it.id == 1 }.let { it.x + it.w } // 460
        val boothLeft = subwayObs.first { it.id == 5 }.x // 590
        assertTrue(boothLeft - leftTrainRight >= ZombieShooterEngine.PLAYER_RADIUS * 4f, "Subway gap between train and booth passable")
        assertEquals(2, ZombieLocation.ONSLAUGHT_HELIPAD.layout().pads.count { it.kind == ZombiePadKind.TURRET_PAD })

        // 2. Deterministic seeded simulation across class × map × difficulty (kiting auto-aim vs stationary control)
        val report = StringBuilder("BALANCE_AUDIT_SEED_1337:\n")
        for (loc in ZombieLocation.entries) {
            for (cls in ZombieClass.entries) {
                for (diff in ZombieDifficulty.entries) {
                    val engine = ZombieShooterEngine(Random(1337L))
                    val weapon = when (cls) {
                        ZombieClass.ASSAULT -> if (diff == ZombieDifficulty.NIGHTMARE) ZombieWeaponDef.MIXMASTER_AR else ZombieWeaponDef.VALKYRIE_CARBINE
                        ZombieClass.MEDIC -> if (diff == ZombieDifficulty.NIGHTMARE) ZombieWeaponDef.STRIPPER_SHOTGUN else ZombieWeaponDef.MP5_KRAKEN
                        ZombieClass.HEAVY -> if (diff == ZombieDifficulty.NIGHTMARE) ZombieWeaponDef.HEAVY_AUTOCANNON else ZombieWeaponDef.HOTSPOT_LMG
                    }
                    engine.startNewRun(
                        location = loc,
                        difficulty = diff,
                        loadout = testLoadout(cls = cls, slot1 = weapon),
                        seed = 1337L
                    )
                    engine.autoAimEnabled = true
                    var t = 0f
                    var sawWaveBreakCountdown = false
                    var skillsUsed = 0
                    val dt = 1f / 30f
                    while (t < 45f && engine.status == ZombieGameStatus.RUNNING && engine.wave < 4) {
                        // Simple orbital kiting around center + periodic Q/E/dash
                        val orbit = t * 1.15f
                        val targetX = 640f + kotlin.math.cos(orbit) * 190f
                        val targetY = 430f + kotlin.math.sin(orbit) * 130f
                        val dx = targetX - engine.playerX
                        val dy = targetY - engine.playerY
                        val dl = hypot(dx, dy).coerceAtLeast(1f)
                        engine.moveInputX = dx / dl
                        engine.moveInputY = dy / dl
                        if (engine.skillQCooldown <= 0f && engine.zombies.size >= 4) {
                            if (engine.triggerSkillQ()) skillsUsed++
                        }
                        if (engine.skillECooldown <= 0f && engine.zombies.size >= 5) {
                            if (engine.triggerSkillE()) skillsUsed++
                        }
                        engine.step(dt)
                        if (engine.waveBreakTimer in 0.1f..2.1f && engine.waveBannerText?.contains("ЧЕРЕЗ") == true) {
                            sawWaveBreakCountdown = true
                        }
                        // Verify no spawned zombie is embedded inside solid obstacle
                        for (z in engine.zombies) {
                            for (o in engine.mapLayout.obstacles) {
                                val cx = z.x.coerceIn(o.x, o.x + o.w)
                                val cy = z.y.coerceIn(o.y, o.y + o.h)
                                assertTrue(
                                    hypot(z.x - cx, z.y - cy) >= z.radius * 0.45f,
                                    "$loc zombie ${z.id} spawned/wedged inside obstacle ${o.id}"
                                )
                            }
                        }
                        t += dt
                    }
                    if (loc == ZombieLocation.OUTPOST_7 && cls == ZombieClass.ASSAULT && diff == ZombieDifficulty.NORMAL) {
                        assertTrue(engine.wave >= 2, "Assault on Outpost Normal must clear wave 1 cleanly")
                        assertTrue(sawWaveBreakCountdown, "Wave break must show countdown banner")
                    }
                    report.appendLine(
                        "${loc.name}/${cls.name}/${diff.name}/${weapon.shortTitle}: wave=${engine.wave} t=${"%.1f".format(t)}s kills=${engine.localPlayer.kills} hp=${engine.playerHp}/${engine.playerMaxHp} ammo=${engine.ammoInMag(engine.currentSlot)}/${engine.ammoReserve(engine.currentSlot)} wallHits=${engine.wallHitCount} skills=$skillsUsed cr=${engine.localPlayer.creditsEarned} status=${engine.status}"
                    )
                }
            }
        }
        // Stationary control comparison on Meltdown Lab with HOTSPOT_LMG (verifies LOS saves reserve ammo)
        val stationary = ZombieShooterEngine(Random(1337L))
        stationary.startNewRun(
            location = ZombieLocation.MELTDOWN_LAB,
            difficulty = ZombieDifficulty.HARD,
            loadout = testLoadout(ZombieClass.HEAVY, slot1 = ZombieWeaponDef.HOTSPOT_LMG),
            seed = 1337L
        )
        stationary.autoAimEnabled = true
        repeat(600) { if (stationary.status == ZombieGameStatus.RUNNING) stationary.step(1f / 30f) }
        assertTrue(
            stationary.wallHitCount <= (stationary.localPlayer.shotsFired * 0.25f).toInt() + 3,
            "LOS must keep MP5 wall hits low on Meltdown Lab: wallHits=${stationary.wallHitCount} / shots=${stationary.localPlayer.shotsFired}"
        )
        println(report.toString())
    }

    // ==================== 9. Анимации атак зомби и боссов (dt-фазы, промахи, сектора, 20-120 FPS) ====================

    @Test
    fun meleeShamblerAt20To120FpsAndLongFrameHitsOnceAfterWindupAndAlternatesSide() {
        for (fps in listOf(20, 30, 60, 120)) {
            val dt = 1f / fps
            val engine = ZombieShooterEngine(Random(301))
            engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 301L)
            clearInitialWaveSpawns(engine)
            engine.autoAimEnabled = false
            val startHp = engine.playerHp

            val z = engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 40f, engine.playerY, hpOverride = 500f)
            assertEquals(ZombieAttackPhase.IDLE, z.attackPhase)
            assertEquals(0, z.attackSide)

            // 1. Вход в замах — до конца замаха HP строго целы и нет PLAYER_HIT
            var elapsed = 0f
            var hitCount = 0
            while (elapsed < 0.25f) {
                val evs = engine.step(dt)
                assertEquals(startHp, engine.playerHp, "fps=$fps HP must stay intact during windup at t=$elapsed")
                assertFalse(ZombieSoundEvent.PLAYER_HIT in evs, "fps=$fps no PLAYER_HIT during windup")
                elapsed += dt
            }
            assertEquals(ZombieAttackPhase.WINDUP, z.attackPhase, "fps=$fps Shambler must be in WINDUP at t=$elapsed")
            assertEquals(1, z.attackCycleId)

            // 2. Проходим удар и восстановление — ровно одно списание за цикл 1
            var hpAfterHit1 = startHp
            while (elapsed < 0.78f) {
                val evs = engine.step(dt)
                if (ZombieSoundEvent.PLAYER_HIT in evs) hitCount++
                if (engine.playerHp < hpAfterHit1) hpAfterHit1 = engine.playerHp
                elapsed += dt
            }
            assertEquals(1, hitCount, "fps=$fps first swing must hit strictly once")
            assertTrue(hpAfterHit1 < startHp, "fps=$fps first swing must reduce HP")

            // 3. При продолжительном контакте второй удар начинается только после восстановления, со сменой стороны (0 -> 1)
            engine.localPlayer.invulnTimer = 0f
            var sawCycle2 = false
            var hit2Count = 0
            while (elapsed < 1.90f) {
                val evs = engine.step(dt)
                if (z.attackCycleId >= 2) {
                    sawCycle2 = true
                    assertEquals((z.attackCycleId - 1) % 2, z.attackSide, "fps=$fps Shambler must flip attackSide once per cycle (cycle=${z.attackCycleId})")
                }
                if (ZombieSoundEvent.PLAYER_HIT in evs) hit2Count++
                elapsed += dt
            }
            assertTrue(sawCycle2, "fps=$fps sustained contact must start cycle 2 after recovery")
            assertTrue(hit2Count >= 1, "fps=$fps second swing after fresh windup must land")
        }

        // Длинный кадр: пересечение всего окна STRIKE (100ms) за один шаг 0.20s не пропускает и не дублирует удар
        val longEngine = ZombieShooterEngine(Random(302))
        longEngine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 302L)
        clearInitialWaveSpawns(longEngine)
        longEngine.autoAimEnabled = false
        val startHp = longEngine.playerHp
        val z = longEngine.spawnDebugZombie(ZombieKind.SHAMBLER, longEngine.playerX + 40f, longEngine.playerY, hpOverride = 500f)
        longEngine.step(1f / 60f) // стартуем WINDUP
        z.attackTimer = 0.29f // 10ms до конца замаха
        val evs = ArrayList<ZombieSoundEvent>()
        longEngine.advanceZombieAttackStep(z, longEngine.localPlayer, cryoMul = 1f, dt = 0.20f, events = evs)
        assertEquals(1, evs.count { it == ZombieSoundEvent.PLAYER_HIT }, "Long frame crossing STRIKE must hit exactly once")
        assertTrue(longEngine.playerHp < startHp)
        assertEquals(ZombieAttackPhase.RECOVERY, z.attackPhase, "Long frame must land cleanly in RECOVERY")
        // Следующий шаг в RECOVERY не повторяет удар
        longEngine.localPlayer.invulnTimer = 0f
        val hpAfter = longEngine.playerHp
        longEngine.advanceZombieAttackStep(z, longEngine.localPlayer, cryoMul = 1f, dt = 0.15f, events = evs)
        assertEquals(hpAfter, longEngine.playerHp, "RECOVERY must never repeat damage")
    }

    @Test
    fun meleeMissesOnDodgeBehindOutOfRangeDashIFramesAndWallWithZeroEffects() {
        // 1. Выход из сектора за спину после фиксации направления (>55% замаха) -> промах без разворота на 180°
        val behindEngine = ZombieShooterEngine(Random(310))
        behindEngine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 310L)
        clearInitialWaveSpawns(behindEngine)
        behindEngine.autoAimEnabled = false
        val startHp = behindEngine.playerHp
        val zBehind = behindEngine.spawnDebugZombie(ZombieKind.SHAMBLER, behindEngine.playerX + 40f, behindEngine.playerY, hpOverride = 500f)
        repeat(12) { behindEngine.step(1f / 60f) } // 200ms > 55% of 300ms -> направление зафиксировано (-1, 0)
        assertEquals(ZombieAttackPhase.WINDUP, zBehind.attackPhase)
        // Игрок обходит зомби за спину
        behindEngine.localPlayer.x = zBehind.x + 34f
        val posBeforeStrike = behindEngine.playerX
        val missEvents = ArrayList<ZombieSoundEvent>()
        repeat(20) { missEvents.addAll(behindEngine.step(1f / 60f)) }
        assertEquals(startHp, behindEngine.playerHp, "Dodging behind locked swing must take 0 damage")
        assertFalse(ZombieSoundEvent.PLAYER_HIT in missEvents, "Miss must NOT emit PLAYER_HIT")
        assertEquals(0f, behindEngine.hurtFlash, 0.001f, "Miss must NOT trigger hurtFlash")
        assertEquals(posBeforeStrike, behindEngine.playerX, 4f, "Miss must NOT apply hit knockback")

        // 2. Уход из дистанции перед ударом -> промах + переход в восстановление
        val rangeEngine = ZombieShooterEngine(Random(311))
        rangeEngine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 311L)
        clearInitialWaveSpawns(rangeEngine)
        rangeEngine.autoAimEnabled = false
        val zRange = rangeEngine.spawnDebugZombie(ZombieKind.SHAMBLER, rangeEngine.playerX + 40f, rangeEngine.playerY, hpOverride = 500f)
        repeat(12) { rangeEngine.step(1f / 60f) }
        rangeEngine.localPlayer.x -= 40f // дистанция ~80px > hitReach (47.7px)
        val rangeEvents = ArrayList<ZombieSoundEvent>()
        repeat(15) { rangeEvents.addAll(rangeEngine.step(1f / 60f)) }
        assertEquals(rangeEngine.playerMaxHp, rangeEngine.playerHp)
        assertFalse(ZombieSoundEvent.PLAYER_HIT in rangeEvents)
        assertEquals(ZombieAttackPhase.RECOVERY, zRange.attackPhase, "Missed strike must enter RECOVERY")

        // 3. Рывок в момент удара (dash i-frames) -> 0 урона
        val dashEngine = ZombieShooterEngine(Random(312))
        dashEngine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 312L)
        clearInitialWaveSpawns(dashEngine)
        dashEngine.autoAimEnabled = false
        dashEngine.spawnDebugZombie(ZombieKind.SHAMBLER, dashEngine.playerX + 40f, dashEngine.playerY, hpOverride = 500f)
        repeat(16) { dashEngine.step(1f / 60f) } // 267ms, прямо перед контактом
        dashEngine.moveInputX = -1f
        assertTrue(dashEngine.triggerDash())
        val dashEvs = ArrayList<ZombieSoundEvent>()
        repeat(15) { dashEvs.addAll(dashEngine.step(1f / 60f)) }
        assertEquals(dashEngine.playerMaxHp, dashEngine.playerHp, "Timely dash must evade melee strike")
        assertFalse(ZombieSoundEvent.PLAYER_HIT in dashEvs)

        // 4. Стена между зомби и игроком блокирует удар вблизи
        val wallEngine = ZombieShooterEngine(Random(313))
        wallEngine.startNewRun(location = ZombieLocation.MELTDOWN_LAB, seed = 313L)
        clearInitialWaveSpawns(wallEngine)
        wallEngine.autoAimEnabled = false
        // Бетонная стена id=6 на Meltdown Lab: x=370..404, y=405..475 (ширина 34px)
        wallEngine.localPlayer.x = 352f
        wallEngine.localPlayer.y = 440f
        val zWall = wallEngine.spawnDebugZombie(ZombieKind.BLOATER, 424f, 440f, hpOverride = 500f) // центр 72px, но даже если принудительно нанести удар — стена между ними
        zWall.x = 418f; zWall.y = 440f
        zWall.attackKind = ZombieAttackKind.BLOATER_SLAM
        zWall.attackPhase = ZombieAttackPhase.STRIKE
        zWall.attackPhaseDuration = 0.14f
        zWall.attackTimer = 0.06f
        zWall.attackDirX = -1f; zWall.attackDirY = 0f
        val wallEvs = ArrayList<ZombieSoundEvent>()
        repeat(12) { wallEvs.addAll(wallEngine.step(1f / 60f)) }
        assertEquals(wallEngine.playerMaxHp, wallEngine.playerHp, "Wall obstacle must block melee strike")
        assertFalse(ZombieSoundEvent.PLAYER_HIT in wallEvs)
    }

    @Test
    fun meleeDeathStunCryoPauseShieldAndTwoPlayersSingleHitRules() {
        // 1. Смерть во время замаха отменяет урон
        val deathEng = ZombieShooterEngine(Random(320))
        deathEng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = testLoadout(ZombieClass.ASSAULT), seed = 320L)
        clearInitialWaveSpawns(deathEng)
        deathEng.autoAimEnabled = false
        val zDead = deathEng.spawnDebugZombie(ZombieKind.SHAMBLER, deathEng.playerX + 40f, deathEng.playerY, hpOverride = 10f)
        repeat(12) { deathEng.step(1f / 60f) }
        assertEquals(ZombieAttackPhase.WINDUP, zDead.attackPhase)
        // Добиваем зомби выстрелом до контакта
        deathEng.aimInputX = 1f; deathEng.aimInputY = 0f; deathEng.manualFiring = true
        repeat(15) { deathEng.step(1f / 60f) }
        assertTrue(zDead.dead)
        assertEquals(deathEng.playerMaxHp, deathEng.playerHp, "Killing zombie during windup must cancel damage")

        // 2. Пауза замораживает фазу и таймер, возобновление продолжает плавно; крио замедляет замах
        val pauseEng = ZombieShooterEngine(Random(321))
        pauseEng.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 321L)
        clearInitialWaveSpawns(pauseEng)
        pauseEng.autoAimEnabled = false
        val zPause = pauseEng.spawnDebugZombie(ZombieKind.SHAMBLER, pauseEng.playerX + 40f, pauseEng.playerY, hpOverride = 500f)
        repeat(6) { pauseEng.step(1f / 60f) }
        val phaseBeforePause = zPause.attackPhase
        val timerBeforePause = zPause.attackTimer
        pauseEng.pause()
        repeat(20) { pauseEng.step(0.05f) }
        assertEquals(phaseBeforePause, zPause.attackPhase, "Pause must freeze attackPhase")
        assertEquals(timerBeforePause, zPause.attackTimer, 0.0001f, "Pause must freeze attackTimer")
        pauseEng.togglePause()
        zPause.cryoTimer = 3.0f
        pauseEng.step(0.10f) // clamped 0.05f * cryoMul(0.45) = 0.0225f
        assertTrue(
            zPause.attackTimer - timerBeforePause < 0.03f,
            "Cryo must slow down attackTimer progression: delta=${zPause.attackTimer - timerBeforePause}"
        )

        // 3. Щит поглощает ближний удар без потери HP + 2 игрока рядом: один взмах бьёт максимум одного
        val twoEng = ZombieShooterEngine(Random(322))
        twoEng.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 322L,
            localLoadout = testLoadout(ZombieClass.ASSAULT),
            localName = "P1",
            localPeerId = "host",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "P2", testLoadout(ZombieClass.ASSAULT))),
            isCoop = true,
            authoritativeHost = true
        )
        clearInitialWaveSpawns(twoEng)
        twoEng.players.forEach { it.autoAimEnabled = false }
        val p1 = twoEng.players[0]
        val p2 = twoEng.players[1]
        p1.x = 600f; p1.y = 430f; p1.shield = 50; p1.hp = p1.maxHp
        p2.x = 604f; p2.y = 434f; p2.shield = 0; p2.hp = p2.maxHp
        val zSingle = twoEng.spawnDebugZombie(ZombieKind.SHAMBLER, 638f, 430f, hpOverride = 500f)
        repeat(30) {
            twoEng.step(1f / 60f)
            if (zSingle.attackPhase == ZombieAttackPhase.RECOVERY) return@repeat
        }
        val p1Hit = p1.shield < 50 || p1.hp < p1.maxHp
        val p2Hit = p2.hp < p2.maxHp
        assertTrue(p1Hit xor p2Hit, "Single melee swing must hit strictly ONE player (p1Hit=$p1Hit, p2Hit=$p2Hit)")
        if (p1Hit) {
            assertEquals(p1.maxHp, p1.hp, "Shield must absorb Shambler melee damage without HP loss")
            assertTrue(p1.shield < 50)
        }
    }

    @Test
    fun allSevenArchetypesThreeBossesSpecialsNoTripleHitAndCrowdEscapeWork() {
        // 1. Stalker pounce: 0.42s telegraph + 0.38s lunge -> максимум ОДНО попадание за бросок (без тройного урона)
        val stalkerEng = ZombieShooterEngine(Random(330))
        stalkerEng.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 330L)
        clearInitialWaveSpawns(stalkerEng)
        stalkerEng.autoAimEnabled = false
        val stalker = stalkerEng.spawnDebugZombie(ZombieKind.STALKER, stalkerEng.playerX + 140f, stalkerEng.playerY, hpOverride = 500f)
        stalker.attackCooldown = 0f
        var stalkerHits = 0
        var sawPounceWindup = false
        var sawPounceStrike = false
        repeat(75) {
            stalkerEng.localPlayer.invulnTimer = 0f // даже без i-frames бросок не должен бить дважды/трижды!
            val evs = stalkerEng.step(1f / 60f)
            if (stalker.attackKind == ZombieAttackKind.STALKER_POUNCE && stalker.attackPhase == ZombieAttackPhase.WINDUP) sawPounceWindup = true
            if (stalker.attackKind == ZombieAttackKind.STALKER_POUNCE && stalker.attackPhase == ZombieAttackPhase.STRIKE) sawPounceStrike = true
            if (ZombieSoundEvent.PLAYER_HIT in evs) stalkerHits++
        }
        assertTrue(sawPounceWindup && sawPounceStrike, "Stalker pounce must drive STALKER_POUNCE WINDUP -> STRIKE")
        assertTrue(stalkerHits <= 1, "Single Stalker pounce must NEVER deal double/triple damage: hits=$stalkerHits")

        // 2. Spitter: видимый замах перед плевком и выпуск снаряда ровно при переходе в STRIKE
        val spitEng = ZombieShooterEngine(Random(331))
        spitEng.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 331L)
        clearInitialWaveSpawns(spitEng)
        spitEng.autoAimEnabled = false
        val spitter = spitEng.spawnDebugZombie(ZombieKind.SPITTER, spitEng.playerX + 260f, spitEng.playerY, hpOverride = 500f)
        spitter.attackCooldown = 0f
        spitEng.step(1f / 60f)
        assertEquals(ZombieAttackKind.SPITTER_SPIT, spitter.attackKind)
        assertEquals(ZombieAttackPhase.WINDUP, spitter.attackPhase)
        assertEquals(0, spitEng.enemyProjectiles.size, "Spitter must not spawn acid before windup completes")
        repeat(24) { spitEng.step(1f / 60f) }
        assertTrue(spitEng.enemyProjectiles.isNotEmpty(), "Spitter must release acid projectile at STRIKE")

        // 3. Necro Spawner: приоритет призыв -> лечение -> ближний бой, без перекрытия
        val necroEng = ZombieShooterEngine(Random(332))
        necroEng.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 332L)
        clearInitialWaveSpawns(necroEng)
        necroEng.autoAimEnabled = false
        val necro = necroEng.spawnDebugZombie(ZombieKind.NECRO_SPAWNER, necroEng.playerX + 42f, necroEng.playerY, hpOverride = 500f)
        necro.secondaryCooldown = 0f
        necro.attackCooldown = 0f
        necroEng.step(1f / 60f)
        assertEquals(ZombieAttackKind.NECRO_CAST, necro.attackKind, "Necro summon cast must take priority cleanly without overlapping melee")
        assertEquals(1, necroEng.zombies.size, "Minions must not spawn before cast windup completes")
        repeat(28) { necroEng.step(1f / 60f) }
        assertTrue(necroEng.zombies.size >= 3, "Necro cast must summon minions right at STRIKE")

        // 4. Все 3 босса выполняют свой ближний замах/удар, не накладывая его на спецатаку
        val expectedBossKinds = mapOf(
            ZombieBossType.REGURGITATOR to ZombieAttackKind.BOSS_JAW_BITE,
            ZombieBossType.DEVASTATOR to ZombieAttackKind.BOSS_SHOULDER_RAM,
            ZombieBossType.WICKER_APEX to ZombieAttackKind.BOSS_REAPER_CLEAVE
        )
        for ((bossType, expectedKind) in expectedBossKinds) {
            val bEng = ZombieShooterEngine(Random(335 + bossType.ordinal))
            bEng.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 335L + bossType.ordinal)
            clearInitialWaveSpawns(bEng)
            bEng.autoAimEnabled = false
            val boss = bEng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, bEng.playerX + 52f, bEng.playerY, bossType = bossType)
            boss.attackCooldown = 5f
            boss.secondaryCooldown = 5f
            bEng.step(1f / 60f)
            assertEquals(expectedKind, boss.attackKind, "$bossType must use $expectedKind")
            assertEquals(ZombieAttackPhase.WINDUP, boss.attackPhase)
            assertEquals(bEng.playerMaxHp, bEng.playerHp, "$bossType must not damage before windup completes")
            repeat(42) { bEng.step(1f / 60f) }
            assertTrue(bEng.playerHp < bEng.playerMaxHp, "$bossType melee must land damage at STRIKE")
        }

        // 5. Окружение из 20 зомби не убивает мгновенно в первый кадр и даёт выйти рывком
        val crowdEng = ZombieShooterEngine(Random(340))
        crowdEng.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 340L)
        clearInitialWaveSpawns(crowdEng)
        crowdEng.autoAimEnabled = false
        repeat(20) { k ->
            val a = k * (Math.PI * 2.0 / 20.0)
            crowdEng.spawnDebugZombie(
                ZombieKind.SHAMBLER,
                crowdEng.playerX + (kotlin.math.cos(a) * 34.0).toFloat(),
                crowdEng.playerY + (kotlin.math.sin(a) * 34.0).toFloat(),
                hpOverride = 200f
            )
        }
        crowdEng.step(1f / 60f)
        assertEquals(crowdEng.playerMaxHp, crowdEng.playerHp, "20 surrounding zombies must NOT instakill on touch frame 1")
        val startX = crowdEng.playerX
        crowdEng.moveInputX = 1f; crowdEng.moveInputY = 0f
        assertTrue(crowdEng.triggerDash())
        repeat(12) { crowdEng.step(1f / 60f) }
        assertTrue(crowdEng.playerX - startX > 85f, "Player must be able to dash cleanly out of 20-zombie encirclement")
    }

    @Test
    fun cameraZoomProportionsMapEdgeVisibilityAndAimAccuracyAcrossAspectRatios() {
        // 1. Значения масштаба по умолчанию (~18% ближе), границы и сброс к 100%
        assertEquals(1.18f, ZOMBIE_CAMERA_ZOOM_DEFAULT, 0.001f)
        assertEquals(1.00f, ZOMBIE_CAMERA_ZOOM_BASE, 0.001f)
        val defaultEng = ZombieShooterEngine(Random(901))
        assertEquals(ZOMBIE_CAMERA_ZOOM_DEFAULT, defaultEng.cameraZoom, 0.001f)
        defaultEng.setCameraZoom(2.5f)
        assertEquals(ZOMBIE_CAMERA_ZOOM_MAX, defaultEng.cameraZoom, 0.001f)
        defaultEng.setCameraZoom(0.5f)
        assertEquals(ZOMBIE_CAMERA_ZOOM_MIN, defaultEng.cameraZoom, 0.001f)
        defaultEng.setCameraZoom(1.25f)
        assertEquals(1.25f, defaultEng.cameraZoom, 0.001f)
        defaultEng.resetCameraZoomToBase()
        assertEquals(1.00f, defaultEng.cameraZoom, 0.001f)

        // 2. Пропорции без растяжения (sx == sy), монотонный зум, обзор у 4 углов карты,
        //    точность прицела, выстрелов и броска гранат для 16:9, 16:10, 21:9, окна и телефона
        data class ViewportCase(val name: String, val w: Float, val h: Float, val compact: Boolean)
        val cases = listOf(
            ViewportCase("16:9_1920x1080", 1920f, 1080f, false),
            ViewportCase("16:9_1280x720", 1280f, 720f, false),
            ViewportCase("16:10_1440x900", 1440f, 900f, false),
            ViewportCase("16:10_1280x800", 1280f, 800f, false),
            ViewportCase("21:9_2560x1080", 2560f, 1080f, false),
            ViewportCase("21:9_3440x1440", 3440f, 1440f, false),
            ViewportCase("windowed_1167x754", 1167f, 754f, false),
            ViewportCase("mobile_360x520", 360f, 520f, true)
        )
        val zooms = listOf(1.00f, 1.18f, 1.35f)
        val corners = listOf(
            24f to 24f,
            (ZombieShooterEngine.WORLD_W - 24f) to 24f,
            24f to (ZombieShooterEngine.WORLD_H - 24f),
            (ZombieShooterEngine.WORLD_W - 24f) to (ZombieShooterEngine.WORLD_H - 24f)
        )

        for (vc in cases) {
            val widths = ArrayList<Float>(zooms.size)
            val heights = ArrayList<Float>(zooms.size)
            for (z in zooms) {
                val eng = ZombieShooterEngine(Random(902))
                eng.startNewRun(location = ZombieLocation.ONSLAUGHT_HELIPAD, loadout = testLoadout(ZombieClass.ASSAULT), seed = 902L)
                clearInitialWaveSpawns(eng)
                eng.autoAimEnabled = false
                eng.setCameraZoom(z)
                eng.setViewportSize(vc.w, vc.h, compactPhone = vc.compact)

                val cam = eng.cameraRect
                val sx = vc.w / cam.width
                val sy = vc.h / cam.height
                val stretchErr = abs(sx - sy) / maxOf(sx, sy)
                assertTrue(
                    stretchErr < 0.003f,
                    "${vc.name} @ zoom=$z must keep zero stretch: sx=$sx sy=$sy cam=$cam"
                )
                assertTrue(cam.width <= ZombieShooterEngine.WORLD_W + 0.01f)
                assertTrue(cam.height <= ZombieShooterEngine.WORLD_H + 0.01f)
                widths.add(cam.width)
                heights.add(cam.height)

                // Обзор у всех 4 краёв/углов карты и видимость ближайшей атаки
                for ((cx, cy) in corners) {
                    eng.localPlayer.x = cx
                    eng.localPlayer.y = cy
                    eng.setViewportSize(vc.w, vc.h, compactPhone = vc.compact)
                    val c = eng.cameraRect
                    assertTrue(c.left >= -0.01f && c.top >= -0.01f, "${vc.name} corner ($cx,$cy) left/top out of world: $c")
                    assertTrue(
                        c.right <= ZombieShooterEngine.WORLD_W + 0.01f && c.bottom <= ZombieShooterEngine.WORLD_H + 0.01f,
                        "${vc.name} corner ($cx,$cy) right/bottom out of world: $c"
                    )
                    assertTrue(
                        cx in (c.left + 8f)..(c.right - 8f) && cy in (c.top + 8f)..(c.bottom - 8f),
                        "${vc.name} player at ($cx,$cy) must stay inside clamped camera $c"
                    )
                    // Телеграф врага на расстоянии 140 ед. в сторону центра арены виден в кадре
                    val dirX = if (cx < ZombieShooterEngine.WORLD_W * 0.5f) 1f else -1f
                    val dirY = if (cy < ZombieShooterEngine.WORLD_H * 0.5f) 1f else -1f
                    val atkX = cx + dirX * 140f
                    val atkY = cy + dirY * 140f
                    assertTrue(
                        atkX in c.left..c.right && atkY in c.top..c.bottom,
                        "${vc.name} @ zoom=$z attack telegraph at ($atkX,$atkY) must be visible from corner ($cx,$cy): $c"
                    )
                }

                // Точность прицела, стрельбы и броска гранат на каждом масштабе (включая смещённую камеру у края)
                if (!vc.compact) {
                    eng.localPlayer.x = 180f
                    eng.localPlayer.y = 220f
                    eng.setViewportSize(vc.w, vc.h, compactPhone = false)
                    val c = eng.cameraRect
                    val targetX = 365f
                    val targetY = 305f
                    val normX = (targetX - c.left) / c.width
                    val normY = (targetY - c.top) / c.height
                    assertTrue(normX in 0.05f..0.95f && normY in 0.05f..0.95f)

                    val (wx, wy) = eng.screenToWorld(normX, normY)
                    assertEquals(targetX, wx, 0.05f, "${vc.name} @ zoom=$z screenToWorld X mismatch")
                    assertEquals(targetY, wy, 0.05f, "${vc.name} @ zoom=$z screenToWorld Y mismatch")

                    // Стрельба в цель строго под курсором
                    eng.zombies.clear()
                    val targetZ = eng.spawnDebugZombie(ZombieKind.BLOATER, targetX, targetY, hpOverride = 500f)
                    targetZ.stunTimer = 5f // неподвижная мишень для чистой проверки баллистики
                    eng.selectSlot(0) // пистолет (точная пуля)
                    eng.updateMouseAim(normX, normY, firing = true)
                    eng.step(1f / 60f)
                    eng.updateMouseAim(normX, normY, firing = false)
                    repeat(22) { eng.step(1f / 60f) }
                    assertTrue(
                        targetZ.hp < 500f,
                        "${vc.name} @ zoom=$z shot aimed at cursor ($normX,$normY) must hit target at ($targetX,$targetY), hp=${targetZ.hp}"
                    )

                    // Бросок крио-бомбы Медика (E) приземляется точно в мировую точку под курсором при любом зуме
                    val medEng = ZombieShooterEngine(Random(903))
                    medEng.startNewRun(location = ZombieLocation.ONSLAUGHT_HELIPAD, loadout = testLoadout(ZombieClass.MEDIC), seed = 903L)
                    clearInitialWaveSpawns(medEng)
                    medEng.autoAimEnabled = false
                    medEng.setCameraZoom(z)
                    medEng.localPlayer.x = 180f
                    medEng.localPlayer.y = 220f
                    medEng.setViewportSize(vc.w, vc.h, compactPhone = false)
                    val medZ = medEng.spawnDebugZombie(ZombieKind.BLOATER, targetX, targetY, hpOverride = 500f)
                    medZ.stunTimer = 5f
                    medEng.updateMouseAim(normX, normY, firing = false)
                    assertTrue(medEng.triggerSkillE(), "${vc.name} @ zoom=$z Medic triggerSkillE must succeed")
                    val field = medEng.activeFields.first { it.kind == ZombieShooterEngine.ActiveFieldKind.CRYO_ZONE }
                    assertTrue(
                        hypot(field.x - targetX, field.y - targetY) < 6f,
                        "${vc.name} @ zoom=$z cryo bomb landed at (${field.x},${field.y}), expected ($targetX,$targetY)"
                    )
                    assertTrue(medZ.cryoTimer > 1f, "${vc.name} @ zoom=$z cryo bomb must chill target under cursor")
                }
            }
            if (!vc.compact) {
                assertTrue(
                    widths[0] > widths[1] + 5f && widths[1] > widths[2] + 5f,
                    "${vc.name} zoom must monotonically narrow viewport width: $widths"
                )
                assertTrue(
                    heights[0] > heights[1] + 5f && heights[1] > heights[2] + 5f,
                    "${vc.name} zoom must monotonically narrow viewport height: $heights"
                )
            }
        }

        // 3. Сохранение и обратная совместимость cameraZoom в профиле (zombie_profile_v2)
        val prefs = newInMemoryPrefs()
        val legacyJson = """{"playerName":"Legacy","credits":350,"level":2}"""
        prefs.edit().putString("zombie_profile_v2", legacyJson).commit()
        val parsedLegacy = ZombieProfileStore.load(prefs)
        assertEquals(ZOMBIE_CAMERA_ZOOM_DEFAULT, parsedLegacy.cameraZoom, 0.001f)
        ZombieProfileStore.save(prefs, parsedLegacy.copy(cameraZoom = 1.00f))
        assertEquals(1.00f, ZombieProfileStore.load(prefs).cameraZoom, 0.001f)
        ZombieProfileStore.save(prefs, parsedLegacy.copy(cameraZoom = 1.30f))
        assertEquals(1.30f, ZombieProfileStore.load(prefs).cameraZoom, 0.001f)
    }

    @Test
    fun aimedGrenadePhysicsPreviewAndSkillEAtMatchDetonationAcrossObstacles() {
        val eng = ZombieShooterEngine(Random(2027))
        eng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = testLoadout(ZombieClass.MEDIC), seed = 2027L)
        clearInitialWaveSpawns(eng)
        eng.autoAimEnabled = false
        val p = eng.localPlayer
        p.x = 640f
        p.y = 430f
        // Правый стик целится влево — прицельный бросок крио-бомбы вправо НЕ должен сбивать правый стик
        p.aimInputX = -1f
        p.aimInputY = 0f

        val targetX = 835f
        val targetY = 390f
        assertTrue(eng.triggerSkillEAt(targetX, targetY))
        assertEquals(-1f, p.aimInputX, 0.001f, "Aimed skill E must not clobber right stick aimInputX")
        assertEquals(0f, p.aimInputY, 0.001f)
        val cryo = eng.activeFields.single { it.kind == ZombieShooterEngine.ActiveFieldKind.CRYO_ZONE }
        assertTrue(hypot(cryo.x - targetX, cryo.y - targetY) < 3f, "Cryo landed at (${cryo.x},${cryo.y}) vs ($targetX,$targetY)")

        // Проверка баллистики и отскока FragGrenade от бетона
        val (predX, predY) = eng.simulateGrenadeLanding(p.x, p.y, targetX, targetY)
        assertTrue(hypot(predX - targetX, predY - targetY) < 3f, "Open preview ($predX,$predY) vs ($targetX,$targetY)")
        p.x = 280f
        p.y = 300f
        val (wallPredX, wallPredY) = eng.simulateGrenadeLanding(p.x, p.y, 280f, 120f)
        assertTrue(wallPredY > 210f, "Concrete obstacle must reflect preview back: y=$wallPredY")
        assertTrue(wallPredX in 260f..300f)
    }

    @Test
    fun noCombatDamageNumberPopupsAcrossWeaponsCritsTurretsExplosionsDotWhileUsefulHintsRemain() {
        val damageNumberPattern = Regex("""^[+-]?\d+!?$""")
        fun assertNoDamagePopups(eng: ZombieShooterEngine, stage: String) {
            val bad = eng.popups.filter { p ->
                val t = p.text.trim()
                damageNumberPattern.matches(t)
            }
            assertTrue(bad.isEmpty(), "$stage must NOT spawn combat damage numbers, found: ${bad.map { it.text }}")
        }

        // 1. Все типы оружия + 100% крит (Штурмовик с высоким критом, плазма с горением DoT, ББ-пули)
        val loadout = ZombieLoadout(
            selectedClass = ZombieClass.ASSAULT,
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.SHOCKFIELD_PLASMA,
                ZombieWeaponDef.FROSTLINE_AMR
            ),
            weaponLevels = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to 5,
                ZombieWeaponDef.SHOCKFIELD_PLASMA to 5,
                ZombieWeaponDef.FROSTLINE_AMR to 5
            ),
            skillRanks = intArrayOf(5, 5, 5, 5)
        )
        val eng = ZombieShooterEngine(Random(9901))
        eng.startNewRun(location = ZombieLocation.OUTPOST_7, difficulty = ZombieDifficulty.NORMAL, loadout = loadout, seed = 9901L)
        clearInitialWaveSpawns(eng)
        eng.autoAimEnabled = false
        eng.localPlayer.x = 460f
        eng.localPlayer.y = 430f

        // Полезный поп-ап навыка Q остаётся
        assertTrue(eng.triggerSkillQ())
        assertTrue(eng.popups.any { it.text == "АДРЕНАЛИН!" }, "Useful skill popup must remain")
        assertNoDamagePopups(eng, "skillQ")

        // Стрельба из плазмы (обычные + криты + горение DoT)
        val z1 = eng.spawnDebugZombie(ZombieKind.BLOATER, 600f, 430f, hpOverride = 2500f)
        z1.stunTimer = 6f
        eng.selectSlot(1)
        eng.aimInputX = 1f; eng.aimInputY = 0f; eng.manualFiring = true
        repeat(45) {
            eng.step(1f / 60f)
            assertNoDamagePopups(eng, "plasma+crit+burn tick=$it")
        }
        assertTrue(z1.hp < 2500f && z1.burnTimer > 0f, "Plasma must deal damage and apply burn DoT")

        // Ракетница (взрывной урон)
        eng.selectSlot(2)
        repeat(25) {
            eng.step(1f / 60f)
            assertNoDamagePopups(eng, "rocket explosion tick=$it")
        }
        eng.manualFiring = false

        // Граната (E)
        eng.localPlayer.skillECooldown = 0f
        assertTrue(eng.triggerSkillEAt(600f, 430f))
        repeat(65) {
            eng.step(1f / 60f)
            assertNoDamagePopups(eng, "frag grenade tick=$it")
        }

        // Автотурель + ракетница (Тяжеловес) + урон по игроку + кислотная лужа + полезный "+HP" от Био-поля
        val heavyEng = ZombieShooterEngine(Random(9902))
        heavyEng.startNewRun(
            location = ZombieLocation.OUTPOST_7,
            loadout = testLoadout(ZombieClass.HEAVY, slot1 = ZombieWeaponDef.GIGAVOLT_LAUNCHER),
            seed = 9902L
        )
        clearInitialWaveSpawns(heavyEng)
        heavyEng.autoAimEnabled = false
        heavyEng.localPlayer.x = 500f; heavyEng.localPlayer.y = 430f
        assertTrue(heavyEng.triggerSkillQ())
        assertTrue(heavyEng.popups.any { it.text.contains("БАСТИОН") }, "Bastion hint must remain")
        assertTrue(heavyEng.triggerSkillE())
        val target = heavyEng.spawnDebugZombie(ZombieKind.BLOATER, 620f, 430f, hpOverride = 1200f)
        target.stunTimer = 4f
        repeat(45) {
            heavyEng.step(1f / 60f)
            assertNoDamagePopups(heavyEng, "turret tick=$it")
        }
        assertTrue(target.hp < 1200f, "Turret must damage zombie without numeric popups")

        // Кислотная лужа + ближний урон по игроку: HP снижаются, числовых попапов урона нет
        heavyEng.localPlayer.shield = 0
        heavyEng.localPlayer.invulnTimer = 0f
        val hpBeforeAcid = heavyEng.playerHp
        heavyEng.hazardPools.add(
            ZombieShooterEngine.HazardPoolEntity(ZombieShooterEngine.HazardPoolKind.ACID, heavyEng.playerX, heavyEng.playerY, 60f, 4f, 4f, 35f)
        )
        repeat(40) {
            heavyEng.step(1f / 60f)
            assertNoDamagePopups(heavyEng, "acid+incoming damage tick=$it")
        }
        assertTrue(heavyEng.playerHp < hpBeforeAcid, "Player must take acid damage without numeric popup")

        // Полезное лечение медиком (+HP) сохраняется
        val medEng = ZombieShooterEngine(Random(9903))
        medEng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = testLoadout(ZombieClass.MEDIC), seed = 9903L)
        clearInitialWaveSpawns(medEng)
        medEng.localPlayer.hp = 50
        assertTrue(medEng.triggerSkillQ())
        repeat(45) { medEng.step(1f / 60f) }
        assertTrue(medEng.popups.any { it.text.contains("HP") || it.text == "БИО-ПОЛЕ!" }, "Useful heal/skill hints must remain")
        assertNoDamagePopups(medEng, "medic heal")
    }
}
