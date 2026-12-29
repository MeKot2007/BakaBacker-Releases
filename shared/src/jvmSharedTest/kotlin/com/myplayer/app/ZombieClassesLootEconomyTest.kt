package com.myplayer.app

import android.content.SharedPreferences
import java.io.File
import java.lang.reflect.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Комплексная приёмка обновления классов, 5с ББ-пуль Штурмовика, пустого старта с кулаками,
 * личных кейсов с боссов, миграции v2->v3, ребаланса экономики (5/10/20 мин) и органических луж кислоты.
 */
class ZombieClassesLootEconomyTest {

    private fun newMemoryPrefs(): SharedPreferences {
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
                else -> null
            }
        } as SharedPreferences
    }

    // ==================== 1. Классы, выживаемость (EHP) и 8 категорий / 18 моделей оружия ====================

    @Test
    fun classesSurvivabilityOrderingAndUnifiedWeaponCompatibilityHoldEverywhere() {
        // 0. Точные отображаемые названия (Sniper / Medic / Tank) при сохранении внутренних ID, сохранений и протокола сети!
        assertEquals("ASSAULT", ZombieClass.ASSAULT.name)
        assertEquals("Sniper", ZombieClass.ASSAULT.title)
        assertEquals("MEDIC", ZombieClass.MEDIC.name)
        assertEquals("Medic", ZombieClass.MEDIC.title)
        assertEquals("HEAVY", ZombieClass.HEAVY.name)
        assertEquals("Tank", ZombieClass.HEAVY.title)
        assertEquals(ZombieClass.ASSAULT, ZombieClass.fromName("ASSAULT"))
        assertEquals(ZombieClass.MEDIC, ZombieClass.fromName("MEDIC"))
        assertEquals(ZombieClass.HEAVY, ZombieClass.fromName("HEAVY"))
        assertEquals(ZombieClass.ASSAULT, ZombieClass.fromName("Sniper"))
        assertEquals(ZombieClass.MEDIC, ZombieClass.fromName("Medic"))
        assertEquals(ZombieClass.HEAVY, ZombieClass.fromName("Tank"))
        val compatPrefs = newMemoryPrefs()
        for (cls in ZombieClass.entries) {
            ZombieProfileStore.save(compatPrefs, ZombiePlayerProfile(selectedClass = cls))
            val raw = compatPrefs.getString("zombie_profile_v2", "") ?: ""
            assertTrue(raw.contains("\"selectedClass\":\"${cls.name}\""), "Save JSON must keep internal enum ID ${cls.name}")
            assertEquals(cls, ZombieProfileStore.load(compatPrefs).selectedClass)
            val helloRaw = ZombieWireCodec.encodeHello(ZombieLobbyHello("p_${cls.ordinal}", "P", cls, 3))
            assertTrue(helloRaw.contains(cls.name), "Wire L_HELLO must keep internal enum ID ${cls.name}")
            assertEquals(cls, ZombieWireCodec.decodeHello(helloRaw)?.cls)
        }

        // 1. Строгий порядок выживаемости ASSAULT < MEDIC < HEAVY (голый, со стартовым жилетом, с эндгейм броней, с макс. навыками)
        val states = listOf(
            "naked" to ZombiePlayerProfile(),
            "starter_vest" to ZombiePlayerProfile(
                unlockedArmors = setOf(ZombieArmorDef.HVM_VEST),
                equippedArmor = mapOf(ZombieArmorSlot.VEST to ZombieArmorDef.HVM_VEST)
            ),
            "endgame_black_vest_lv10" to ZombiePlayerProfile(
                unlockedArmors = setOf(ZombieArmorDef.TITAN_PLATE),
                equippedArmor = mapOf(ZombieArmorSlot.VEST to ZombieArmorDef.TITAN_PLATE),
                armorLevels = mapOf(ZombieArmorDef.TITAN_PLATE to 10)
            ),
            "maxed_skills_and_vest" to ZombiePlayerProfile(
                unlockedArmors = setOf(ZombieArmorDef.RUBICON_RIG),
                equippedArmor = mapOf(ZombieArmorSlot.VEST to ZombieArmorDef.RUBICON_RIG),
                armorLevels = mapOf(ZombieArmorDef.RUBICON_RIG to 5),
                classSkillRanks = ZombieClass.entries.associateWith { listOf(5, 5, 5, 5) }
            )
        )
        for ((name, p) in states) {
            val a = p.computeStatBreakdown(ZombieClass.ASSAULT)
            val m = p.computeStatBreakdown(ZombieClass.MEDIC)
            val h = p.computeStatBreakdown(ZombieClass.HEAVY)
            println(
                "EHP_AUDIT[$name]: ASSAULT=${a.totalHp}HP/${a.totalArmorPct}%->EHP=${a.effectiveHp} | " +
                    "MEDIC=${m.totalHp}HP/${m.totalArmorPct}%->EHP=${m.effectiveHp} | " +
                    "HEAVY=${h.totalHp}HP/${h.totalArmorPct}%->EHP=${h.effectiveHp}"
            )
            assertTrue(a.totalArmorPct < m.totalArmorPct && m.totalArmorPct < h.totalArmorPct, "$name armor% must satisfy ASSAULT < MEDIC < HEAVY")
            assertTrue(a.effectiveHp < m.effectiveHp && m.effectiveHp < h.effectiveHp, "$name EHP must satisfy ASSAULT < MEDIC < HEAVY")
            // Проверка реального входящего урона в движке на одинаковом ударе зомби (20 базового урона -> ASSAULT получает больше всех, HEAVY меньше всех)
            fun hitStats(cls: ZombieClass): Pair<Int, Int> {
                val eng = ZombieShooterEngine(Random(7))
                eng.startNewRun(loadout = p.toLoadout(cls), seed = 7L)
                val lp = eng.localPlayer
                val dmgPerHit = (20f * (1f - lp.computeArmorResist(0f))).roundToInt().coerceAtLeast(1)
                val hits = (lp.maxHp + dmgPerHit - 1) / dmgPerHit
                return dmgPerHit to hits
            }
            val (aDmg, aHits) = hitStats(ZombieClass.ASSAULT)
            val (mDmg, mHits) = hitStats(ZombieClass.MEDIC)
            val (hDmg, hHits) = hitStats(ZombieClass.HEAVY)
            assertTrue(aDmg > mDmg && mDmg > hDmg, "$name dmg-per-hit must satisfy ASSAULT($aDmg) > MEDIC($mDmg) > HEAVY($hDmg)")
            assertTrue(aHits < mHits && mHits < hHits, "$name hits-to-kill must satisfy ASSAULT($aHits) < MEDIC($mHits) < HEAVY($hHits)")
        }

        // 2. Распределение всех 8 категорий и 18 реально разных моделей оружия по ролям
        assertEquals(8, ZombieWeaponCategory.entries.size)
        assertEquals(18, ZombieWeaponDef.entries.size)
        for (cat in ZombieWeaponCategory.entries) {
            assertTrue(ZombieWeaponDef.entries.any { it.category == cat }, "Category $cat must have models")
        }
        assertTrue(ZombieWeaponDef.forClass(ZombieClass.ASSAULT).size >= 6)
        assertTrue(ZombieWeaponDef.forClass(ZombieClass.MEDIC).size >= 5)
        assertTrue(ZombieWeaponDef.forClass(ZombieClass.HEAVY).size >= 5)
        // Проверяем уникальность всех названий и характеристик моделей
        assertEquals(18, ZombieWeaponDef.entries.map { it.title }.toSet().size)
        assertEquals(18, ZombieWeaponDef.entries.map { it.shortTitle }.toSet().size)

        // 3. Единое правило совместимости во всех слоях: профиль, смена класса, слоты, движок и проверка на хосте!
        var profile = ZombiePlayerProfile(
            selectedClass = ZombieClass.ASSAULT,
            unlockedWeapons = setOf(ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.STRIPPER_SHOTGUN, ZombieWeaponDef.HOTSPOT_LMG),
            equippedWeapons = listOf(ZombieWeaponDef.MIXMASTER_AR, null, null)
        )
        // Попытка поставить пулемёт или дробовик Штурмовику отвергается
        assertEquals(profile, profile.equipWeaponSlot(1, ZombieWeaponDef.HOTSPOT_LMG))
        assertEquals(profile, profile.equipWeaponSlot(1, ZombieWeaponDef.STRIPPER_SHOTGUN))

        // Смена класса на HEAVY сохраняет ВСЕ пушки в инвентаре, но автоматически подставляет пулемёт в активный слот
        profile = profile.selectClass(ZombieClass.HEAVY)
        assertEquals(setOf(ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.STRIPPER_SHOTGUN, ZombieWeaponDef.HOTSPOT_LMG), profile.unlockedWeapons)
        assertEquals(ZombieWeaponDef.HOTSPOT_LMG, profile.equippedWeapons[0])
        assertNull(profile.equippedWeapons[1])

        // Поддельный loadout с несовместимым оружием очищается движком и хостом!
        val tampered = ZombieLoadout(
            selectedClass = ZombieClass.MEDIC,
            equippedWeapons = listOf(ZombieWeaponDef.FROSTLINE_AMR, ZombieWeaponDef.ROTARY_MINIGUN, ZombieWeaponDef.STRIPPER_SHOTGUN)
        )
        val eng = ZombieShooterEngine(Random(11))
        eng.startNewRun(loadout = tampered, seed = 11L)
        assertNull(eng.localPlayer.weaponAt(0), "Assault sniper must be rejected on Medic")
        assertNull(eng.localPlayer.weaponAt(1), "Heavy minigun must be rejected on Medic")
        assertEquals(ZombieWeaponDef.STRIPPER_SHOTGUN, eng.localPlayer.weaponAt(2))
        assertEquals(2, eng.currentSlot, "Engine must auto-select valid compatible slot")

        // Проверка авторитарного хоста (ZombieLobbyPeer с несовместимой пушкой)
        val session = ZombieCoopSession("127.0.0.1:1")
        val tamperedPeer = ZombieLobbyPeer(
            peerId = "g_bad",
            name = "Tampered",
            cls = ZombieClass.ASSAULT,
            level = 5,
            weapon = ZombieWeaponDef.HOTSPOT_LMG,
            weapon2 = ZombieWeaponDef.STRIPPER_SHOTGUN,
            weapon3 = null
        )
        val hostBuild = ZombieLoadout(
            selectedClass = tamperedPeer.cls,
            equippedWeapons = listOf(tamperedPeer.weapon, tamperedPeer.weapon2, tamperedPeer.weapon3)
        ).normalizedForClass()
        assertTrue(hostBuild.equippedWeapons.all { it == null }, "Host normalization must strip incompatible peer weapons")
        session.disconnect()
    }

    // ==================== 2. Штурмовик E: бронебойные сквозные пули ровно на 5.0 секунд ====================

    @Test
    fun assaultApRoundsLastExactlyFiveSecondsIgnoreAllArmorPierceRowOnceAndStopAtWalls() {
        val loadout = ZombieLoadout(
            selectedClass = ZombieClass.ASSAULT,
            equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, null, null)
        )

        // A. Сравнение обычной пули vs ББ-пули против RIOT_SHIELD, ARMORED элиты и активного щита Разрушителя!
        fun measureSingleShotDamage(activateAp: Boolean, setupTarget: (ZombieShooterEngine) -> ZombieShooterEngine.ZombieEntity): Float {
            val eng = ZombieShooterEngine(Random(401))
            eng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = loadout, seed = 401L)
            eng.zombies.clear()
            eng.autoAimEnabled = false
            eng.localPlayer.x = 420f
            eng.localPlayer.y = 430f
            val target = setupTarget(eng)
            target.stunTimer = 5f
            val startHp = target.hp
            if (activateAp) {
                assertTrue(eng.triggerSkillE())
                assertEquals(5.0f, eng.apAmmoTimer, 0.001f)
            }
            eng.pointerAiming = true
            eng.aimInputX = 1f
            eng.aimInputY = 0f
            eng.manualFiring = true
            eng.step(1f / 60f)
            eng.manualFiring = false
            repeat(24) { eng.step(1f / 60f) }
            return startHp - target.hp
        }

        val riotNormal = measureSingleShotDamage(false) { eng ->
            eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 540f, 430f, hpOverride = 1000f).apply { angle = PI.toFloat() }
        }
        val riotAp = measureSingleShotDamage(true) { eng ->
            eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 540f, 430f, hpOverride = 1000f).apply { angle = PI.toFloat() }
        }
        assertTrue(riotAp > riotNormal * 2.0f, "AP round must ignore Riot Shield 60% frontal block: normal=$riotNormal ap=$riotAp")

        val armoredNormal = measureSingleShotDamage(false) { eng ->
            eng.spawnDebugZombie(ZombieKind.BLOATER, 540f, 430f, eliteMod = ZombieEliteMod.ARMORED, hpOverride = 1000f)
        }
        val armoredAp = measureSingleShotDamage(true) { eng ->
            eng.spawnDebugZombie(ZombieKind.BLOATER, 540f, 430f, eliteMod = ZombieEliteMod.ARMORED, hpOverride = 1000f)
        }
        assertTrue(armoredAp > armoredNormal * 1.35f, "AP round must ignore ARMORED elite 28% mitigation (1/0.72=1.39x): normal=$armoredNormal ap=$armoredAp")

        val bossShieldNormal = measureSingleShotDamage(false) { eng ->
            eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 540f, 430f, bossType = ZombieBossType.DEVASTATOR, hpOverride = 3000f).apply {
                angle = PI.toFloat()
                bossShieldTimer = 4.0f
                attackCooldown = 99f
                secondaryCooldown = 99f
            }
        }
        val bossShieldAp = measureSingleShotDamage(true) { eng ->
            eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 540f, 430f, bossType = ZombieBossType.DEVASTATOR, hpOverride = 3000f).apply {
                angle = PI.toFloat()
                bossShieldTimer = 4.0f
                attackCooldown = 99f
                secondaryCooldown = 99f
            }
        }
        assertTrue(bossShieldAp > bossShieldNormal * 1.48f, "AP round must ignore Devastator 35% active boss shield (1/0.65=1.54x): normal=$bossShieldNormal ap=$bossShieldAp")

        // B. Сквозное пробитие ряда из 5 врагов (каждый получает ровно 1 попадание) и остановка о твёрдую стену!
        val wallEng = ZombieShooterEngine(Random(402))
        wallEng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = loadout, seed = 402L)
        wallEng.zombies.clear()
        wallEng.barrels.clear()
        wallEng.autoAimEnabled = false
        // На OUTPOST_7 бетонная стена #2 стоит в x=930..1070, y=175..219 (blocksBullets=true); слева от неё чистый коридор!
        wallEng.localPlayer.x = 400f
        wallEng.localPlayer.y = 197f
        val rowTargets = (0 until 5).map { idx ->
            wallEng.spawnDebugZombie(ZombieKind.SHAMBLER, 480f + idx * 60f, 197f, hpOverride = 500f).apply {
                stunTimer = 6f
            }
        }
        val behindWall = wallEng.spawnDebugZombie(ZombieKind.SHAMBLER, 1120f, 197f, hpOverride = 500f).apply {
            stunTimer = 6f
        }
        assertTrue(wallEng.triggerSkillE())
        wallEng.pointerAiming = true
        wallEng.aimInputX = 1f
        wallEng.aimInputY = 0f
        wallEng.manualFiring = true
        wallEng.step(1f / 60f)
        wallEng.manualFiring = false
        assertEquals(1, wallEng.localPlayer.shotsFired, "Must fire strictly one bullet")
        assertTrue(wallEng.bullets.single().isArmorPiercing)
        repeat(45) { wallEng.step(1f / 60f) }

        for ((idx, z) in rowTargets.withIndex()) {
            val dealt = 500f - z.hp
            assertTrue(dealt > 20f && dealt < 120f, "Row zombie #$idx must be hit strictly ONCE by the single AP bullet, dealt=$dealt")
        }
        assertEquals(5, wallEng.localPlayer.shotsHit, "Single AP bullet must register exactly 5 unique hits (1 per target)")
        assertEquals(500f, behindWall.hp, 0.001f, "AP bullet must stop on solid reactor wall and NEVER hit zombie behind it")

        // C. Точная граница 5.0 секунд: выстрел на t=4.95с — ББ (даже если долетает при t=5.15с!), выстрел на t=5.02с — обычный!
        val boundEng = ZombieShooterEngine(Random(403))
        boundEng.startNewRun(location = ZombieLocation.OUTPOST_7, loadout = loadout, seed = 403L)
        boundEng.zombies.clear()
        boundEng.autoAimEnabled = false
        boundEng.localPlayer.x = 400f
        boundEng.localPlayer.y = 430f
        assertTrue(boundEng.triggerSkillE())
        // Шагаем ровно 4.95 с (99 шагов по 0.05с)
        repeat(99) { boundEng.step(0.05f) }
        assertTrue(boundEng.apAmmoTimer in 0.03f..0.07f, "At 4.95s AP timer must remain ~0.05s: ${boundEng.apAmmoTimer}")

        // Выстрел в t=4.95s -> пуля получает isArmorPiercing = true по моменту выстрела!
        val lateRiot = boundEng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 610f, 430f, hpOverride = 1000f).apply {
            angle = PI.toFloat()
            stunTimer = 4f
        }
        boundEng.pointerAiming = true
        boundEng.aimInputX = 1f; boundEng.aimInputY = 0f
        boundEng.manualFiring = true
        boundEng.step(0.02f) // t = 4.97s -> shot fires with AP=true!
        boundEng.manualFiring = false
        val shotAt495 = boundEng.bullets.single()
        assertTrue(shotAt495.isArmorPiercing, "Shot fired at 4.95s (<5.0s) must be armor-piercing")

        // Доходим до t = 5.20s — пока пуля летела, таймер истёк, но пуля всё равно пробивает щит!
        repeat(14) { boundEng.step(1f / 60f) }
        assertEquals(0f, boundEng.apAmmoTimer, 0.001f, "AP timer must expire at 5.0s")
        val lateApDmg = 1000f - lateRiot.hp
        assertTrue(lateApDmg > riotNormal * 1.9f, "AP bullet fired before 5.0s must keep AP on impact after 5.0s: dealt=$lateApDmg")

        // Теперь на t > 5.02s стреляем снова — пуля уже ОБЫЧНАЯ (isArmorPiercing == false)!
        boundEng.bullets.clear()
        boundEng.localPlayer.fireCooldown = 0f
        boundEng.manualFiring = true
        boundEng.step(1f / 60f)
        boundEng.manualFiring = false
        val postExpiryBullet = boundEng.bullets.single()
        assertFalse(postExpiryBullet.isArmorPiercing, "Shot fired after 5.0s boundary must NOT be armor-piercing")
    }

    // ==================== 3. Пустой старт, кулаки, слабый мини-босс волны 1 и гарант первого кейса ====================

    @Test
    fun earnedGearOrPendingCaseSkipsStarterAndResetPreservesPreferences() {
        val fresh = ZombiePlayerProfile(playerName = "Player", audioEnabled = false, autoAimEnabled = false)
        val pending = fresh.grantCases(listOf(ZombieLootCase("intro", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1)))
        val armed = fresh.copy(unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL), credits = 530, bestWave = 5)
        for (profile in listOf(pending, armed)) {
            val eng = ZombieShooterEngine(Random(2))
            eng.startNewRun(loadout = profile.toLoadout(), seed = 41L)
            assertFalse(eng.localPlayer.loadout.needsStarter)
            assertFalse(eng.waveBannerText.orEmpty().contains("ВОЖАК"))
            eng.localPlayer.invulnTimer = 30f
            repeat(800) { eng.step(1f / 60) }
            assertTrue(eng.zombies.none { it.bossType == ZombieBossType.SCAVENGER_BRUTE })
            val prefs = newMemoryPrefs()
            ZombieProfileStore.save(prefs, profile)
            ZombieProfileStore.save(prefs, profile.resetProgress())
            assertEquals(fresh, ZombieProfileStore.load(prefs))
        }
        assertTrue(fresh.toLoadout().needsStarter)
    }

    @Test fun dismantleEquippedWeaponAndPersonalStarterCase() {
        val w = ZombieWeaponDef.HVM_001_PISTOL
        val profile = ZombiePlayerProfile(unlockedWeapons = setOf(w), weaponLevels = mapOf(w to 4),
            equippedWeapons = listOf(null, w, null), weaponTiers = mapOf(w to ZombieItemTier.RED))
        val next = assertNotNull(profile.dismantleWeapon(w))
        assertEquals(35, next.materials)
        assertFalse(next.needsStarterCase())
        assertTrue(next.equippedWeapons.all { it == null })
        assertNull(next.dismantleWeapon(w))
        val prefs = newMemoryPrefs()
        ZombieProfileStore.save(prefs, next)
        assertEquals(next, ZombieProfileStore.load(prefs))
        for (player in listOf(profile, next, ZombiePlayerProfile())) {
            val eng = ZombieShooterEngine()
            eng.startNewRun(loadout = player.toLoadout())
            repeat(3) { eng.applyClientSnapshot(1, 2f, ZombieGameStatus.RUNNING, 75) {} }
            eng.applyClientSnapshot(2, 0f, ZombieGameStatus.RUNNING, 75) {}
            assertEquals(if (player.needsStarterCase()) 1 else 0, eng.earnedRunCases.size)
        }
    }

    @Test fun autoReviveOnlyOnNormalForSoloAndWaveClear() {
        for (difficulty in ZombieDifficulty.entries) {
            val normal = difficulty == ZombieDifficulty.NORMAL
            val e = ZombieShooterEngine()
            e.startNewRun(location = ZombieLocation.ONSLAUGHT_HELIPAD, difficulty = difficulty)
            assertEquals(normal, e.localPlayer.emergencyReviveAvailable)
            e.localPlayer.shield = 0
            e.localPlayer.hp = 1
            e.enemyProjectiles.add(ZombieShooterEngine.EnemyProjectileEntity(e.playerX, e.playerY,
                0f, 0f, 4f, 50, androidx.compose.ui.graphics.Color.Green, false))
            repeat(3) { e.step(.02f) }
            assertEquals(if (normal) ZombieGameStatus.RUNNING else ZombieGameStatus.GAME_OVER, e.status)
            assertFalse(e.localPlayer.emergencyReviveAvailable)
            e.configureMatch(ZombieLocation.ONSLAUGHT_HELIPAD,difficulty,31L,ZombieLoadout(),"Alpha","host",
                listOf(ZombieShooterEngine.RemotePlayerInit("guest","Guest",ZombieLoadout())))
            e.players[1].alive = false
            e.players[1].hp = 0
            repeat(550) {
                e.zombies.clear()
                e.step(.02f)
            }
            assertEquals(2, e.wave)
            assertEquals(normal, e.players[1].alive)
        }
    }

    @Test fun damageGraceMatchesDifficulty() {
        for ((difficulty, seconds) in ZombieDifficulty.entries.zip(listOf(.55f, .22f, .12f))) {
            val e = ZombieShooterEngine()
            e.startNewRun(location = ZombieLocation.ONSLAUGHT_HELIPAD, difficulty = difficulty)
            fun shoot() {
                e.enemyProjectiles.add(ZombieShooterEngine.EnemyProjectileEntity(e.playerX, e.playerY,
                    0f, 0f, 4f, 5, androidx.compose.ui.graphics.Color.Green, false))
                e.step(.01f)
                e.enemyProjectiles.clear()
            }
            e.localPlayer.shield = 0
            shoot()
            assertEquals(seconds, e.localPlayer.invulnTimer, .001f)
            val hp = e.playerHp
            shoot()
            assertEquals(hp, e.playerHp)
            repeat((seconds * 100).roundToInt()) { e.step(.01f) }
            shoot()
            assertTrue(e.playerHp < hp)

        }
    }

    @Test
    fun caseMagnetAndTimeoutNeverGrantTwice() {
        val e = ZombieShooterEngine()
        e.startNewRun()
        fun grant(id: String, x: Float) = e.recordBossCaseDrop(id, ZombieCaseTier.FIELD,
            ZombieBossType.SCAVENGER_BRUTE, 1, x, e.playerY, false)
        assertTrue(grant("near", e.playerX))
        assertTrue(grant("far", 25f))
        e.step(.02f)
        assertTrue(e.bossCaseDrops.first().pickupAge > 0f)
        assertTrue(e.bossCaseDrops.last().pickupAge < 0f)
        repeat(130) { e.tickClientPresentation(.02f) }
        assertTrue(e.bossCaseDrops.single().pickupAge > 0f)
        repeat(110) { e.tickClientPresentation(.02f) }
        assertTrue(e.bossCaseDrops.isEmpty())
        assertFalse(grant("near", e.playerX))
        assertEquals(2, e.earnedRunCases.size)
    }

    @Test
    fun emptyNewProfileFistCombatWave1ClearAndStarterWeaponGuaranteeAntiFarm() {
        // 1. Новый профиль абсолютно пустой (нет монет, брони, оружия, скрытого пистолета)
        val prefs = newMemoryPrefs()
        val fresh = ZombieProfileStore.load(prefs)
        assertEquals(0, fresh.credits)
        assertEquals(0, fresh.materials)
        assertTrue(fresh.unlockedWeapons.isEmpty())
        assertEquals(listOf(null, null, null), fresh.equippedWeapons)
        assertTrue(fresh.unlockedArmors.isEmpty())
        assertTrue(fresh.equippedArmor.isEmpty())
        assertTrue(fresh.cases.isEmpty())

        // Гость с пустым профилем не получает скрытый HVM_001_PISTOL!
        val guestHello = ZombieLobbyHello(
            peerId = "g_empty",
            name = "Newbie",
            cls = ZombieClass.ASSAULT,
            level = 1,
            weaponId = "",
            ready = true,
            weapon2Id = "",
            weapon3Id = "",
            armorIds = emptyList()
        )
        val encodedHello = ZombieWireCodec.encodeHello(guestHello)
        val decodedHello = assertNotNull(ZombieWireCodec.decodeHello(encodedHello))
        assertEquals("", decodedHello.weaponId)
        assertEquals("", decodedHello.weapon2Id)
        assertEquals("", decodedHello.weapon3Id)
        assertTrue(decodedHello.armorIds.isEmpty())

        // 2. Каждый из 3 классов БЕЗ вещей побеждает Громилу-падальщика волны 1 кулаками и получает Полевой кейс!
        for (cls in ZombieClass.entries) {
            val eng = ZombieShooterEngine(Random(501 + cls.ordinal))
            val nakedLoadout = fresh.selectClass(cls).toLoadout(cls)
            assertTrue(nakedLoadout.equippedWeapons.all { it == null })
            assertTrue(nakedLoadout.equippedArmor.isEmpty())
            eng.startNewRun(location = ZombieLocation.OUTPOST_7, difficulty = ZombieDifficulty.NORMAL, loadout = nakedLoadout, seed = 501L + cls.ordinal)
            assertTrue(eng.isUnarmed, "$cls must start unarmed with fists")
            assertNull(eng.currentWeapon)

            eng.autoAimEnabled = true
            var ticks = 0
            val dt = 1f / 60f
            while (eng.wave == 1 && eng.status == ZombieGameStatus.RUNNING && ticks++ < 60 * 55) {
                val target = eng.zombies.minByOrNull { hypot(it.x - eng.playerX, it.y - eng.playerY) }
                if (target != null) {
                    assertTrue(eng.zombies.none { it.isBoss || it.kind == ZombieKind.BLOATER })
                    val dx = target.x - eng.playerX
                    val dy = target.y - eng.playerY
                    val d = hypot(dx, dy).coerceAtLeast(1f)
                    // Если босс/враг в конце замаха — отскакиваем назад или рывком
                    if (target.attackPhase == ZombieAttackPhase.WINDUP && target.attackProgress > 0.55f && d < 75f) {
                        eng.moveInputX = -dx / d
                        eng.moveInputY = -dy / d
                        if (eng.dashCooldownTimer <= 0f) eng.triggerDash()
                    } else if (d > 48f) {
                        eng.moveInputX = dx / d
                        eng.moveInputY = dy / d
                    } else {
                        eng.moveInputX = -dy / d * 0.4f
                        eng.moveInputY = dx / d * 0.4f
                    }
                }
                if (eng.skillQCooldown <= 0f && eng.zombies.isNotEmpty()) eng.triggerSkillQ()
                if (eng.skillECooldown <= 0f && eng.zombies.isNotEmpty()) eng.triggerSkillE()
                eng.step(dt)
            }
            assertEquals(ZombieGameStatus.RUNNING, eng.status)
            assertEquals(2, eng.wave)
            assertEquals(ZombieCaseTier.FIELD, eng.earnedRunCases.single().tier)
            assertNull(eng.earnedRunCases.single().sourceBoss)
        }

        // 3. Первый кейс для класса без оружия гарантирует совместимую пушку; смена класса не ведёт в тупик; повторного фарма нет!
        var profile = fresh
        val case1 = ZombieLootCase("grant_w1_assault", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1)
        profile = profile.grantCase(case1)
        val (afterOpen1, res1) = assertNotNull(profile.openCase(case1.id, Random(42)))
        assertTrue(res1.starterGuaranteed, "First case for unarmed Assault must guarantee starter weapon")
        assertTrue(res1.item is ZombieCaseDropItem.Weapon)
        val assaultGun = (res1.item as ZombieCaseDropItem.Weapon).weapon
        assertTrue(assaultGun.isCompatibleWith(ZombieClass.ASSAULT))
        assertTrue(assaultGun in afterOpen1.unlockedWeapons)
        // Можно сразу надеть
        profile = afterOpen1.equipWeaponFirstAvailable(assaultGun)
        assertEquals(assaultGun, profile.equippedWeapons[0])

        // Попытка повторного фарма стартового гаранта на том же классе (даже если снять оружие) -> НЕ срабатывает второй раз!
        val unequippedAssault = profile.equipWeaponSlot(0, null).grantCase(
            ZombieLootCase("grant_w1_farm_try", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1)
        )
        val (_, farmRes) = assertNotNull(unequippedAssault.openCase("grant_w1_farm_try", Random(43)))
        assertFalse(farmRes.starterGuaranteed, "Starter guarantee must NOT be farmable twice on the same class")

        // Переключение на HEAVY (0 пушек Тяжеловеса) -> первый кейс для HEAVY гарантирует пулемёт/гранатомёт (без тупика!)
        profile = profile.selectClass(ZombieClass.HEAVY).grantCase(
            ZombieLootCase("grant_w1_heavy", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1)
        )
        val (afterHeavyOpen, heavyRes) = assertNotNull(profile.openCase("grant_w1_heavy", Random(44)))
        assertTrue(heavyRes.starterGuaranteed, "Switching to class with 0 weapons must get its one-time starter guarantee")
        val heavyGun = (heavyRes.item as ZombieCaseDropItem.Weapon).weapon
        assertTrue(heavyGun.isCompatibleWith(ZombieClass.HEAVY))
        assertTrue(assaultGun in afterHeavyOpen.unlockedWeapons && heavyGun in afterHeavyOpen.unlockedWeapons)
    }

    // ==================== 4. Личные кейсы в коопе, качество по боссам, дедупликация, разбор и миграция v2 ====================

    @Test
    fun personalBossCasesDedupDismantleTierScalingAndLegacyV2MigrationWorkSafely() {
        // 1. Рост редкости кейса и качества лута с силой босса
        assertEquals(ZombieCaseTier.FIELD, ZombieCaseTier.forBoss(ZombieBossType.SCAVENGER_BRUTE, 1, ZombieDifficulty.NORMAL))
        assertEquals(ZombieCaseTier.TACTICAL, ZombieCaseTier.forBoss(ZombieBossType.REGURGITATOR, 5, ZombieDifficulty.NORMAL))
        assertEquals(ZombieCaseTier.ASSAULT_VAULT, ZombieCaseTier.forBoss(ZombieBossType.DEVASTATOR, 10, ZombieDifficulty.NORMAL))
        assertEquals(ZombieCaseTier.OMEGA_CACHE, ZombieCaseTier.forBoss(ZombieBossType.WICKER_APEX, 15, ZombieDifficulty.NORMAL))

        val rng = Random(1001)
        val avgOrdByTier = ZombieCaseTier.entries.map { tier ->
            var sum = 0
            repeat(400) {
                val rolled = tier.rollItemTier(rng)
                assertTrue(rolled.ordinal >= tier.minItemTier.ordinal, "$tier rolled below minItemTier")
                sum += rolled.ordinal
            }
            sum / 400.0
        }
        assertTrue(avgOrdByTier[0] < avgOrdByTier[1] && avgOrdByTier[1] < avgOrdByTier[2] && avgOrdByTier[2] < avgOrdByTier[3], "Higher boss case tier must strictly improve loot quality: $avgOrdByTier")

        // 2. Защита от дублей начисления, двойного клика открытия, двойного разбора и перезапуска
        val prefs = newMemoryPrefs()
        var profile = ZombiePlayerProfile(
            selectedClass = ZombieClass.ASSAULT,
            unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL),
            weaponTiers = mapOf(ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD),
            starterGuaranteeClasses = setOf(ZombieClass.ASSAULT)
        )
        val lootCase = ZombieLootCase("case_777_w10_b42", ZombieCaseTier.ASSAULT_VAULT, ZombieBossType.DEVASTATOR, 10)
        profile = profile.grantCase(lootCase)
        // Повторное начисление того же grantId (дубль сети / переподключение) игнорируется!
        assertEquals(1, profile.grantCase(lootCase).cases.size)
        ZombieProfileStore.save(prefs, profile)
        val afterRestart = ZombieProfileStore.load(prefs)
        assertEquals(1, afterRestart.cases.size)
        assertEquals(1, afterRestart.grantCase(lootCase).cases.size, "Claimed grantId must survive restart and block duplicate grant")

        // Открытие + защита от двойного клика
        val (opened, res) = assertNotNull(afterRestart.openCase(lootCase.id, Random(5)))
        assertNull(opened.openCase(lootCase.id, Random(5)), "Second open click on same caseId must return null")
        assertTrue(opened.cases.isEmpty())

        // Разбор дубликата на материалы + защита от двойного клика
        val dupResult = ZombieCaseOpenResult(
            caseId = "case_dup_99",
            caseTier = ZombieCaseTier.TACTICAL,
            item = ZombieCaseDropItem.Weapon(ZombieWeaponDef.HVM_001_PISTOL, ZombieItemTier.RED),
            isNewUnlock = false,
            isTierUpgrade = false,
            previousTier = ZombieItemTier.RED,
            isDuplicate = true,
            isCompatibleWithSelectedClass = true,
            starterGuaranteed = false,
            dismantleMaterials = ZombieItemTier.RED.dismantleMaterials
        )
        val dismantledOnce = assertNotNull(opened.dismantleCaseDuplicate(dupResult))
        assertEquals(ZombieItemTier.RED.dismantleMaterials, dismantledOnce.materials)
        assertNull(dismantledOnce.dismantleCaseDuplicate(dupResult), "Double-click dismantle must NEVER grant materials twice")

        // 3. Миграция старого профиля v2: сохраняет ВСЕ монеты, уровни, тиры и даже несовместимые стволы в инвентаре!
        val legacyV2Json = """
            {
              "playerName": "Veteran",
              "credits": 1850,
              "xp": 210,
              "level": 9,
              "skillPoints": 4,
              "selectedClass": "ASSAULT",
              "selectedLocation": "MELTDOWN_LAB",
              "selectedDifficulty": "HARD",
              "unlockedWeapons": ["HVM_001_PISTOL", "MP5_KRAKEN", "MIXMASTER_AR", "HOTSPOT_LMG"],
              "weaponTiers": {"MIXMASTER_AR": "RED", "HOTSPOT_LMG": "BLACK"},
              "weaponLevels": {"MIXMASTER_AR": 5, "MP5_KRAKEN": 4, "HOTSPOT_LMG": 7},
              "equippedWeapons": ["HVM_001_PISTOL", "MP5_KRAKEN", "MIXMASTER_AR"],
              "unlockedArmors": ["HVM_HELMET", "HVM_VEST", "RUBICON_RIG"],
              "armorLevels": {"RUBICON_RIG": 4},
              "equippedArmor": {"HELMET": "HVM_HELMET", "VEST": "RUBICON_RIG"},
              "bestScore": 45000,
              "bestWave": 12,
              "totalKills": 640
            }
        """.trimIndent()
        val migPrefs = newMemoryPrefs()
        migPrefs.edit().putString("zombie_profile_v2", legacyV2Json).commit()
        val migrated = ZombieProfileStore.load(migPrefs)

        assertEquals(1850, migrated.credits, "Migration must preserve exact credits")
        assertEquals(9, migrated.level)
        assertEquals(4, migrated.skillPoints)
        assertEquals(
            setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HOTSPOT_LMG),
            migrated.unlockedWeapons,
            "Migration must keep ALL unlocked weapons in inventory, including incompatible ones"
        )
        assertEquals(ZombieItemTier.RED, migrated.weaponTier(ZombieWeaponDef.MIXMASTER_AR))
        assertEquals(5, migrated.weaponLevel(ZombieWeaponDef.MIXMASTER_AR))
        assertEquals(ZombieItemTier.BLACK, migrated.weaponTier(ZombieWeaponDef.HOTSPOT_LMG))
        assertEquals(7, migrated.weaponLevel(ZombieWeaponDef.HOTSPOT_LMG))
        assertEquals(4, migrated.weaponLevel(ZombieWeaponDef.MP5_KRAKEN))
        assertEquals(ZombieArmorDef.RUBICON_RIG, migrated.equippedArmor[ZombieArmorSlot.VEST])
        assertEquals(4, migrated.armorLevel(ZombieArmorDef.RUBICON_RIG))
        // На Штурмовике несовместимый MP5_KRAKEN не в активном слоте, зато при переключении на Медика он сразу доступен!
        assertFalse(ZombieWeaponDef.MP5_KRAKEN in migrated.equippedWeapons)
        assertTrue(ZombieWeaponDef.MIXMASTER_AR in migrated.equippedWeapons)
        val switchedToMedic = migrated.selectClass(ZombieClass.MEDIC)
        assertTrue(ZombieWeaponDef.MP5_KRAKEN in switchedToMedic.equippedWeapons)
        val switchedToHeavy = switchedToMedic.selectClass(ZombieClass.HEAVY)
        assertTrue(ZombieWeaponDef.HOTSPOT_LMG in switchedToHeavy.equippedWeapons)
    }

    @Test
    fun coopHostBossKillGrantsPersonalCaseToBothHostAndGuestAndSyncsGuestApRounds() {
        val serverScript = listOf(
            File("c:/Users/kotme/Downloads/baka_online_server/server.py"),
            File("../baka_online_server/server.py")
        ).firstOrNull { it.isFile } ?: return
        val pythonCmd = listOf("python", "python3").firstOrNull { cmd ->
            runCatching {
                val p = ProcessBuilder(cmd, "--version").redirectErrorStream(true).start()
                p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0
            }.getOrDefault(false)
        } ?: return
        val canBase64 = runCatching {
            !android.util.Base64.encodeToString(byteArrayOf(1), android.util.Base64.NO_WRAP).isNullOrEmpty()
        }.getOrDefault(false)
        if (!canBase64) return

        val port = ServerSocket(0).use { it.localPort }
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_coop_cases_ap_${System.nanoTime()}").apply { mkdirs() }
        val serverProc = ProcessBuilder(pythonCmd, serverScript.absolutePath).apply {
            redirectErrorStream(true)
            environment()["BAKA_HOST"] = "127.0.0.1"
            environment()["BAKA_PORT"] = port.toString()
            environment()["BAKA_DB_PATH"] = File(tmpDir, "db.sqlite").absolutePath
        }.start()

        val addr = "127.0.0.1:$port"
        val hostSession = ZombieCoopSession(addr)
        val guestSession = ZombieCoopSession(addr)
        fun await(timeoutMs: Long = 8000L, cond: () -> Boolean): Boolean {
            val end = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < end) {
                if (cond()) return true
                Thread.sleep(16)
            }
            return cond()
        }

        try {
            assertTrue(await { OnlineServerConfig.fetchPlayersByGame(addr, 400) != null })
            val hostProfile = ZombiePlayerProfile(
                playerName = "HostHeavy",
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, null, null)
            )
            val guestProfile = ZombiePlayerProfile(
                playerName = "GuestAssault",
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, null, null)
            )

            hostSession.setLocalProfile(hostProfile, ready = true)
            hostSession.connect("HostHeavy")
            hostSession.createRoom(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, maxPlayers = 2, isPublic = true)
            assertTrue(await { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val code = hostSession.roomCode

            guestSession.setLocalProfile(guestProfile, ready = true)
            guestSession.connect("GuestAssault")
            assertTrue(await { guestSession.phase == ZombieCoopPhase.BROWSING })
            guestSession.joinRoom(code)
            assertTrue(await { guestSession.phase == ZombieCoopPhase.IN_LOBBY })
            guestSession.setLocalProfile(guestProfile, ready = true)
            assertTrue(await {
                hostSession.lobbyPeers.size == 2 &&
                    guestSession.lobbyPeers.size == 2 &&
                    hostSession.lobbyPeers.any { it.peerId == guestSession.localPeerId && it.weapon == ZombieWeaponDef.HVM_001_PISTOL }
            })

            val hostEng = ZombieShooterEngine(Random(808))
            val guestEng = ZombieShooterEngine(Random(808))
            guestSession.bindEngine(guestEng)
            hostSession.startHostMatch(hostEng, hostProfile, seed = 808L)
            assertTrue(await {
                hostSession.stepCoop(hostEng, 1f / 60f)
                guestSession.stepCoop(guestEng, 1f / 60f)
                hostSession.phase == ZombieCoopPhase.IN_MATCH && guestSession.phase == ZombieCoopPhase.IN_MATCH && guestEng.players.size == 2
            })

            hostEng.zombies.clear()
            hostEng.barrels.clear()
            hostEng.autoAimEnabled = false
            guestEng.autoAimEnabled = false
            // Центр OUTPOST_7 (y=360..500) полностью свободен от мешков с песком (y=325..359 и y=505..539)
            hostEng.localPlayer.x = 450f; hostEng.localPlayer.y = 465f
            val hostGuest = hostEng.players.first { it.peerId == guestSession.localPeerId }
            hostGuest.x = 450f; hostGuest.y = 415f
            guestEng.localPlayer.x = 450f; guestEng.localPlayer.y = 415f

            // 1. Гость-Штурмовик нажимает E (5с ББ-пули) и стреляет сквозь Щитоносца в врага за ним!
            val riot = hostEng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 560f, 415f, hpOverride = 400f).apply {
                angle = PI.toFloat(); stunTimer = 6f
            }
            val behind = hostEng.spawnDebugZombie(ZombieKind.SHAMBLER, 620f, 415f, hpOverride = 400f).apply {
                stunTimer = 6f
            }
            guestSession.queueLocalDiscreteAction(skillE = true)
            guestEng.aimInputX = 1f; guestEng.aimInputY = 0f; guestEng.manualFiring = true
            var sawGuestApSynced = false
            assertTrue(await(timeoutMs = 4000L) {
                hostGuest.x = 450f; hostGuest.y = 415f
                guestEng.localPlayer.x = 450f; guestEng.localPlayer.y = 415f
                hostSession.stepCoop(hostEng, 1f / 60f)
                guestSession.stepCoop(guestEng, 1f / 60f)
                if (guestEng.localPlayer.apAmmoTimer > 2f) sawGuestApSynced = true
                sawGuestApSynced && riot.hp < 400f && behind.hp < 400f
            }, "Guest Assault AP shots must sync and pierce Riot Shield into zombie behind (ap=$sawGuestApSynced riot=${riot.hp} behind=${behind.hp})")
            guestEng.manualFiring = false

            // 2. ХОСТ в одиночку добивает босса (DEVASTATOR) -> ОБА игрока (и хост, и гость без последнего удара!) получают личный кейс с одним grantId!
            val boss = hostEng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 540f, 465f, bossType = ZombieBossType.DEVASTATOR, hpOverride = 20f).apply {
                stunTimer = 5f; attackCooldown = 99f; secondaryCooldown = 99f; bossShieldTimer = 0f
            }
            hostEng.aimInputX = 1f; hostEng.aimInputY = 0f; hostEng.manualFiring = true
            assertTrue(await(timeoutMs = 4000L) {
                hostSession.stepCoop(hostEng, 1f / 60f)
                guestSession.stepCoop(guestEng, 1f / 60f)
                hostEng.earnedRunCases.isNotEmpty() && guestEng.earnedRunCases.isNotEmpty()
            }, "Both host and guest must receive personal boss case regardless of last hit (host=${hostEng.earnedRunCases.size}, guest=${guestEng.earnedRunCases.size})")
            hostEng.manualFiring = false

            val hostCase = hostEng.earnedRunCases.single()
            val guestCase = guestEng.earnedRunCases.single()
            assertEquals(hostCase.id, guestCase.id, "Deterministic grantId must match across host and guest")
            assertEquals(ZombieCaseTier.ASSAULT_VAULT, guestCase.tier)
            assertEquals(ZombieBossType.DEVASTATOR, guestCase.sourceBoss)
            assertTrue(guestEng.bossCaseDrops.any { it.id == guestCase.id }, "Guest must display physical boss case beacon on arena")
        } finally {
            runCatching { guestSession.disconnect() }
            runCatching { hostSession.disconnect() }
            runCatching { serverProc.destroyForcibly() }
            runCatching { serverProc.waitFor(3, TimeUnit.SECONDS) }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    // ==================== 5. Аудит экономики ДО и ПОСЛЕ (5 / 10 / 20 мин, Соло и 2–4P Кооп) ====================

    @Test
    fun economyAuditBeforeVsAfterAcross5_10_20MinSoloAnd2To4PlayerCoop() {
        data class EconRow(
            val label: String,
            val wavesCleared: Int,
            val beforeTotal: Int,
            val afterTotal: Int,
            val fromKills: Int,
            val fromElites: Int,
            val fromBosses: Int,
            val fromCaches: Int,
            val fromStrongboxes: Int,
            val fromWaveBonus: Int,
            val affordableUpgrades: Int
        )

        val rows = ArrayList<EconRow>()
        val durationsMin = listOf(5, 10, 20)
        val playerCounts = listOf(1, 2, 3, 4)

        // Старые (ДО) константы из прошлой версии для прямого сравнения на том же потоке убийств/волн:
        val oldKillAvg = mapOf(
            ZombieKind.SHAMBLER to 8,
            ZombieKind.RUNNER to 10,
            ZombieKind.BLOATER to 18,
            ZombieKind.SPITTER to 14,
            ZombieKind.RIOT_SHIELD to 22,
            ZombieKind.STALKER to 20,
            ZombieKind.NECRO_SPAWNER to 30
        )
        val oldBossCredits = mapOf(
            ZombieBossType.SCAVENGER_BRUTE to 0,
            ZombieBossType.REGURGITATOR to 150,
            ZombieBossType.DEVASTATOR to 240,
            ZombieBossType.WICKER_APEX to 360
        )

        fun simulate(mins: Int, players: Int, diff: ZombieDifficulty, labelSuffix: String = ""): EconRow {
            val rng = Random(9000 + mins * 100 + players * 10 + diff.ordinal)
            // Средний темп: ~1 волна каждые 65 секунд (5м -> 4 волны, 10м -> 9 волн, 20м -> 18 волн)
            val waves = (mins * 60 / 65).coerceAtLeast(1)
            val mobCountMul = 1f + 0.55f * (players - 1)
            val coopOwnerShare = if (players == 1) 1.0f else 0.95f
            val coopAllyShare = if (players == 1) 0f else (0.65f / (players - 1)).coerceIn(0.22f, 0.50f)
            val oldAllyShare = if (players == 1) 0f else 0.65f
            val oldDiffMul = when (diff) {
                ZombieDifficulty.NORMAL -> 1.0f
                ZombieDifficulty.HARD -> 1.45f
                ZombieDifficulty.NIGHTMARE -> 2.10f
            }
            val pickupCollectChance = 0.75f / players // один предмет на полу подбирает ровно 1 из N игроков

            var oldTotal = 0
            var newKills = 0
            var newElites = 0
            var newBosses = 0
            var newCaches = 0
            var newStrongboxes = 0

            for (w in 1..waves) {
                val totalMobs = if (w == 1) {
                    (3 + players).coerceIn(4, 7)
                } else {
                    ((8 + w * 4 + (w / 3) * 2) * mobCountMul).roundToInt()
                }
                for (m in 0 until totalMobs) {
                    val kind = if (w == 1) ZombieKind.SHAMBLER else ZombieKind.entries[rng.nextInt(ZombieKind.entries.size)]
                    val isElite = w >= 3 && rng.nextFloat() < (0.06f + w * 0.014f).coerceAtMost(0.28f)
                    val isLocalKiller = (m % players == 0)

                    // ДО: старые baseCredits, ненормализованный share=0.65 всем, 100% сейф с элиты (+110), кэш (+45)
                    val oldBase = ((oldKillAvg[kind] ?: 10) * oldDiffMul * (if (isElite) 1.6f else 1f)).roundToInt()
                    oldTotal += if (isLocalKiller) oldBase else (oldBase * oldAllyShare).roundToInt()
                    if (isElite) {
                        if (rng.nextFloat() < pickupCollectChance) oldTotal += 110
                    } else if (rng.nextFloat() < 0.22f * 0.18f && rng.nextFloat() < pickupCollectChance) {
                        oldTotal += 45
                    }

                    // ПОСЛЕ: точные правила ZombieShooterEngine (baseCredits 2..6, нормализованный coop share, 22% сейф +30, 3.96% кэш +15)
                    val newBase = (kind.creditReward * diff.rewardMul * (if (isElite) 1.6f else 1f)).roundToInt()
                    val gained = if (isLocalKiller) (newBase * coopOwnerShare).roundToInt()
                    else (newBase * coopAllyShare).roundToInt()
                    if (isElite) {
                        newElites += gained
                        if (rng.nextFloat() < 0.22f && rng.nextFloat() < pickupCollectChance) newStrongboxes += 30
                    } else {
                        newKills += gained
                        if (rng.nextFloat() < 0.22f * 0.18f && rng.nextFloat() < pickupCollectChance) newCaches += 15
                    }
                }
                // Боссы строго на волнах 1 (мини-босс), 5, 10, 15, ...
                if (w == 1 || w % 5 == 0) {
                    val boss = ZombieBossType.forWave(w)
                    val oldB = ((oldBossCredits[boss] ?: 0) * oldDiffMul).roundToInt()
                    oldTotal += if (players == 1) oldB else (oldB * oldAllyShare).roundToInt()
                    val newB = (boss.creditReward * diff.rewardMul).roundToInt()
                    val bossShare = if (players == 1) 1.0f else coopAllyShare
                    newBosses += (newB * bossShare).roundToInt()
                }
            }
            oldTotal += waves * 15
            val newWaveBonus = waves * 12
            val afterTotal = newKills + newElites + newBosses + newCaches + newStrongboxes + newWaveBonus

            // Сколько апгрейдов предмета (Lv1->Lv2->...) помещается за матч:
            var budget = afterTotal
            var lv = 1
            var upgrades = 0
            while (lv < ZOMBIE_MAX_ITEM_LEVEL) {
                val cost = ZombieWeaponDef.MIXMASTER_AR.upgradeCost(lv)
                if (budget < cost) break
                budget -= cost
                lv++
                upgrades++
            }
            return EconRow(
                label = "${mins}m_${players}P$labelSuffix",
                wavesCleared = waves,
                beforeTotal = oldTotal,
                afterTotal = afterTotal,
                fromKills = newKills,
                fromElites = newElites,
                fromBosses = newBosses,
                fromCaches = newCaches,
                fromStrongboxes = newStrongboxes,
                fromWaveBonus = newWaveBonus,
                affordableUpgrades = upgrades
            )
        }

        for (mins in durationsMin) {
            for (players in playerCounts) {
                rows.add(simulate(mins, players, ZombieDifficulty.NORMAL))
            }
        }
        // Дополнительно фиксируем 20-минутный 4P кооп на HARD и NIGHTMARE (где ранее прилетало ~40к+ монет)
        val hard20m4p = simulate(20, 4, ZombieDifficulty.HARD, "_HARD")
        val nm20m4p = simulate(20, 4, ZombieDifficulty.NIGHTMARE, "_NM")
        rows.add(hard20m4p)
        rows.add(nm20m4p)

        println("ECONOMY_AUDIT_TABLE:")
        for (r in rows) {
            println(
                "  ${r.label} (W${r.wavesCleared}): BEFORE=\$${r.beforeTotal} -> AFTER=\$${r.afterTotal} " +
                    "[kills=${r.fromKills}, elites=${r.fromElites}, bosses=${r.fromBosses}, caches=${r.fromCaches}, boxes=${r.fromStrongboxes}, wave=${r.fromWaveBonus}] " +
                    "upgrades=${r.affordableUpgrades}"
            )
        }

        // Проверяем: ДО на 20m 4P (NORMAL/HARD/NM) доход взлетал до 25к..55к+, ПОСЛЕ — в спокойном коридоре!
        val coop20m4p = rows.first { it.label == "20m_4P" }
        val solo20m = rows.first { it.label == "20m_1P" }
        assertTrue(hard20m4p.beforeTotal > 32_000, "Pre-fix 20m 4P HARD reproduces ~40k inflation: ${hard20m4p.beforeTotal}")
        assertTrue(coop20m4p.afterTotal in 2_000..6_500, "Post-fix 20m 4P NORMAL must be balanced: ${coop20m4p.afterTotal}")
        assertTrue(hard20m4p.afterTotal in 3_000..8_500, "Post-fix 20m 4P HARD must be balanced: ${hard20m4p.afterTotal}")
        // Доход в 4P коопе держится в пределах ~0.75x..1.35x от соло (никакого x3..x5 кооп-перекоса!)
        val coopToSoloRatio = coop20m4p.afterTotal.toFloat() / solo20m.afterTotal.coerceAtLeast(1)
        assertTrue(coopToSoloRatio in 0.75f..1.35f, "4P coop income ratio vs solo must stay tight: $coopToSoloRatio")
        // 5-минутный забег даёт 1–2 улучшения, 10-минутный 3–5, 20-минутный 5–7 (на 1 из 7 слотов экипировки)
        val solo5m = rows.first { it.label == "5m_1P" }
        assertTrue(solo5m.affordableUpgrades in 1..3, "5m solo should fund 1-3 early upgrades: ${solo5m.affordableUpgrades}")
        assertTrue(solo20m.affordableUpgrades in 4..7, "20m solo should fund 4-7 upgrades: ${solo20m.affordableUpgrades}")
    }

    // ==================== 6. Органические лужи кислоты: точное совпадение хитбокса и визуала ====================

    @Test
    fun organicAcidPoolDamageBoundaryMatchesVisualContourAndFadesCleanly() {
        val x = 640f
        val y = 430f
        val radius = 58f
        val seed = ZombieShooterEngine.deterministicPoolSeed(x, y, radius)
        val pool = ZombieShooterEngine.HazardPoolEntity(
            kind = ZombieShooterEngine.HazardPoolKind.ACID,
            x = x,
            y = y,
            radius = radius,
            life = 4.0f,
            maxLife = 6.0f,
            dps = 18f,
            seed = seed
        )

        // 1. Детерминированный seed на хосте и госте совпадает без доп. сетевых полей
        assertEquals(seed, ZombieShooterEngine.deterministicPoolSeed(x, y, radius))

        // 2. Проверяем 36 углов по окружности: точка чуть внутри органического края (0.94*edgeR) ВНУТРИ,
        //    точка чуть снаружи (1.06*edgeR) СНАРУЖИ — доказывает точное совпадение хитбокса с неровной кромкой!
        val sizes = (0..360).map { ZombieShooterEngine.acidPoolVisualScale(it / 60f, pool.maxLife) }
        assertEquals(0f, sizes.first())
        assertEquals(0f, sizes.last())
        assertTrue(sizes.zipWithNext().all { (a,b) -> kotlin.math.abs(a-b) < .07f })
        val scale = ZombieShooterEngine.acidPoolVisualScale(pool.maxLife - pool.life, pool.maxLife)
        var minEdgeR = Float.MAX_VALUE
        var maxEdgeR = 0f
        for (k in 0 until 36) {
            val ang = k * (2f * PI.toFloat() / 36f)
            val edgeR = ZombieShooterEngine.acidPoolRadiusAt(radius, ang, seed) * scale
            minEdgeR = minOf(minEdgeR, edgeR)
            maxEdgeR = maxOf(maxEdgeR, edgeR)

            val inX = x + cos(ang) * (edgeR * 0.94f)
            val inY = y + sin(ang) * (edgeR * 0.94f)
            val outX = x + cos(ang) * (edgeR * 1.06f)
            val outY = y + sin(ang) * (edgeR * 1.06f)
            assertTrue(
                ZombieShooterEngine.isPointInsideHazardPool(inX, inY, pool),
                "Point inside organic rim at angle=$ang must take damage"
            )
            assertFalse(
                ZombieShooterEngine.isPointInsideHazardPool(outX, outY, pool),
                "Point outside organic rim at angle=$ang must NOT take damage"
            )
        }
        assertTrue(maxEdgeR - minEdgeR > radius * 0.18f, "Organic acid pool must have visible non-circular lobes: min=$minEdgeR max=$maxEdgeR")

        // 3. При затухании (life <= 0.08s) лужа перестаёт наносить урон
        pool.life = 0.05f
        assertFalse(ZombieShooterEngine.isPointInsideHazardPool(x, y, pool), "Fading acid pool must stop damaging")

        // 4. В бою урон тикает детерминированно раз в 0.45с (без случайных скачков от FPS)
        val eng = ZombieShooterEngine(Random(71))
        eng.startNewRun(location = ZombieLocation.MELTDOWN_LAB, seed = 71L)
        eng.zombies.clear()
        eng.autoAimEnabled = false
        eng.localPlayer.shield = 0
        val startHp = eng.playerHp
        eng.spawnAcidPool(eng.playerX, eng.playerY, 55f, 5.0f, 18f)
        repeat(60) { eng.step(1f / 60f) } // 1.0s -> ровно 2 тика по 0.45s
        assertTrue(eng.playerHp < startHp, "Standing inside organic acid pool must deal deterministic tick damage")
    }
}
