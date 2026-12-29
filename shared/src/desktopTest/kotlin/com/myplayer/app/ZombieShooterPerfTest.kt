package com.myplayer.app

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Профилировка шага симуляции зомби-шутера (толпа + босс + цикл перезапусков)
 * для ветки BakaBacker-Releases (без Compose Desktop UI test зависимостей).
 * Полный визуальный UI-аудит выполняется в BakaBacker-Desktop.
 */
class ZombieShooterPerfTest {

    @Test
    fun crowdAndBossSimulationStaysWellUnderSixteenMsBudget() {
        val engine = ZombieShooterEngine(Random(4242))
        val loadout = ZombieLoadout(
            selectedClass = ZombieClass.ASSAULT,
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            )
        )
        engine.startNewRun(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.HARD,
            loadout = loadout,
            playerName = "PerfTest",
            seed = 4242L
        )
        engine.selectSlot(1)
        engine.autoAimEnabled = true
        repeat(24) { i ->
            val kind = ZombieKind.entries[i % ZombieKind.entries.size]
            val ang = i * 0.26f
            engine.spawnDebugZombie(
                kind,
                engine.playerX + kotlin.math.cos(ang) * 190f,
                engine.playerY + kotlin.math.sin(ang) * 150f,
                hpOverride = 220f
            )
        }
        engine.spawnDebugZombie(
            ZombieKind.RIOT_SHIELD,
            engine.playerX + 240f,
            engine.playerY,
            bossType = ZombieBossType.DEVASTATOR
        )

        // Прогрев JIT
        repeat(40) { engine.step(1f / 60f) }

        val frameMs = DoubleArray(180)
        for (i in frameMs.indices) {
            if (i % 45 == 0) {
                engine.triggerSkillEAt(engine.playerX + 190f, engine.playerY + 20f)
            }
            val t0 = System.nanoTime()
            engine.step(1f / 60f)
            frameMs[i] = (System.nanoTime() - t0) / 1_000_000.0
        }
        frameMs.sort()
        val p50 = frameMs[frameMs.size / 2]
        val p95 = frameMs[(frameMs.size * 95) / 100]
        assertTrue(p50 < 4.0, "Median simulation step too slow: ${p50}ms")
        assertTrue(p95 < 10.0, "P95 simulation step too slow: ${p95}ms")
    }

    @Test
    fun repeatedRunResetsCleanlyWithoutAccumulatingEntities() {
        val engine = ZombieShooterEngine(Random(9001))
        val loadout = ZombieLoadout(selectedClass = ZombieClass.MEDIC)
        repeat(10) { run ->
            engine.startNewRun(
                location = ZombieLocation.entries[run % ZombieLocation.entries.size],
                difficulty = ZombieDifficulty.NORMAL,
                loadout = loadout,
                playerName = "Cycle$run",
                seed = 9001L + run
            )
            repeat(30) { engine.step(1f / 60f) }
        }
        assertEquals(ZombieGameStatus.RUNNING, engine.status)
        assertTrue(engine.bullets.size < 200)
        assertTrue(engine.grenades.size < 32)
    }
}
