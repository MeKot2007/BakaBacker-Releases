package com.myplayer.app

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZombieDeathFinaleTest {

    private fun createMemoryPrefs(): SharedPreferences {
        val map = LinkedHashMap<String, Any?>()
        lateinit var editor: SharedPreferences.Editor
        val pending = LinkedHashMap<String, Any?>()
        var clearAll = false
        val removeMarker = Any()
        editor = Proxy.newProxyInstance(
            SharedPreferences.Editor::class.java.classLoader,
            arrayOf(SharedPreferences.Editor::class.java)
        ) { _, method, args ->
            when (method.name) {
                "putString", "putInt", "putLong", "putFloat", "putBoolean", "putStringSet" -> {
                    val k = args?.getOrNull(0) as? String
                    if (k != null) pending[k] = args[1]
                    editor
                }
                "remove" -> {
                    val k = args?.getOrNull(0) as? String
                    if (k != null) pending[k] = removeMarker
                    editor
                }
                "clear" -> { clearAll = true; editor }
                "commit", "apply" -> {
                    if (clearAll) { map.clear(); clearAll = false }
                    for ((k, v) in pending) {
                        if (v === removeMarker) map.remove(k) else map[k] = v
                    }
                    pending.clear()
                    if (method.name == "commit") true else Unit
                }
                else -> editor
            }
        } as SharedPreferences.Editor

        return Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getAll" -> map.toMutableMap()
                "getString" -> (map[args?.getOrNull(0)] as? String) ?: args?.getOrNull(1)
                "getInt" -> (map[args?.getOrNull(0)] as? Int) ?: args?.getOrNull(1)
                "getLong" -> (map[args?.getOrNull(0)] as? Long) ?: args?.getOrNull(1)
                "getFloat" -> (map[args?.getOrNull(0)] as? Float) ?: args?.getOrNull(1)
                "getBoolean" -> (map[args?.getOrNull(0)] as? Boolean) ?: args?.getOrNull(1)
                "contains" -> map.containsKey(args?.getOrNull(0))
                "edit" -> editor
                else -> null
            }
        } as SharedPreferences
    }

    private fun killSoloPlayerByMelee(
        engine: ZombieShooterEngine,
        killer: ZombieShooterEngine.ZombieEntity,
        maxTicks: Int = 90
    ) {
        engine.localPlayer.emergencyReviveAvailable = false
        engine.localPlayer.shield = 0
        engine.localPlayer.hp = 1
        engine.localPlayer.invulnTimer = 0f
        killer.attackPhase = ZombieAttackPhase.IDLE
        killer.meleeCooldown = 0f
        repeat(maxTicks) {
            if (engine.status == ZombieGameStatus.GAME_OVER) return
            engine.step(1f / 60f)
        }
    }

    private fun isInsideObstacle(x: Float, y: Float, obstacles: List<ZombieMapObstacle>): Boolean =
        obstacles.any { o -> x > o.x + 1f && x < o.x + o.w - 1f && y > o.y + 1f && y < o.y + o.h - 1f }

    @Test
    fun finaleSelectsDualTugOfWarWithZeroJumpTearIkContinuityAndReversal() {
        val engine = ZombieShooterEngine(Random(2026))
        engine.startNewRun(
            location = ZombieLocation.ONSLAUGHT_HELIPAD,
            difficulty = ZombieDifficulty.NORMAL,
            loadout = ZombieLoadout(
                selectedClass = ZombieClass.ASSAULT,
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HVM_001_PISTOL)
            ),
            playerName = "Alpha",
            seed = 2026L
        )
        engine.autoAimEnabled = false
        engine.zombies.clear()
        engine.selectSlot(1)
        engine.localPlayer.x = 640f
        engine.localPlayer.y = 430f

        val killer = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 678f, 430f, hpOverride = 400f)
        val rival = engine.spawnDebugZombie(ZombieKind.RUNNER, 610f, 360f, hpOverride = 400f)

        killSoloPlayerByMelee(engine, killer)
        assertEquals(ZombieGameStatus.GAME_OVER, engine.status)
        val snap = assertNotNull(engine.lastDeathFinaleSnapshot, "Confirmed GAME_OVER must capture death finale snapshot")
        assertEquals(ZombieDeathCause.MELEE, snap.hero.cause)
        assertEquals(killer.id, snap.hero.killerZombieId)
        assertEquals(ZombieClass.ASSAULT, snap.hero.cls)
        assertEquals(ZombieWeaponDef.MIXMASTER_AR, snap.hero.weapon)

        val player = ZombieDeathFinalePlayer(snap, engine.mapLayout.obstacles)
        assertEquals(ZombieDeathFinaleMode.DUAL_TUG_OF_WAR, player.mode)
        assertEquals(killer.id, player.primaryA?.snap?.id, "Last melee attacker must be first grabber")
        assertEquals(rival.id, player.primaryB?.snap?.id, "Flank rival must be second contestant")
        assertTrue(player.winnerIndex in 0..1)
        val extra = player.firstTear - ZombieDeathFinalePlayer.DUAL_TEAR_TIME_SEC
        assertEquals(ZombieDeathFinalePlayer.DUAL_DURATION_SEC + extra, player.durationSec, 0.01f)

        // 1. До отрыва: рука часть тела героя, отдельного объекта нет (без дубля!)
        player.seekTo(player.firstTear - 0.002f)
        assertFalse(player.heroPose.armDetached)
        assertFalse(player.severedArm.active)
        val preTearX = player.heroPose.intactArmMidX
        val preTearY = player.heroPose.intactArmMidY
        val preTearAngle = player.heroPose.intactArmAngle

        // 2. В момент отрыва: единый объект появляется ТОЧНО в прежнем положении без скачка!
        player.seekTo(player.firstTear)
        assertTrue(player.heroPose.armDetached)
        assertTrue(player.severedArm.active)
        assertTrue(hypot(player.severedArm.x - preTearX, player.severedArm.y - preTearY) < 0.5f, "Zero jump on arm tear")
        assertTrue(abs(player.severedArm.angle - preTearAngle) < 0.05f, "Zero angle jump on arm tear")

        // 3. Проверка 2-звенной кинематики и смены преимущества в фазе перетягивания (1.35..2.92с)
        val a = checkNotNull(player.primaryA)
        val b = checkNotNull(player.primaryB)

        player.seekTo(extra + 1.78f) // A ведёт первый рывок
        assertTrue(a.holdingArm && b.holdingArm, "Both zombies must grip the arm during tug-of-war")
        val armXAtTug1 = player.severedArm.x
        val armYAtTug1 = player.severedArm.y
        val distA1 = hypot(a.leftArmIk.haX - player.severedArm.gripAX, a.leftArmIk.haY - player.severedArm.gripAY)
        val distB1 = hypot(b.leftArmIk.haX - player.severedArm.gripBX, b.leftArmIk.haY - player.severedArm.gripBY)
        assertTrue(distA1 < 5.0f, "Zombie A hand must stay locked to gripA: dist=$distA1")
        assertTrue(distB1 < 5.0f, "Zombie B hand must stay locked to gripB: dist=$distB1")
        // Проверка длин звеньев IK (без резинового растяжения!)
        val segA1 = hypot(a.leftArmIk.elX - a.leftArmIk.shX, a.leftArmIk.elY - a.leftArmIk.shY)
        val segA2 = hypot(a.leftArmIk.haX - a.leftArmIk.elX, a.leftArmIk.haY - a.leftArmIk.elY)
        assertTrue(abs(segA1 - a.snap.radius * 1.00f) < 0.8f, "Upper arm length preserved")
        assertTrue(abs(segA2 - a.snap.radius * 1.02f) < 0.8f, "Forearm length preserved")

        player.seekTo(extra + 2.55f) // B совершает встречный рывок — смена преимущества!
        val armShiftBetweenTugs = hypot(player.severedArm.x - armXAtTug1, player.severedArm.y - armYAtTug1)
        assertTrue(armShiftBetweenTugs > 22f, "Counter-yank must visibly pull arm across center: shift=$armShiftBetweenTugs")

        // 4. Срыв хвата (2.92с) -> ровно один победитель с рукой, проигравший отпустил хват
        player.seekTo(extra + 3.55f)
        val winner = if (player.winnerIndex == 0) a else b
        val loser = if (player.winnerIndex == 0) b else a
        assertTrue(winner.holdingArm, "Winner must hold the severed arm after snap")
        assertFalse(loser.holdingArm, "Loser must release grip after snap")
        assertTrue(winner.leftArmIk.active && winner.rightArmIk.active, "Winner holds arm with both hands while biting")

        // 4б. К концу сцены (4.05с) проигравший переключается с отшагивания на поедание основной тушки!
        player.seekTo(extra + 4.05f)
        assertTrue(winner.holdingArm, "Winner keeps cradling the severed arm")
        assertFalse(loser.holdingArm, "Loser is gnawing the main torso, not holding the arm")
        assertTrue(
            hypot(loser.x - player.heroPose.x, loser.y - player.heroPose.y) < 62f,
            "Loser should move onto the main torso to feast when few zombies are nearby"
        )
        assertTrue(loser.leftArmIk.active && loser.rightArmIk.active, "Loser hands must grip the main torso")

        // 5. Полное проигрывание без повтора звуков и без побочных эффектов для инвентаря
        val freshPlayer = ZombieDeathFinalePlayer(snap, engine.mapLayout.obstacles)
        val allCues = ArrayList<ZombieFinaleSoundCue>()
        while (!freshPlayer.isFinished) {
            allCues.addAll(freshPlayer.advance(1f / 60f))
        }
        assertEquals(1, allCues.count { it == ZombieFinaleSoundCue.WEAPON_DROP })
        assertEquals(1, allCues.count { it == ZombieFinaleSoundCue.ARM_TEAR })
        assertEquals(2, allCues.count { it == ZombieFinaleSoundCue.TUG_STRAIN })
        assertEquals(1, allCues.count { it == ZombieFinaleSoundCue.GRIP_SNAP })
        assertTrue(allCues.count { it == ZombieFinaleSoundCue.FEAST_BITE } >= 2)
        // Визуально упавшее оружие не меняет экипированный инвентарь
        assertEquals(ZombieWeaponDef.MIXMASTER_AR, engine.localPlayer.weaponAt(1))
    }

    @Test
    fun finaleHandlesZeroOneCrowdBossWallAndCornerWithoutClipping() {
        // 1. 0 врагов (смерть от кислоты вдали) -> короткое падение COLLAPSE_ONLY
        val acidEngine = ZombieShooterEngine(Random(11))
        acidEngine.startNewRun(
            location = ZombieLocation.MELTDOWN_LAB,
            difficulty = ZombieDifficulty.NORMAL,
            loadout = ZombieLoadout(
                selectedClass = ZombieClass.ASSAULT,
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, null, null)
            ),
            seed = 11L
        )
        acidEngine.autoAimEnabled = false
        acidEngine.zombies.clear()
        acidEngine.localPlayer.emergencyReviveAvailable = false
        acidEngine.localPlayer.shield = 0
        acidEngine.localPlayer.hp = 1
        acidEngine.hazardPools.add(
            ZombieShooterEngine.HazardPoolEntity(ZombieShooterEngine.HazardPoolKind.ACID, acidEngine.playerX, acidEngine.playerY, 60f, 5f, 5f, 40f)
        )
        repeat(180) { if (acidEngine.status != ZombieGameStatus.GAME_OVER) acidEngine.step(1f / 60f) }
        assertEquals(ZombieGameStatus.GAME_OVER, acidEngine.status)
        val acidSnap = assertNotNull(acidEngine.lastDeathFinaleSnapshot)
        val acidPlayer = ZombieDeathFinalePlayer(acidSnap, acidEngine.mapLayout.obstacles)
        assertEquals(ZombieDeathFinaleMode.COLLAPSE_ONLY, acidPlayer.mode)
        assertEquals(ZombieDeathFinalePlayer.COLLAPSE_ONLY_DURATION_SEC, acidPlayer.durationSec)
        acidPlayer.seekTo(1.2f)
        assertFalse(acidPlayer.severedArm.active)
        assertTrue(acidPlayer.heroPose.weaponDropped)

        // 2. 1 враг -> SOLO_FEAST без спора
        val soloEngine = ZombieShooterEngine(Random(12))
        soloEngine.startNewRun(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, seed = 12L)
        soloEngine.autoAimEnabled = false
        soloEngine.zombies.clear()
        soloEngine.localPlayer.x = 640f; soloEngine.localPlayer.y = 430f
        val lone = soloEngine.spawnDebugZombie(ZombieKind.BLOATER, 678f, 430f, hpOverride = 400f)
        killSoloPlayerByMelee(soloEngine, lone)
        val soloPlayer = ZombieDeathFinalePlayer(checkNotNull(soloEngine.lastDeathFinaleSnapshot), soloEngine.mapLayout.obstacles)
        assertEquals(ZombieDeathFinaleMode.SOLO_FEAST, soloPlayer.mode)
        assertNotNull(soloPlayer.primaryA)
        assertNull(soloPlayer.primaryB)
        soloPlayer.seekTo(soloPlayer.firstTear + .6f)
        assertTrue(soloPlayer.severedArm.active)
        assertTrue(soloPlayer.primaryA!!.holdingArm)

        // 3. Толпа из 12 врагов + Босс Разрушитель -> до 2 основных + 3 утаскивателя конечностей + до 3 поедателей тушки (до 8 всего)
        val crowdEngine = ZombieShooterEngine(Random(13))
        crowdEngine.startNewRun(ZombieLocation.ONSLAUGHT_HELIPAD, ZombieDifficulty.NORMAL, seed = 13L)
        crowdEngine.autoAimEnabled = false
        crowdEngine.zombies.clear()
        crowdEngine.localPlayer.x = 640f; crowdEngine.localPlayer.y = 430f
        val boss = crowdEngine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 692f, 430f, bossType = ZombieBossType.DEVASTATOR)
        boss.attackCooldown = 9f; boss.secondaryCooldown = 9f
        crowdEngine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 580f, 380f, hpOverride = 400f)
        repeat(10) { k ->
            val a = k * (2f * PI.toFloat() / 10f)
            crowdEngine.spawnDebugZombie(
                ZombieKind.entries[k % ZombieKind.entries.size],
                640f + cos(a) * (110f + (k % 3) * 28f),
                430f + sin(a) * (95f + (k % 2) * 24f),
                hpOverride = 300f
            )
        }
        killSoloPlayerByMelee(crowdEngine, boss, maxTicks = 120)
        val crowdSnap = assertNotNull(crowdEngine.lastDeathFinaleSnapshot)
        val crowdPlayer = ZombieDeathFinalePlayer(crowdSnap, crowdEngine.mapLayout.obstacles)
        assertEquals(ZombieDeathFinaleMode.DUAL_TUG_OF_WAR, crowdPlayer.mode)
        val activeLimbTakers = crowdPlayer.limbTakers.filterNotNull()
        assertEquals(3, activeLimbTakers.size, "All 3 extra limbs should have dedicated takers in a crowd")
        assertTrue(crowdPlayer.torsoFeeders.size in 1..3, "Main torso must also be eaten simultaneously: ${crowdPlayer.torsoFeeders.size}")
        assertTrue(crowdPlayer.participatingZombieIds.size in 6..8, "Crowd finale should engage 6..8 zombies: ${crowdPlayer.participatingZombieIds.size}")

        // Почти одновременный каскадный отрыв всех 4 конечностей + сочные брызги крови!
        var maxBloodDroplets = 0
        val crowdCues = ArrayList<ZombieFinaleSoundCue>()
        val freshCrowd = ZombieDeathFinalePlayer(crowdSnap, crowdEngine.mapLayout.obstacles)
        while (!freshCrowd.isFinished) {
            crowdCues.addAll(freshCrowd.advance(1f / 60f))
            val liveDrops = freshCrowd.droplets.count { it.active && it.life > 0f }
            if (liveDrops > maxBloodDroplets) maxBloodDroplets = liveDrops
        }
        assertEquals(4, crowdCues.count { it == ZombieFinaleSoundCue.ARM_TEAR }, "All 4 limb tears must fire ARM_TEAR once each")
        assertTrue(maxBloodDroplets >= 32, "Simultaneous 4-limb blood bursts must stay alive without overwriting: peak=$maxBloodDroplets")

        // Проверяем: к t=1.55с все 4 конечности оторваны с микро-разбросом, а к t=2.60с каждая утащена в сторону и грызётся в IK-лапах!
        crowdPlayer.seekTo(1.55f)
        assertTrue(crowdPlayer.severedArm.active)
        assertTrue(crowdPlayer.fragments.all { it.active && it.age > 0f }, "All 3 remaining limbs must detach near-simultaneously")
        assertTrue(
            abs(crowdPlayer.fragments[0].age - crowdPlayer.fragments[1].age) > 0.04f,
            "Limb tears should have organic micro-stagger rather than robotic identical timing"
        )

        crowdPlayer.seekTo(2.60f)
        for (i in crowdPlayer.fragments.indices) {
            val frag = crowdPlayer.fragments[i]
            val taker = checkNotNull(crowdPlayer.limbTakers[i])
            assertTrue(frag.active && taker.holdingArm, "Limb taker $i must keep holding limb (not drop it)")
            assertTrue(hypot(frag.dx, frag.dy) > 22f, "Limb $i must be dragged aside from body: d=${hypot(frag.dx, frag.dy)}")
            val handDist = hypot(taker.rightArmIk.haX - frag.x, taker.rightArmIk.haY - frag.y)
            assertTrue(handDist < frag.halfLen + 8f, "Limb taker $i hand must stay attached to dragged limb: dist=$handDist")
        }
        for (tf in crowdPlayer.torsoFeeders) {
            assertTrue(
                hypot(tf.x - crowdPlayer.heroPose.x, tf.y - crowdPlayer.heroPose.y) < 62f,
                "Torso feeder must stay crouched over the main torso"
            )
            if (tf.snap.kind == ZombieKind.RIOT_SHIELD) {
                assertTrue(tf.rightArmIk.active, "Riot shield torso feeder must grip torso with free hand")
            } else {
                assertTrue(tf.leftArmIk.active && tf.rightArmIk.active, "Torso feeder must grip the main torso with IK hands")
            }
        }
        // Ни один поедатель не перекрывает центр схватки за первую руку
        for (feeder in crowdPlayer.feeders) {
            val d = hypot(feeder.x - crowdPlayer.severedArm.x, feeder.y - crowdPlayer.severedArm.y)
            assertTrue(d >= feeder.snap.radius * 0.7f, "Feeder overlaps severed arm center: d=$d")
        }

        // 4. Угол карты + враг за стеной -> стена блокирует хват сквозь преграду, актёры остаются внутри границ и камеры
        val wallEngine = ZombieShooterEngine(Random(14))
        wallEngine.startNewRun(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, seed = 14L)
        wallEngine.autoAimEnabled = false
        wallEngine.zombies.clear()
        val solidWall = wallEngine.mapLayout.obstacles.first { it.blocksBullets }
        wallEngine.localPlayer.x = (solidWall.x - ZombieShooterEngine.PLAYER_RADIUS - 4f).coerceAtLeast(30f)
        wallEngine.localPlayer.y = solidWall.y + solidWall.h * 0.5f
        val openKiller = wallEngine.spawnDebugZombie(ZombieKind.SHAMBLER, wallEngine.playerX - 34f, wallEngine.playerY, hpOverride = 400f)
        val openRival = wallEngine.spawnDebugZombie(ZombieKind.RUNNER, wallEngine.playerX - 24f, wallEngine.playerY + 62f, hpOverride = 400f)
        val behindWall = wallEngine.spawnDebugZombie(ZombieKind.BLOATER, solidWall.x + solidWall.w + 26f, wallEngine.playerY, hpOverride = 400f)
        killSoloPlayerByMelee(wallEngine, openKiller)
        val wallSnap = assertNotNull(wallEngine.lastDeathFinaleSnapshot)
        val wallPlayer = ZombieDeathFinalePlayer(wallSnap, wallEngine.mapLayout.obstacles)
        assertFalse(behindWall.id in wallPlayer.participatingZombieIds, "Zombie behind solid wall must not participate")
        assertTrue(openKiller.id in wallPlayer.participatingZombieIds)
        assertTrue(openRival.id in wallPlayer.participatingZombieIds || wallPlayer.mode == ZombieDeathFinaleMode.SOLO_FEAST)
        for (step in 0..45) {
            wallPlayer.seekTo(step * 0.1f)
            assertFalse(isInsideObstacle(wallPlayer.heroPose.x, wallPlayer.heroPose.y, wallEngine.mapLayout.obstacles))
            wallPlayer.allActors.forEach { act ->
                assertFalse(isInsideObstacle(act.x, act.y, wallEngine.mapLayout.obstacles), "Actor clipped into wall at t=${step * 0.1f}")
                assertTrue(act.x in 4f..(ZombieShooterEngine.WORLD_W - 4f) && act.y in 4f..(ZombieShooterEngine.WORLD_H - 4f))
            }
            val cam = wallPlayer.cameraRect
            assertTrue(
                wallPlayer.heroPose.x in (cam.left - 8f)..(cam.right + 8f) &&
                    wallPlayer.heroPose.y in (cam.top - 8f)..(cam.bottom + 8f),
                "Hero must stay inside zoomed camera near wall"
            )
        }
    }

    @Test
    fun finaleTimingAndCuesStayConsistentAcross20_30_60_120FpsAndDroppedFrames() {
        val engine = ZombieShooterEngine(Random(77))
        engine.startNewRun(ZombieLocation.ONSLAUGHT_HELIPAD, ZombieDifficulty.NORMAL, seed = 77L)
        engine.autoAimEnabled = false
        engine.zombies.clear()
        engine.localPlayer.x = 640f; engine.localPlayer.y = 430f
        val k1 = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 678f, 430f, hpOverride = 400f)
        engine.spawnDebugZombie(ZombieKind.RUNNER, 600f, 365f, hpOverride = 400f)
        engine.spawnDebugZombie(ZombieKind.BLOATER, 575f, 470f, hpOverride = 400f)
        engine.spawnDebugZombie(ZombieKind.SPITTER, 695f, 488f, hpOverride = 400f)
        engine.spawnDebugZombie(ZombieKind.STALKER, 585f, 425f, hpOverride = 400f)
        engine.spawnDebugZombie(ZombieKind.SHAMBLER, 645f, 500f, hpOverride = 400f)
        killSoloPlayerByMelee(engine, k1)
        val snap = assertNotNull(engine.lastDeathFinaleSnapshot)

        val ref = ZombieDeathFinalePlayer(snap, engine.mapLayout.obstacles)
        val refCues = ArrayList<ZombieFinaleSoundCue>()
        while (!ref.isFinished) refCues.addAll(ref.advance(1f / 60f))

        for (fps in listOf(20, 30, 60, 120)) {
            val p = ZombieDeathFinalePlayer(snap, engine.mapLayout.obstacles)
            val cues = ArrayList<ZombieFinaleSoundCue>()
            val dt = 1f / fps
            var guard = 0
            while (!p.isFinished && guard++ < fps * 15) {
                cues.addAll(p.advance(dt))
            }
            assertTrue(p.isFinished, "Must finish at $fps FPS")
            assertEquals(refCues, cues, "One-shot cue sequence must match at $fps FPS")
            assertEquals(ref.severedArm.x, p.severedArm.x, 0.25f, "Final arm X must match at $fps FPS")
            assertEquals(ref.severedArm.y, p.severedArm.y, 0.25f, "Final arm Y must match at $fps FPS")
            assertEquals(ref.primaryA!!.x, p.primaryA!!.x, 0.25f)
            assertEquals(ref.primaryB!!.x, p.primaryB!!.x, 0.25f)
        }

        // Пропущенные кадры (скачки 0.14с..0.24с): ни один звук не дублируется, финал завершается корректно
        val laggy = ZombieDeathFinalePlayer(snap, engine.mapLayout.obstacles)
        val laggyCues = ArrayList<ZombieFinaleSoundCue>()
        val unevenDts = floatArrayOf(0.016f, 0.18f, 0.22f, 0.05f, 0.24f, 0.19f, 0.24f)
        var idx = 0
        while (!laggy.isFinished && idx < 110) {
            laggyCues.addAll(laggy.advance(unevenDts[idx % unevenDts.size]))
            idx++
        }
        assertTrue(laggy.isFinished)
        assertTrue(laggy.fragments.all { it.active && it.age >= 0f && hypot(it.dx, it.dy) > 20f })
        assertEquals(refCues, laggyCues, "Dropped frames must emit identical one-shot cues")
    }

    @Test
    fun finaleExcludedOnEmergencyReviveDownedAndAllyReviveAndTargetsLastFallenInCoop() {
        // 1. Автоподъём (emergencyReviveAvailable) НЕ создаёт снимок финала
        val solo = ZombieShooterEngine(Random(31))
        solo.startNewRun(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, seed = 31L)
        solo.autoAimEnabled = false
        solo.zombies.clear()
        solo.localPlayer.x = 640f; solo.localPlayer.y = 430f
        solo.localPlayer.hp = 1
        solo.localPlayer.shield = 0
        assertTrue(solo.localPlayer.emergencyReviveAvailable)
        val z = solo.spawnDebugZombie(ZombieKind.BLOATER, 676f, 430f, hpOverride = 400f)
        repeat(60) { if (solo.localPlayer.emergencyReviveAvailable) solo.step(1f / 60f) }
        assertFalse(solo.localPlayer.emergencyReviveAvailable)
        assertEquals(ZombieGameStatus.RUNNING, solo.status)
        assertNull(solo.lastDeathFinaleSnapshot, "Emergency revive must NOT trigger death finale")

        // 2. Кооп: один игрок downed -> спасение напарником -> никакого финала; при полном поражении фокус на последнем павшем!
        val coop = ZombieShooterEngine(Random(32))
        coop.configureMatch(
            location = ZombieLocation.ONSLAUGHT_HELIPAD,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 32L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "MedicAlly", ZombieLoadout(selectedClass = ZombieClass.MEDIC))),
            isCoop = true,
            authoritativeHost = true
        )
        coop.autoAimEnabled = false
        coop.zombies.clear()
        val p0 = coop.players[0]
        val p1 = coop.players[1]
        p0.x = 580f; p0.y = 430f; p0.hp = 1; p0.shield = 0
        p1.x = 640f; p1.y = 430f; p1.hp = 110; p1.shield = 0; p1.autoAimEnabled = false
        val zDown = coop.spawnDebugZombie(ZombieKind.SHAMBLER, 612f, 430f, hpOverride = 400f)
        repeat(60) { if (!p0.downed) coop.step(1f / 60f) }
        assertTrue(p0.downed)
        assertEquals(ZombieGameStatus.RUNNING, coop.status)
        assertNull(coop.lastDeathFinaleSnapshot, "Temporary downed state must NOT trigger death finale")

        // Напарник поднимает павшего -> по-прежнему никакого финала
        coop.zombies.clear()
        p1.x = p0.x + 28f; p1.y = p0.y
        repeat(240) { if (p0.downed) coop.step(1f / 60f) }
        assertFalse(p0.downed)
        assertNull(coop.lastDeathFinaleSnapshot, "Ally revive must NOT trigger death finale")

        // Теперь гибнет сначала p0, а последним падает p1 (Медик) -> снимок фиксирует последнего павшего p1!
        p0.alive = false; p0.downed = false; p0.hp = 0
        p1.x = 640f; p1.y = 430f; p1.hp = 1; p1.shield = 0; p1.invulnTimer = 0f
        val zFinal = coop.spawnDebugZombie(ZombieKind.SHAMBLER, 676f, 430f, hpOverride = 400f)
        coop.spawnDebugZombie(ZombieKind.RUNNER, 608f, 372f, hpOverride = 400f)
        val scoreBefore = coop.score
        repeat(60) { if (coop.status != ZombieGameStatus.GAME_OVER) coop.step(1f / 60f) }
        assertEquals(ZombieGameStatus.GAME_OVER, coop.status)
        val coopSnap = assertNotNull(coop.lastDeathFinaleSnapshot)
        assertEquals("g1", coopSnap.hero.peerId, "Co-op finale must focus on the last fallen operative")
        assertEquals(ZombieClass.MEDIC, coopSnap.hero.cls)
        assertEquals(zFinal.id, coopSnap.hero.killerZombieId)

        // Прокрутка финала не меняет симуляцию боя
        val finale = ZombieDeathFinalePlayer(coopSnap, coop.mapLayout.obstacles)
        val zombieCountBefore = coop.zombies.size
        while (!finale.isFinished) finale.advance(1f / 60f)
        assertEquals(scoreBefore, coop.score)
        assertEquals(zombieCountBefore, coop.zombies.size)
        assertEquals(ZombieGameStatus.GAME_OVER, coop.status)
    }

    @Test
    fun coopDuplicateMatchEndPacketDoesNotOverwriteSnapshotAndDisconnectLeavesItNull() {
        val guestSession = ZombieCoopSession()
        val guestEngine = ZombieShooterEngine(Random(90))
        guestEngine.configureMatch(
            location = ZombieLocation.ONSLAUGHT_HELIPAD,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 90L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.HEAVY),
            localName = "Guest",
            localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "Host", ZombieLoadout(selectedClass = ZombieClass.ASSAULT))),
            isCoop = true,
            authoritativeHost = false
        )
        guestEngine.zombies.clear()
        guestEngine.spawnDebugZombie(ZombieKind.SHAMBLER, guestEngine.playerX + 36f, guestEngine.playerY)
        guestEngine.spawnDebugZombie(ZombieKind.RUNNER, guestEngine.playerX - 42f, guestEngine.playerY - 38f)
        guestSession.setHostModeForTest(hostFlag = false, peerId = "g1")
        guestSession.bindEngine(guestEngine)

        val endPacket = ZombieWireCodec.encodeMatchEnd(
            ZombieMatchEnd(
                win = false,
                wave = 4,
                score = 1234,
                stats = listOf(
                    ZombiePlayerMatchStat("host", "Host", ZombieClass.ASSAULT, 12, 3, 120, 200),
                    ZombiePlayerMatchStat("g1", "Guest", ZombieClass.HEAVY, 10, 2, 100, 180)
                )
            )
        )
        // Первая доставка H_END
        guestSession.dispatchWireForTest("host", endPacket)
        guestSession.pollEvents()
        assertEquals(ZombieGameStatus.GAME_OVER, guestEngine.status)
        val snap1 = assertNotNull(guestEngine.lastDeathFinaleSnapshot)
        val runId1 = snap1.runId

        // Дубль пакета H_END не должен пересоздавать снимок или менять runId
        guestSession.dispatchWireForTest("host", endPacket)
        guestSession.pollEvents()
        assertEquals(snap1, guestEngine.lastDeathFinaleSnapshot)
        assertEquals(runId1, guestEngine.lastDeathFinaleSnapshot?.runId)

        // При новом запуске runId увеличивается и прошлый снимок очищается
        guestEngine.startNewRun(seed = 91L)
        assertNotEquals(runId1, guestEngine.currentRunId)
        assertNull(guestEngine.lastDeathFinaleSnapshot)
    }

    @Test
    fun profileStorePersistsDeathAnimationToggleWithLegacyDefaultTrue() {
        val prefs = createMemoryPrefs()
        val disabled = ZombiePlayerProfile(credits = 500, deathAnimationEnabled = false)
        ZombieProfileStore.save(prefs, disabled)
        val loaded = ZombieProfileStore.load(prefs)
        assertFalse(loaded.deathAnimationEnabled)
        assertEquals(500, loaded.credits)

        // Старый профиль без ключа deathAnimationEnabled по умолчанию включает сцену
        val legacyPrefs = createMemoryPrefs()
        legacyPrefs.edit().putString("zombie_profile_v2", """{"credits":420,"level":2}""").apply()
        val legacyLoaded = ZombieProfileStore.load(legacyPrefs)
        assertTrue(legacyLoaded.deathAnimationEnabled)
        assertEquals(420, legacyLoaded.credits)
    }
}
