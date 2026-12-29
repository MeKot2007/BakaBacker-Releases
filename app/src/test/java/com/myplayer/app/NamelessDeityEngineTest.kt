package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class NamelessDeityEngineTest {

    @Test
    fun `secret search matches russian and english phrases case-insensitively`() {
        assertTrue(NamelessDeitySecret.matchesSearchQuery("безымянное хуйло"))
        assertTrue(NamelessDeitySecret.matchesSearchQuery("  Безымянное   Хуйло "))
        assertTrue(NamelessDeitySecret.matchesSearchQuery("nameless deity"))
        assertTrue(NamelessDeitySecret.matchesSearchQuery("NAMELESS DEITY"))

        assertFalse(NamelessDeitySecret.matchesSearchQuery("безымянное божество"))
        assertFalse(NamelessDeitySecret.matchesSearchQuery(""))
        assertFalse(NamelessDeitySecret.matchesSearchQuery("божество"))
        assertFalse(NamelessDeitySecret.matchesSearchQuery("deity"))
        assertFalse(NamelessDeitySecret.matchesSearchQuery("miku"))
    }

    @Test
    fun `boss transitions through phases at 65 and 30 percent and triggers fake crash in phase 3`() {
        val engine = NamelessDeityEngine(Random(42))
        engine.startRun(NamelessDeityDifficulty.TRIAL)
        assertEquals(1, engine.bossPhase)
        assertEquals(NamelessAIType.ARCING_EYE_STARBURSTS, engine.currentState)

        engine.projectiles.add(NamelessDeityEngine.Projectile(0.5f, 0.5f, 0f, 0.1f, 0.02f, 0))
        val p2Events = engine.damageBoss(36f)
        assertEquals(2, engine.bossPhase)
        assertEquals(NamelessAIType.ENTER_PHASE_2, engine.currentState)
        assertTrue(p2Events.contains(EngineEvent.PHASE_SHIFT))
        assertTrue(p2Events.contains(EngineEvent.MUMBLE))
        assertTrue(engine.projectiles.isEmpty())

        engine.projectiles.add(NamelessDeityEngine.Projectile(0.5f, 0.5f, 0f, 0.1f, 0.02f, 1))
        val p3Events = engine.damageBoss(35f) // 64% -> 29% (<= 30%)
        assertEquals(3, engine.bossPhase)
        assertEquals(NamelessAIType.ENTER_PHASE_3, engine.currentState)
        assertTrue(p3Events.contains(EngineEvent.FAKE_CRASH))
        assertTrue(p3Events.contains(EngineEvent.PHASE_SHIFT))
        assertTrue(engine.fakeCrashTimer > 0f)
        assertTrue(engine.projectiles.isEmpty())
    }

    @Test
    fun `collecting light orb at lethal hp enters wotg death animation then transitions through all 4 stages to victory`() {
        val engine = NamelessDeityEngine(Random(7))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        // Опускаем HP босса так, чтобы следующая сфера добила его
        engine.damageBoss(97f)
        assertEquals(BattlePhaseStatus.PLAYING, engine.status)
        assertFalse(engine.floatingTexts.isEmpty())
        assertFalse(engine.hitRings.isEmpty())

        engine.orbs.add(NamelessDeityEngine.LightOrb(engine.playerX, engine.playerY))
        val events = engine.step(0.016f, 1.8f)

        assertTrue(events.contains(EngineEvent.ORB_COLLECT))
        assertTrue(events.contains(EngineEvent.SCREAM))
        assertEquals(BattlePhaseStatus.DEATH_ANIMATION, engine.status)
        assertEquals(0f, engine.bossHp, 0.001f)
        assertFalse(engine.counterBeams.isEmpty())
        assertNotNull(engine.deathAnimationState)

        val frozenElapsedSec = engine.elapsedSec
        var sawBursts = false
        var sawBlackoutAndText = false
        var maxSpiralHands = 0
        var sawShatter = false
        var sawSupernova = false
        var sawSlash = false
        var sawVictory = false

        // Прокручиваем всю ~9.5-секундную анимацию (620 кадров @ 60fps)
        for (tick in 0 until 620) {
            val evs = engine.step(1f / 60f, 1.8f)
            val da = engine.deathAnimationState
            if (da != null) {
                if (da.bursts.isNotEmpty()) sawBursts = true
                if (da.blackOverlayAlpha >= 0.99f && da.congratulatoryTextVisible) sawBlackoutAndText = true
                maxSpiralHands = maxOf(maxSpiralHands, da.spiralHands.size)
                if (da.screenShattered && da.shards.isNotEmpty()) sawShatter = true
            }
            if (evs.contains(EngineEvent.SUPERNOVA)) sawSupernova = true
            if (evs.contains(EngineEvent.SLASH)) sawSlash = true
            if (evs.contains(EngineEvent.VICTORY)) {
                sawVictory = true
                break
            }
        }

        assertEquals(frozenElapsedSec, engine.elapsedSec, 0.0001f)
        assertTrue("Expected chromatic bursts in Stage 1", sawBursts)
        assertTrue("Expected full black overlay + congratulatory text in Stage 2", sawBlackoutAndText)
        assertTrue("Expected golden ratio spiral hands (>= 40) in Stage 3, got $maxSpiralHands", maxSpiralHands >= 40)
        assertTrue("Expected screen shatter + shards in Stage 4", sawShatter)
        assertTrue("Expected SUPERNOVA sound event on shatter", sawSupernova)
        assertTrue("Expected SLASH sound event on shatter", sawSlash)
        assertTrue("Expected VICTORY event at completion", sawVictory)
        assertEquals(BattlePhaseStatus.VICTORY, engine.status)
        assertNull(engine.deathAnimationState)
    }

    @Test
    fun `skipDeathAnimation transitions immediately to victory and emits victory event`() {
        val engine = NamelessDeityEngine(Random(17))
        engine.startRun(NamelessDeityDifficulty.TRIAL)
        engine.damageBoss(100f)
        assertEquals(BattlePhaseStatus.DEATH_ANIMATION, engine.status)

        val skipEvents = engine.skipDeathAnimation()
        assertTrue(skipEvents.contains(EngineEvent.VICTORY))
        assertEquals(BattlePhaseStatus.VICTORY, engine.status)
        assertNull(engine.deathAnimationState)
    }

    @Test
    fun `wing curve produces 175 degree sweep with 3d squish and emits wing flap events`() {
        val (upAngle, upSquish) = evaluateNamelessWingCurves(0.25f)
        assertEquals(25f, upAngle, 0.5f)
        assertEquals(0.15f, upSquish, 0.03f)

        val (downAngle, downSquish) = evaluateNamelessWingCurves(0.44f)
        assertEquals(-150f, downAngle, 0.5f)
        assertEquals(0.70f, downSquish, 0.05f)

        val engine = NamelessDeityEngine(Random(11))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        var flapCount = 0
        repeat(120) {
            val evs = engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            if (evs.contains(EngineEvent.WING_FLAP)) flapCount++
        }

        assertTrue("Expected at least 1 wing flap SFX event over 2s, got $flapCount", flapCount >= 1)
    }

    @Test
    fun `state machine cycles through authentic phase 1 2 and 3 attacks with smooth flight`() {
        val engine = NamelessDeityEngine(Random(11))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        val seenP1States = mutableSetOf(engine.currentState)
        var prevX = engine.bossX
        var prevY = engine.bossY
        var totalTravel = 0f

        repeat(420) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            engine.smashFists.clear()
            seenP1States.add(engine.currentState)

            val dx = engine.bossX - prevX
            val dy = (engine.bossY - prevY) * 1.8f
            totalTravel += kotlin.math.sqrt(dx * dx + dy * dy)
            prevX = engine.bossX
            prevY = engine.bossY

            assertTrue(engine.bossX in 0.10f..0.90f)
            assertTrue(engine.bossY in 0.10f..0.90f)
            assertFalse(engine.bossX.isNaN() || engine.bossY.isNaN())
            assertFalse(engine.wingAngleDeg.isNaN() || engine.wingSquish.isNaN())
        }

        assertEquals(BattlePhaseStatus.PLAYING, engine.status)
        assertTrue("Expected Phase 1 cycle to advance through >= 2 states, got $seenP1States", seenP1States.size >= 2)
        assertTrue("Expected smooth flight travel across arena, got $totalTravel", totalTravel > 0.35f)

        // Переход в Фазу 2 -> через ENTER_PHASE_2 попадаем в VERGIL_SCREEN_SLICES
        engine.damageBoss(36f)
        repeat(100) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
        }
        assertEquals(NamelessAIType.VERGIL_SCREEN_SLICES, engine.currentState)

        // Переход в Фазу 3 -> после fake crash попадаем в DARKNESS_WITH_LIGHT_SLASHES
        engine.damageBoss(36f)
        repeat(110) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
        }
        assertEquals(NamelessAIType.DARKNESS_WITH_LIGHT_SLASHES, engine.currentState)
    }

    @Test
    fun `absolute mode ends immediately on single hit and computes ranks properly`() {
        val engine = NamelessDeityEngine(Random(99))
        engine.startRun(NamelessDeityDifficulty.ABSOLUTE)
        assertEquals(1, engine.playerHp)

        engine.projectiles.add(
            NamelessDeityEngine.Projectile(engine.playerX, engine.playerY, 0f, 0f, 0.03f, 0)
        )
        val events = engine.step(0.016f, 1.8f)

        assertTrue(events.contains(EngineEvent.PLAYER_HIT))
        assertEquals(0, engine.playerHp)
        assertTrue(engine.playerHitFlash > 0f)
        assertEquals(BattlePhaseStatus.DEFEAT, engine.status)

        assertEquals("S", NamelessDeityStatsStore.computeRank(NamelessDeityDifficulty.ABSOLUTE, 0, 180f))
        assertEquals("S", NamelessDeityStatsStore.computeRank(NamelessDeityDifficulty.TRIAL, 0, 140f))
        assertEquals("A", NamelessDeityStatsStore.computeRank(NamelessDeityDifficulty.TRIAL, 2, 130f))
        assertEquals("B", NamelessDeityStatsStore.computeRank(NamelessDeityDifficulty.TRIAL, 4, 150f))
    }

    @Test
    fun `crush star into quasar collapses sun completely and spawns supernova and black hole`() {
        val engine = NamelessDeityEngine(Random(21))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        // Прокручиваем Фазу 1 до атаки CRUSH_STAR_INTO_QUASAR (очищая снаряды, чтобы игрок оставался жив)
        var reachedQuasar = false
        for (tick in 0 until 2400) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            if (engine.currentState == NamelessAIType.CRUSH_STAR_INTO_QUASAR) {
                reachedQuasar = true
                break
            }
        }
        assertTrue("Expected Phase 1 cycle to reach CRUSH_STAR_INTO_QUASAR", reachedQuasar)

        // Во время сжатия (< 1.35s) солнце присутствует и давление растёт
        repeat(50) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
        }
        val compressingStar = engine.controlledStarState
        assertNotNull("Controlled star should exist while compressing", compressingStar)
        assertTrue("Star pressure should rise during compression", (compressingStar?.pressure ?: 0f) > 0.3f)

        // Дожимаем до момента коллапса звезды в сверхновую + квазар
        var sawSupernova = false
        var sawBlackHole = false
        repeat(50) {
            val evs = engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            if (evs.contains(EngineEvent.SUPERNOVA)) sawSupernova = true
            if (evs.contains(EngineEvent.BLACK_HOLE)) sawBlackHole = true
        }

        assertTrue("Expected SUPERNOVA event on star collapse", sawSupernova)
        assertTrue("Expected BLACK_HOLE event on star collapse", sawBlackHole)
        assertNotNull("Black hole must be active after collapse", engine.blackHoleState)
        assertNotNull("Supernova blast must be active right after collapse", engine.supernovaBlastState)
        assertNull("Sun MUST disappear immediately when black hole forms", engine.controlledStarState)

        // Критическая регрессионная проверка: солнце НИКОГДА не должно пересоздаваться на следующих кадрах!
        repeat(60) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            assertNull("Sun must remain null on every frame while black hole is active", engine.controlledStarState)
        }
    }

    @Test
    fun `projectiles record trail history and slash beams spawn lingering screen cracks`() {
        val engine = NamelessDeityEngine(Random(33))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        val proj = NamelessDeityEngine.Projectile(0.2f, 0.3f, 0.3f, 0.1f, 0.016f, kind = 0)
        engine.projectiles.add(proj)
        engine.beams.add(
            NamelessDeityEngine.BeamHazard(
                x1 = 0.1f,
                y1 = 0.2f,
                x2 = 0.9f,
                y2 = 0.2f,
                widthNorm = 0.022f,
                timer = 0f,
                telegraphSec = 0.05f,
                activeSec = 0.20f,
                kind = 2
            )
        )

        repeat(6) {
            engine.step(1f / 60f, 1.8f)
        }

        assertTrue("Projectile should accumulate trail history", proj.trailCount >= 4)
        assertTrue("Active screen slice should spawn a lingering ScreenSplitCrack", engine.screenCracks.isNotEmpty())
    }

    @Test
    fun `startRun with playIntro walks through all 4 wotg intro acts and transitions cleanly into playing`() {
        val engine = NamelessDeityEngine(Random(55))
        val startEvents = engine.startRun(NamelessDeityDifficulty.TRIAL, playIntro = true)

        assertEquals(BattlePhaseStatus.INTRO_ANIMATION, engine.status)
        assertNotNull(engine.introAnimationState)
        assertTrue(startEvents.contains(EngineEvent.INTRO))

        var sawAct1Sigil = false
        var sawAct1StarCompress = false
        var sawStarSliceProgress = false
        var sawAct2SeamAndHands = false
        var sawAct3TitleCardAndCloseUp = false
        var sawAct4PullBack = false
        var sawHeartbeat = false
        var sawSlash = false
        var sawPunchHeave = false
        var sawSnap = false
        var sawSupernova = false
        var sawScream = false
        var transitioning = false

        for (tick in 0 until 560) {
            val evs = engine.step(1f / 60f, 1.8f)
            if (evs.contains(EngineEvent.HEARTBEAT)) sawHeartbeat = true
            if (evs.contains(EngineEvent.SLASH)) sawSlash = true
            if (evs.contains(EngineEvent.PUNCH)) sawPunchHeave = true
            if (evs.contains(EngineEvent.SNAP)) sawSnap = true
            if (evs.contains(EngineEvent.SUPERNOVA)) sawSupernova = true
            if (evs.contains(EngineEvent.SCREAM)) sawScream = true

            val ia = engine.introAnimationState
            if (ia != null) {
                assertEquals("elapsedSec must stay frozen during intro", 0f, engine.elapsedSec, 0.0001f)
                if (ia.stage == 1 && ia.sigilAlpha > 0.5f && ia.forestAlpha > 0.5f) sawAct1Sigil = true
                if (ia.stage == 1 && ia.starCompressProgress > 0.4f && ia.starFlareScale > 0.4f) sawAct1StarCompress = true
                if (ia.stage == 2 && ia.seamCutProgress in 0.2f..0.85f) sawStarSliceProgress = true
                if (ia.stage == 2 && ia.seamHands.size == 8 && ia.seamWidth > 0.2f) sawAct2SeamAndHands = true
                if (ia.stage == 3 && ia.titleCardAlpha > 0.8f && ia.letterboxProgress > 0.8f && ia.bgmStarted &&
                    engine.bossDepthScale > 1.8f && ia.bursts.isNotEmpty()
                ) {
                    sawAct3TitleCardAndCloseUp = true
                }
                if (ia.stage == 4) sawAct4PullBack = true
            } else if (engine.status == BattlePhaseStatus.PLAYING) {
                transitioning = true
                break
            }
        }

        assertTrue("Expected Act 1 sigil & forest", sawAct1Sigil)
        assertTrue("Expected Act 1 star compression", sawAct1StarCompress)
        assertTrue("Expected progressive star top-to-bottom seam slicing", sawStarSliceProgress)
        assertTrue("Expected Act 2 jagged seam with 8 hands", sawAct2SeamAndHands)
        assertTrue("Expected Act 3 title card, close-up, scream bursts & BGM trigger", sawAct3TitleCardAndCloseUp)
        assertTrue("Expected Act 4 pull-back stage", sawAct4PullBack)
        assertTrue("Expected HEARTBEAT in Act 1", sawHeartbeat)
        assertTrue("Expected SLASH in Act 2", sawSlash)
        assertTrue("Expected PUNCH on Heave 1", sawPunchHeave)
        assertTrue("Expected SNAP on Heave 2 / completion", sawSnap)
        assertTrue("Expected SUPERNOVA on Act 3 reveal", sawSupernova)
        assertTrue("Expected SCREAM on Act 3 reveal", sawScream)
        assertTrue("Expected clean transition into PLAYING", transitioning)
        assertEquals(BattlePhaseStatus.PLAYING, engine.status)
        assertNull(engine.introAnimationState)
        assertEquals(1f, engine.bossDepthScale, 0.001f)
        assertEquals(1f, engine.bossOpacity, 0.001f)
        assertEquals(0.22f, engine.bossY, 0.001f)
    }

    @Test
    fun `skipIntroAnimation jumps immediately to playing state with reset boss framing`() {
        val engine = NamelessDeityEngine(Random(66))
        engine.startRun(NamelessDeityDifficulty.TRIAL, playIntro = true)
        repeat(20) { engine.step(1f / 60f, 1.8f) }

        val skipEvents = engine.skipIntroAnimation()
        assertTrue(skipEvents.contains(EngineEvent.SNAP))
        assertEquals(BattlePhaseStatus.PLAYING, engine.status)
        assertNull(engine.introAnimationState)
        assertEquals(1f, engine.bossDepthScale, 0.001f)
        assertEquals(1f, engine.bossOpacity, 0.001f)
        assertEquals(0.22f, engine.bossY, 0.001f)
        assertEquals(0f, engine.elapsedSec, 0.0001f)
    }

    @Test
    fun `sun blender fires 3 then 4 then 5 needles overhead in center and stationary black hole pulls offscreen projectiles and explodes`() {
        val engine = NamelessDeityEngine(Random(77))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        // Доходим до SUN_BLENDER_BEAMS
        var reachedSun = false
        for (tick in 0 until 2400) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            engine.daggerTelegraphLines.clear()
            if (engine.currentState == NamelessAIType.SUN_BLENDER_BEAMS) {
                reachedSun = true
                break
            }
        }
        assertTrue("Expected Phase 1 cycle to reach SUN_BLENDER_BEAMS", reachedSun)

        val seenNeedles = mutableListOf<Int>()
        var sawSunHeldOverheadCenter = false
        var reachedQuasar = false
        for (tick in 0 until 600) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            // Уводим игрока в угол, чтобы лучи не сбили ХП во время проверки последовательности
            engine.moveBy(-0.5f, 0.5f)
            val snw = engine.solarNeedleWaveState
            if (snw != null && (seenNeedles.isEmpty() || seenNeedles.last() != snw.needleCount)) {
                seenNeedles.add(snw.needleCount)
            }
            val star = engine.controlledStarState
            if (star != null && engine.currentState == NamelessAIType.SUN_BLENDER_BEAMS &&
                kotlin.math.abs(star.x - 0.50f) < 0.02f && kotlin.math.abs(star.y - 0.46f) < 0.02f &&
                engine.bossY > star.y
            ) {
                sawSunHeldOverheadCenter = true
            }
            if (engine.currentState == NamelessAIType.CRUSH_STAR_INTO_QUASAR) {
                reachedQuasar = true
                break
            }
        }
        assertTrue("Expected Sun held overhead at arena center (0.50, 0.46)", sawSunHeldOverheadCenter)
        assertEquals("Expected exact 3 -> 4 -> 5 solar needle sequence", listOf(3, 4, 5), seenNeedles)
        assertTrue("Expected CRUSH_STAR_INTO_QUASAR immediately after 5-needle wave", reachedQuasar)

        // Прокручиваем сжатие и полный цикл стационарной Чёрной дыры до финального взрыва
        var sawStationaryBlackHole = false
        var sawOffscreenPulledProjectiles = false
        var sawFinalExplosionSupernova = false
        var sawFinalExplosionBigBeam = false
        var sawFinalRadialRing = false
        var blackHoleWasActive = false

        for (tick in 0 until 450) {
            val evs = engine.step(1f / 60f, 1.8f)
            engine.moveBy(-0.5f, 0.5f) // держим игрока в углу подальше от центра
            val bh = engine.blackHoleState
            if (bh != null) {
                blackHoleWasActive = true
                assertEquals("Black hole must remain stationary X=0.50", 0.50f, bh.x, 0.001f)
                assertEquals("Black hole must remain stationary Y=0.50", 0.50f, bh.y, 0.001f)
                sawStationaryBlackHole = true
                if (engine.projectiles.any { it.pulledIntoBlackHole }) {
                    sawOffscreenPulledProjectiles = true
                }
            } else if (blackHoleWasActive) {
                if (evs.contains(EngineEvent.SUPERNOVA)) sawFinalExplosionSupernova = true
                if (evs.contains(EngineEvent.BIG_BEAM)) sawFinalExplosionBigBeam = true
                if (engine.projectiles.count { it.kind == 2 } >= 10) sawFinalRadialRing = true
                if (sawFinalExplosionSupernova && sawFinalExplosionBigBeam) break
            }
        }

        assertTrue("Expected stationary Black Hole at (0.50, 0.50)", sawStationaryBlackHole)
        assertTrue("Expected off-screen projectiles pulled into Black Hole", sawOffscreenPulledProjectiles)
        assertTrue("Expected final SUPERNOVA explosion when Black Hole ends", sawFinalExplosionSupernova)
        assertTrue("Expected final BIG_BEAM impact sound on Black Hole explosion", sawFinalExplosionBigBeam)
        assertTrue("Expected radial burst ring of projectiles on Black Hole explosion", sawFinalRadialRing)
    }

    @Test
    fun `phase 1 removes perpendicular portal beams and uses multi-arm visual daggers with arbitrary-angle dagger lines`() {
        assertFalse(
            "PERPENDICULAR_PORTAL_LASERBEAMS must be removed from Phase 1 cycle",
            NamelessDeityEngine.PHASE_1_CYCLE.contains(NamelessAIType.PERPENDICULAR_PORTAL_LASERBEAMS)
        )

        val engine = NamelessDeityEngine(Random(88))
        engine.startRun(NamelessDeityDifficulty.TRIAL)

        var reachedDaggers = false
        for (tick in 0 until 1200) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            if (engine.currentState == NamelessAIType.REALITY_TEAR_DAGGERS) {
                reachedDaggers = true
                break
            }
        }
        assertTrue("Expected Phase 1 cycle to reach REALITY_TEAR_DAGGERS", reachedDaggers)

        var sawMultiArmFan = false
        var sawDecorativeDaggers = false
        var sawTelegraphLines = false
        var sawForegroundLightDaggers = false

        for (tick in 0 until 260) {
            engine.step(1f / 60f, 1.8f)
            if (engine.multiArmFanIntensity > 0.5f) sawMultiArmFan = true
            if (engine.decorativeDaggers.isNotEmpty()) sawDecorativeDaggers = true
            if (engine.daggerTelegraphLines.isNotEmpty()) sawTelegraphLines = true
            if (engine.projectiles.any { it.kind == 4 }) sawForegroundLightDaggers = true
            // Очищаем только боевые снаряды, проверяя что декоративные НЕ наносят урон
            engine.projectiles.clear()
        }

        // Проверяем напрямую: декоративный клинок прямо поверх игрока НЕ должен наносить урон!
        val hpBefore = engine.playerHp
        engine.decorativeDaggers.add(
            NamelessDeityEngine.DecorativeDagger(engine.playerX, engine.playerY, 0f, 0f, colorKind = 0)
        )
        engine.projectiles.clear()
        engine.beams.clear()
        engine.step(1f / 60f, 1.8f)
        assertEquals("Decorative background daggers must NEVER damage the player", hpBefore, engine.playerHp)

        assertTrue("Expected multi-arm fan animation in REALITY_TEAR_DAGGERS", sawMultiArmFan)
        assertTrue("Expected hundreds of visual decorative daggers from background boss", sawDecorativeDaggers)
        assertTrue("Expected arbitrary-angle foreground dagger telegraph lines", sawTelegraphLines)
        assertTrue("Expected supersonic foreground Light Daggers (kind=4)", sawForegroundLightDaggers)
    }

    @Test
    fun `reality tear punches orbit player, freeze, fire lateral projectiles only on strike 1, and chain 4 accelerating strikes`() {
        val engine = NamelessDeityEngine(Random(105))
        engine.startRun(NamelessDeityDifficulty.TRIAL)
        // Переходим во 2-ю фазу, где идут VERGIL_SCREEN_SLICES -> REALITY_TEAR_PUNCHES
        engine.damageBoss(36f)

        var reachedPunches = false
        for (tick in 0 until 800) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            if (engine.currentState == NamelessAIType.REALITY_TEAR_PUNCHES) {
                reachedPunches = true
                break
            }
        }
        assertTrue("Expected Phase 2 cycle to reach REALITY_TEAR_PUNCHES", reachedPunches)

        val seenStrikeIndices = mutableListOf<Int>()
        val strikeSpeedScales = mutableMapOf<Int, Float>()
        var strike0SpawnedProjectiles = false
        var followUpSpawnedProjectiles = false
        var sawOrbitSpinChange = false
        var sawFreezePhase = false
        var initialAngle: Float? = null

        // Двигаем игрока в сторону, чтобы кулачки преследовали его, и проверяем все 4 удара цепочки
        for (tick in 0 until 450) {
            if (engine.currentState != NamelessAIType.REALITY_TEAR_PUNCHES) break
            val activeIdxBefore = engine.smashFists.firstOrNull()?.strikeIndex
            val projBefore = engine.projectiles.size
            engine.moveBy(if (tick % 40 < 20) 0.008f else -0.008f, 0.004f)
            engine.step(1f / 60f, 1.8f)

            val sf = engine.smashFists.firstOrNull()
            if (sf != null) {
                if (sf.strikeIndex !in seenStrikeIndices) {
                    seenStrikeIndices.add(sf.strikeIndex)
                    strikeSpeedScales[sf.strikeIndex] = sf.speedScale
                }
                if (sf.strikeIndex == 0 && sf.timer < sf.chaseSpinSec) {
                    if (initialAngle == null) initialAngle = sf.angle
                    else if (kotlin.math.abs(sf.angle - initialAngle) > 0.6f) sawOrbitSpinChange = true
                }
                if (sf.timer >= sf.chaseSpinSec && sf.timer < sf.telegraphSec) {
                    sawFreezePhase = true
                }
            }

            val projDelta = engine.projectiles.size - projBefore
            if (projDelta > 0) {
                if (activeIdxBefore == 0) strike0SpawnedProjectiles = true
                else if (activeIdxBefore != null && activeIdxBefore >= 1) followUpSpawnedProjectiles = true
            }
            // Очищаем снаряды и уводим игрока из точки удара во время замирания
            engine.projectiles.clear()
            if (sf != null && sf.timer >= sf.chaseSpinSec) {
                engine.moveBy(0.08f, -0.08f)
            }
        }

        assertEquals("Expected 4 chained fist strikes (0, 1, 2, 3)", listOf(0, 1, 2, 3), seenStrikeIndices)
        assertTrue("Expected fists to spin while orbiting player", sawOrbitSpinChange)
        assertTrue("Expected brief freeze phase before fist slam", sawFreezePhase)
        assertTrue("First fist strike MUST fire lateral projectiles", strike0SpawnedProjectiles)
        assertFalse("Subsequent chained fist strikes MUST NOT fire projectiles", followUpSpawnedProjectiles)
        assertTrue(
            "Each chained strike must be faster than the previous",
            (strikeSpeedScales[0] ?: 0f) > (strikeSpeedScales[1] ?: 0f) &&
                (strikeSpeedScales[1] ?: 0f) > (strikeSpeedScales[2] ?: 0f) &&
                (strikeSpeedScales[2] ?: 0f) > (strikeSpeedScales[3] ?: 0f)
        )
    }

    @Test
    fun `sword constellation exhibits pre-lunge pause gleam and longer across-arena dash`() {
        val engine = NamelessDeityEngine(Random(202))
        engine.startRun(NamelessDeityDifficulty.TRIAL)
        engine.damageBoss(36f)

        var reachedSword = false
        for (tick in 0 until 1500) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            // Каждая завершённая пара кулаков запускает следующую в серии из четырёх.
            assertEquals(BattlePhaseStatus.PLAYING, engine.status)
            if (engine.currentState == NamelessAIType.SWORD_CONSTELLATION) {
                reachedSword = true
                break
            }
        }
        assertTrue("Expected Phase 2 cycle to reach SWORD_CONSTELLATION", reachedSword)

        var sawWindup = false
        var sawPreLungePause = false
        var sawLongLunge = false
        var lungeStartX = 0f
        var lungeStartY = 0f
        var maxLungeTravel = 0f

        for (tick in 0 until 220) {
            if (engine.currentState != NamelessAIType.SWORD_CONSTELLATION) break
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            val sw = engine.swordState
            if (sw != null) {
                when (sw.lungePhase) {
                    0 -> sawWindup = true
                    1 -> {
                        sawPreLungePause = true
                        lungeStartX = engine.bossX
                        lungeStartY = engine.bossY
                    }
                    2 -> {
                        sawLongLunge = true
                        val dx = engine.bossX - lungeStartX
                        val dy = (engine.bossY - lungeStartY) * 1.8f
                        val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                        if (dist > maxLungeTravel) maxLungeTravel = dist
                    }
                }
            }
        }

        assertTrue("Expected windup phase (0)", sawWindup)
        assertTrue("Expected pre-lunge lock pause phase (1)", sawPreLungePause)
        assertTrue("Expected active lunge phase (2)", sawLongLunge)
        assertTrue("Expected long across-arena lunge travel >= 0.35, got $maxLungeTravel", maxLungeTravel >= 0.35f)
    }

    @Test
    fun `super cosmic laserbeam centers boss and spawns parallel crisscrossing blade grids`() {
        val engine = NamelessDeityEngine(Random(303))
        engine.startRun(NamelessDeityDifficulty.TRIAL)
        // Проходим оба порога последовательно, как при подборе сфер в бою.
        engine.damageBoss(36f)
        assertEquals(2, engine.bossPhase)
        engine.damageBoss(36f)
        assertEquals(3, engine.bossPhase)

        var reachedSuperLaser = false
        for (tick in 0 until 2400) {
            engine.step(1f / 60f, 1.8f)
            engine.projectiles.clear()
            engine.beams.clear()
            engine.daggerTelegraphLines.clear()
            // Снаряды часов появляются в центре и попадают в игрока уже внутри step().
            // Смещаемся на 0.18 от центра, оставаясь внутри безопасного радиуса 0.43.
            engine.moveBy((0.68f - engine.playerX) * 0.25f, (0.54f - engine.playerY) * 0.25f)
            if (engine.currentState == NamelessAIType.SUPER_COSMIC_LASERBEAM) {
                reachedSuperLaser = true
                break
            }
        }
        assertTrue("Expected Phase 3 cycle to reach SUPER_COSMIC_LASERBEAM", reachedSuperLaser)

        var sawCenteredBoss = false
        var sawBigBeam = false
        var sawBladeGridTelegraphs = false
        var sawGridLightDaggers = false

        for (tick in 0 until 300) {
            if (engine.currentState != NamelessAIType.SUPER_COSMIC_LASERBEAM) break
            val evs = engine.step(1f / 60f, 1.8f)
            // Уводим игрока в сторону от луча
            engine.moveBy(-0.02f, 0.02f)
            if (evs.contains(EngineEvent.BIG_BEAM)) sawBigBeam = true
            if (engine.status != BattlePhaseStatus.PLAYING) break
            if (kotlin.math.abs(engine.bossX - 0.50f) < 0.04f && kotlin.math.abs(engine.bossY - 0.45f) < 0.05f) {
                sawCenteredBoss = true
            }
            if (engine.daggerTelegraphLines.size >= 8) {
                sawBladeGridTelegraphs = true
            }
            if (engine.projectiles.any { it.kind == 4 }) {
                sawGridLightDaggers = true
            }
            engine.projectiles.clear()
        }

        assertTrue("Boss must be positioned in the center (~0.50, ~0.45) during SUPER_COSMIC_LASERBEAM", sawCenteredBoss)
        assertTrue("Expected BIG_BEAM event on laser ignition", sawBigBeam)
        assertTrue("Expected 8 blade lines, status=${engine.status}, HP=${engine.playerHp}, hits=${engine.hitsTaken}", sawBladeGridTelegraphs)
        assertTrue("Expected kind=4 Light Daggers fired along the parallel grid", sawGridLightDaggers)
    }

    @Test
    fun `glitch secret theme requires boss victory and dsp processor supports bit-perfect zero-copy bypass`() {
        assertTrue(AppTheme.GLITCH.requiresSecretBossVictory)
        assertFalse(AppTheme.MIKU.requiresSecretBossVictory)

        val processor = StudioEqualizerAudioProcessor()
        processor.updateConfig(
            StudioDspConfig(
                enabled = true,
                bandGainsDb = FloatArray(STUDIO_EQ_FREQUENCIES_HZ.size) { 9.0f },
                preampDb = 3.0f
            )
        )
        processor.configure(androidx.media3.common.audio.AudioProcessor.AudioFormat(96000, 2, androidx.media3.common.C.ENCODING_PCM_FLOAT))
        processor.flush(androidx.media3.common.audio.AudioProcessor.StreamMetadata.DEFAULT)

        // Включаем жёсткий Bit-Perfect Direct обход для внешнего USB-ЦАП — байты обязаны пройти 1-в-1 без малейших изменений!
        processor.forceBitPerfectBypass = true
        val raw = java.nio.ByteBuffer.allocateDirect(16).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        raw.putFloat(0.1234567f)
        raw.putFloat(-0.7654321f)
        raw.putFloat(0.4242424f)
        raw.putFloat(-0.3141592f)
        raw.flip()

        val expectedBytes = ByteArray(16)
        raw.duplicate().get(expectedBytes)

        processor.queueInput(raw)
        val out = processor.output
        val actualBytes = ByteArray(out.remaining())
        out.get(actualBytes)
        org.junit.Assert.assertArrayEquals(
            "Bit-Perfect Direct mode must pass float32 Hi-Res stream bit-identically",
            expectedBytes,
            actualBytes
        )
    }
}
