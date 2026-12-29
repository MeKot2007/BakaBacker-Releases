package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class DinoGameEngineTest {

    @Test
    fun `jump transitions from ready to running, peaks in air, lands, and honors jump buffer`() {
        val engine = DinoGameEngine(Random(101))
        assertEquals(DinoGameStatus.READY, engine.status)
        assertTrue(engine.isGrounded)

        val startEvents = engine.pressJump()
        assertEquals(DinoGameStatus.RUNNING, engine.status)
        assertTrue(startEvents.contains(DinoEvent.JUMP))
        assertFalse(engine.isGrounded)

        var minBottomY = engine.dinoBottomY
        var sawLanded = false
        var bufferedJumpFired = false

        // Крутим прыжок, перед самым приземлением нажимаем прыжок для буферизации
        for (tick in 0 until 90) {
            val evs = engine.step(1f / 60f)
            engine.obstacles.clear()
            if (engine.dinoBottomY < minBottomY) minBottomY = engine.dinoBottomY
            if (tick > 20 && !engine.isGrounded && engine.dinoVy > 0f && engine.dinoBottomY >= DinoGameEngine.GROUND_Y - 12f && !sawLanded) {
                engine.pressJump()
                sawLanded = true
            } else if (sawLanded && evs.contains(DinoEvent.JUMP)) {
                bufferedJumpFired = true
                break
            }
        }

        assertTrue("Expected Dino to jump noticeably above ground", minBottomY < DinoGameEngine.GROUND_Y - 70f)
        assertTrue("Expected jump buffer to fire immediately upon landing", bufferedJumpFired)
    }

    @Test
    fun `ducking lowers hitbox to clear mid-height pterodactyl and triggers fast-fall mid-air`() {
        val standing = DinoGameEngine(Random(1))
        standing.restart()
        standing.obstacles.add(
            DinoGameEngine.DinoObstacle(
                x = DinoGameEngine.DINO_X + 8f,
                y = DinoGameEngine.GROUND_Y - 56f,
                width = 44f,
                height = 28f,
                type = DinoObstacleType.PTERODACTYL
            )
        )
        standing.step(1f / 60f)
        assertEquals("Standing Dino should hit mid-height pterodactyl", DinoGameStatus.GAME_OVER, standing.status)

        val ducking = DinoGameEngine(Random(2))
        ducking.restart()
        ducking.setDucking(true)
        assertEquals(DinoGameEngine.DINO_DUCK_HEIGHT, ducking.dinoHeight, 0.01f)
        ducking.obstacles.add(
            DinoGameEngine.DinoObstacle(
                x = DinoGameEngine.DINO_X + 8f,
                y = DinoGameEngine.GROUND_Y - 56f,
                width = 44f,
                height = 28f,
                type = DinoObstacleType.PTERODACTYL
            )
        )
        ducking.step(1f / 60f)
        assertEquals("Ducking Dino must pass safely beneath mid-height pterodactyl", DinoGameStatus.RUNNING, ducking.status)

        // Проверка fast-fall в воздухе
        val fastFall = DinoGameEngine(Random(3))
        fastFall.pressJump()
        val normalAir = DinoGameEngine(Random(3))
        normalAir.pressJump()
        repeat(6) {
            fastFall.step(1f / 60f); fastFall.obstacles.clear()
            normalAir.step(1f / 60f); normalAir.obstacles.clear()
        }
        fastFall.setDucking(true)
        repeat(10) {
            fastFall.step(1f / 60f); fastFall.obstacles.clear()
            normalAir.step(1f / 60f); normalAir.obstacles.clear()
        }
        assertTrue("Ducking mid-air must drop faster than normal gravity", fastFall.dinoBottomY > normalAir.dinoBottomY)
    }

    @Test
    fun `score advances with speed, emits 100-point milestones, and triggers night cycle at 700 points`() {
        val engine = DinoGameEngine(Random(7))
        engine.restart()

        var sawMilestone = false
        var sawNightCycle = false
        for (tick in 0 until 6000) {
            val evs = engine.step(1f / 60f)
            engine.obstacles.clear()
            if (evs.contains(DinoEvent.MILESTONE)) sawMilestone = true
            if (engine.score >= 720 && engine.nightBlend > 0.1f) {
                sawNightCycle = true
                break
            }
        }

        assertTrue("Expected speed to accelerate above base speed", engine.speed > DinoGameEngine.BASE_SPEED)
        assertTrue("Expected milestone event on 100-point boundaries", sawMilestone)
        assertTrue("Expected night cycle transition after 700 points", sawNightCycle)
    }

    @Test
    fun `collision emits game over, updates high score, and restart preserves high score`() {
        val engine = DinoGameEngine(Random(11))
        engine.restart()

        repeat(120) {
            engine.step(1f / 60f)
            engine.obstacles.clear()
        }
        val achievedScore = engine.score
        assertTrue(achievedScore > 0)

        engine.obstacles.add(
            DinoGameEngine.DinoObstacle(
                x = DinoGameEngine.DINO_X + 6f,
                y = DinoGameEngine.GROUND_Y - 34f,
                width = 24f,
                height = 34f,
                type = DinoObstacleType.SMALL_CACTUS_1
            )
        )
        val events = engine.step(1f / 60f)
        assertTrue(events.contains(DinoEvent.GAME_OVER))
        assertEquals(DinoGameStatus.GAME_OVER, engine.status)
        assertEquals(achievedScore, engine.highScore)

        engine.restart()
        assertEquals(DinoGameStatus.RUNNING, engine.status)
        assertEquals(0, engine.score)
        assertEquals(achievedScore, engine.highScore)
        assertTrue(engine.obstacles.isEmpty())
    }

    @Test
    fun `arcade secret swipe tracker requires 5 distinct upward swipes to unlock`() {
        val tracker = ArcadeSecretSwipeTracker()
        assertFalse(tracker.isUnlocked)

        // Один длинный непрерывный драг должен засчитаться только как 1 свайп
        assertTrue(tracker.onUpwardOverscroll(120f, 80f))
        assertFalse(tracker.onUpwardOverscroll(200f, 80f))
        assertEquals(1, tracker.swipeCount)
        assertFalse(tracker.isUnlocked)
        tracker.onGestureEnd()

        // Ещё 3 отдельных свайпа (итого 4) — всё ещё заблокировано
        repeat(3) {
            assertFalse(tracker.onUpwardOverscroll(35f, 80f))
            assertTrue(tracker.onUpwardOverscroll(50f, 80f))
            tracker.onGestureEnd()
        }
        assertEquals(4, tracker.swipeCount)
        assertFalse(tracker.isUnlocked)

        // 5-й свайп открывает секретного босса
        assertTrue(tracker.onUpwardOverscroll(90f, 80f))
        tracker.onGestureEnd()
        assertEquals(5, tracker.swipeCount)
        assertTrue(tracker.isUnlocked)

        // Лишние свайпы после разблокировки не пересчитываются
        assertFalse(tracker.onUpwardOverscroll(100f, 80f))
    }

    @Test
    fun `arcade secret swipe tracker requires 5 distinct downward swipes to unlock top visual novel`() {
        val novelTracker = ArcadeSecretSwipeTracker()
        val bossTracker = ArcadeSecretSwipeTracker()
        assertFalse(novelTracker.isUnlocked)

        // Один длинный свайп вниз считается только 1 раз и не затрагивает нижний трекер босса
        assertTrue(novelTracker.onDownwardOverscroll(110f, 80f))
        assertFalse(novelTracker.onDownwardOverscroll(200f, 80f))
        assertEquals(1, novelTracker.swipeCount)
        assertEquals(0, bossTracker.swipeCount)
        novelTracker.onGestureEnd()

        repeat(3) {
            assertFalse(novelTracker.onDownwardOverscroll(30f, 80f))
            assertTrue(novelTracker.onDownwardOverscroll(55f, 80f))
            novelTracker.onGestureEnd()
        }
        assertEquals(4, novelTracker.swipeCount)
        assertFalse(novelTracker.isUnlocked)

        assertTrue(novelTracker.onDownwardOverscroll(85f, 80f))
        novelTracker.onGestureEnd()
        assertEquals(5, novelTracker.swipeCount)
        assertTrue(novelTracker.isUnlocked)
        assertFalse(bossTracker.isUnlocked)
        assertFalse(novelTracker.onDownwardOverscroll(100f, 80f))
    }

    @Test
    fun `single tap jump comfortably clears widest and tallest 3-large-cactus cluster even at base speed`() {
        val engine = DinoGameEngine(Random(55))
        engine.restart()
        assertEquals(DinoGameEngine.BASE_SPEED, engine.speed, 0.01f)

        // Ставим самый широкий и высокий кластер из 3 больших кактусов перед динозавром
        engine.obstacles.add(
            DinoGameEngine.DinoObstacle(
                x = DinoGameEngine.DINO_X + DinoGameEngine.DINO_STAND_WIDTH + 24f,
                y = DinoGameEngine.GROUND_Y - 48f,
                width = 72f,
                height = 48f,
                type = DinoObstacleType.LARGE_CACTUS_3
            )
        )

        val events = engine.pressJump()
        assertTrue(events.contains(DinoEvent.JUMP))

        var peakHeight = 0f
        repeat(60) {
            engine.step(1f / 60f)
            val heightAboveGround = DinoGameEngine.GROUND_Y - engine.dinoBottomY
            if (heightAboveGround > peakHeight) peakHeight = heightAboveGround
        }

        assertEquals(
            "Single mobile tap jump must clear LARGE_CACTUS_3 cleanly at base speed",
            DinoGameStatus.RUNNING,
            engine.status
        )
        assertTrue("Expected full jump peak >= 110px, got $peakHeight", peakHeight >= 110f)
    }

    @Test
    fun `obstacle spawner guarantees passable edge-to-edge gaps and zero pterodactyl catch-up across classic and turbo`() {
        // 1. Проверка, что птеродактиль никогда не догоняет впереди идущий кактус
        val parity = DinoGameEngine(Random(77))
        parity.restart()
        val cactus = DinoGameEngine.DinoObstacle(
            x = 260f,
            y = DinoGameEngine.GROUND_Y - 48f,
            width = 48f,
            height = 48f,
            type = DinoObstacleType.LARGE_CACTUS_2
        )
        val ptero = DinoGameEngine.DinoObstacle(
            x = 560f,
            y = DinoGameEngine.GROUND_Y - 56f,
            width = 44f,
            height = 28f,
            type = DinoObstacleType.PTERODACTYL
        )
        parity.obstacles.add(cactus)
        parity.obstacles.add(ptero)
        val initialGap = ptero.x - (cactus.x + cactus.width)

        repeat(45) {
            parity.step(1f / 60f)
            if (parity.obstacles.contains(cactus) && parity.obstacles.contains(ptero)) {
                val currentGap = ptero.x - (cactus.x + cactus.width)
                assertEquals(
                    "Pterodactyl must never close the gap behind a cactus",
                    initialGap,
                    currentGap,
                    0.05f
                )
            }
        }

        // 2. Проверка дистанции между соседними препятствиями на 10000 тиках в обоих режимах
        for (mode in DinoSpeedMode.entries) {
            val engine = DinoGameEngine(Random(1234 + mode.ordinal))
            engine.setSpeedMode(mode, 0)
            engine.restart()

            var observedPairs = 0
            var prevRightEdge = Float.NEGATIVE_INFINITY
            var prevWidth = 0f
            var prevType: DinoObstacleType? = null
            val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<DinoGameEngine.DinoObstacle, Boolean>())

            repeat(10000) {
                engine.obstacles.removeAll { it.x < DinoGameEngine.DINO_X + DinoGameEngine.DINO_STAND_WIDTH + 40f }
                val speedBefore = engine.speed
                engine.step(1f / 60f)
                if (prevRightEdge > -100000f) {
                    prevRightEdge -= engine.speed * (1f / 60f)
                }

                for (ob in engine.obstacles) {
                    if (seen.add(ob)) {
                        if (prevType != null) {
                            val clearGap = ob.x - prevRightEdge
                            val involvesPtero = prevType == DinoObstacleType.PTERODACTYL || ob.type == DinoObstacleType.PTERODACTYL
                            val minRequired = engine.computeMinClearGap(speedBefore, prevWidth, involvesPtero)
                            assertTrue(
                                "Mode=$mode speed=${engine.speed} pair=($prevType, ${ob.type}) clearGap=$clearGap < min=$minRequired",
                                clearGap >= minRequired - 1.5f
                            )
                            observedPairs++
                        }
                        prevRightEdge = ob.x + ob.width
                        prevWidth = ob.width
                        prevType = ob.type
                    }
                }
            }
            assertTrue("Expected to inspect many obstacle pairs in $mode, got $observedPairs", observedPairs > 80)
        }
    }

    @Test
    fun `reactive mobile bot survives 10000 ticks in both Classic and Turbo modes without impossible traps`() {
        val seeds = listOf(42L, 1337L, 2026L)
        for (mode in DinoSpeedMode.entries) {
            for (seed in seeds) {
                val engine = DinoGameEngine(Random(seed))
                engine.setSpeedMode(mode, 0)
                engine.restart()

                for (tick in 0 until 10000) {
                    val nextOb = engine.obstacles
                        .filter { it.x + it.width > DinoGameEngine.DINO_X + 6f }
                        .minByOrNull { it.x }

                    if (nextOb != null) {
                        val isHighPtero = nextOb.type == DinoObstacleType.PTERODACTYL && nextOb.y <= DinoGameEngine.GROUND_Y - 70f
                        val isMidPtero = nextOb.type == DinoObstacleType.PTERODACTYL &&
                            nextOb.y < DinoGameEngine.GROUND_Y - 45f &&
                            nextOb.y > DinoGameEngine.GROUND_Y - 70f

                        when {
                            isHighPtero -> engine.setDucking(false)
                            isMidPtero -> {
                                val distToFront = nextOb.x - (DinoGameEngine.DINO_X + DinoGameEngine.DINO_DUCK_WIDTH)
                                engine.setDucking(distToFront <= engine.speed * 0.18f)
                            }
                            else -> {
                                engine.setDucking(false)
                                val leadDist = nextOb.x - (DinoGameEngine.DINO_X + DinoGameEngine.DINO_STAND_WIDTH)
                                if (engine.isGrounded && leadDist <= engine.speed * 0.16f && leadDist > -10f) {
                                    engine.pressJump()
                                }
                            }
                        }
                    } else {
                        engine.setDucking(false)
                    }

                    engine.step(1f / 60f)
                    assertEquals(
                        "Bot died on impossible pattern (mode=$mode, seed=$seed, tick=$tick, score=${engine.score}, speed=${engine.speed})",
                        DinoGameStatus.RUNNING,
                        engine.status
                    )
                }

                assertTrue("Expected high score > 1000 for mode=$mode seed=$seed, got ${engine.score}", engine.score > 1000)
            }
        }
    }

    @Test
    fun `turbo speed mode starts faster and preserves independent high score via setSpeedMode`() {
        val engine = DinoGameEngine(Random(99))
        assertEquals(DinoSpeedMode.CLASSIC, engine.speedMode)
        assertEquals(DinoSpeedMode.CLASSIC.startSpeed, engine.speed, 0.01f)

        engine.setSpeedMode(DinoSpeedMode.TURBO, savedHighScore = 450)
        assertEquals(DinoSpeedMode.TURBO, engine.speedMode)
        assertEquals(DinoGameStatus.READY, engine.status)
        assertEquals(DinoSpeedMode.TURBO.startSpeed, engine.speed, 0.01f)
        assertEquals(450, engine.highScore)
        assertTrue(engine.speed > DinoSpeedMode.CLASSIC.startSpeed)

        engine.setSpeedMode(DinoSpeedMode.CLASSIC, savedHighScore = 120)
        assertEquals(DinoSpeedMode.CLASSIC, engine.speedMode)
        assertEquals(DinoSpeedMode.CLASSIC.startSpeed, engine.speed, 0.01f)
        assertEquals(120, engine.highScore)
    }
}
