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
