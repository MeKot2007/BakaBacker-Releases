package com.myplayer.app

import android.content.Context
import android.content.res.Resources
import com.myplayer.app.compat.audio.JavaSoundAudioBackend
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ZombieShooterAudioTest {

    private class RecordingAudioSink : ZombieAudioSink {
        override var enabled: Boolean = true
        val played = ArrayList<ZombieSoundEvent>()
        var released = false

        override fun play(event: ZombieSoundEvent) {
            if (enabled) played.add(event)
        }

        override fun release() {
            released = true
        }
    }

    private fun u16le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32le(bytes: ByteArray, offset: Int): Int =
        u16le(bytes, offset) or (u16le(bytes, offset + 2) shl 16)

    @Test
    fun allSeventeenZombieSfxResourcesOpenFromDesktopResourcesAndDecodeAs16BitPcmWav() {
        assertEquals(17, ZombieSoundEvent.entries.size)
        assertEquals(17, PlatformZombieSoundEngine.SFX_RESOURCE_MAP.size)

        val resources = Resources.instance
        val backend = JavaSoundAudioBackend()

        for (event in ZombieSoundEvent.entries) {
            val resId = assertNotNull(
                PlatformZombieSoundEngine.SFX_RESOURCE_MAP[event],
                "Missing resource mapping for $event"
            )
            assertEquals(
                resId,
                resources.getIdentifier(event.sfxResName, "raw", null),
                "Resources.getIdentifier mismatch for ${event.sfxResName}"
            )

            val bytes = resources.openRawResource(resId).use { it.readBytes() }
            assertTrue(bytes.size > 44, "WAV asset ${event.sfxResName} must be non-empty (${bytes.size} bytes)")

            // Verify canonical RIFF/WAVE 16-bit PCM header
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII), event.sfxResName)
            assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII), event.sfxResName)

            var pos = 12
            var foundFmt = false
            var foundData = false
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val size = u32le(bytes, pos + 4)
                val body = pos + 8
                if (id == "fmt " && body + 16 <= bytes.size) {
                    foundFmt = true
                    assertEquals(1, u16le(bytes, body), "${event.sfxResName} must be PCM format 1")
                    assertTrue(u16le(bytes, body + 2) in 1..2, "${event.sfxResName} channels")
                    assertEquals(44100, u32le(bytes, body + 4), "${event.sfxResName} sampleRate")
                    assertEquals(16, u16le(bytes, body + 14), "${event.sfxResName} bitsPerSample")
                } else if (id == "data") {
                    foundData = true
                    assertTrue(size > 0, "${event.sfxResName} data chunk must be non-empty")
                }
                pos += 8 + size + (size and 1)
            }
            assertTrue(foundFmt, "Missing fmt chunk in ${event.sfxResName}")
            assertTrue(foundData, "Missing data chunk in ${event.sfxResName}")

            // Verify :androidCompat WavParser + JavaSoundAudioBackend decodes cleanly
            val pcm = assertNotNull(
                backend.decodeToPcm(bytes, "${event.sfxResName}.wav"),
                "JavaSoundAudioBackend failed to decode ${event.sfxResName}"
            )
            pcm.use { src ->
                assertEquals(44100, src.sampleRate)
                assertTrue(src.frameCount > 0L)
                val buf = ShortArray(256 * src.channels)
                assertTrue(src.readInterleaved(buf, 0, 256) > 0)
            }
        }
    }

    @Test
    fun platformZombieSoundEngineLoadsAllSamplesAndPlaysWithoutThrowingUnderSkipNativeAudio() {
        val engine = PlatformZombieSoundEngine(Context(), initialEnabled = true)
        try {
            assertTrue(engine.awaitReady(5000L), "SoundPool must finish loading all 17 SFX within 5s")
            assertEquals(17, engine.loadedSampleCount)
            for (event in ZombieSoundEvent.entries) {
                assertTrue(engine.isSampleLoaded(event), "Sample $event must be loaded")
            }

            // Dispatch every sound event with enabled=true and enabled=false without throwing
            for (event in ZombieSoundEvent.entries) {
                engine.play(event)
            }
            engine.enabled = false
            for (event in ZombieSoundEvent.entries) {
                engine.play(event)
            }
        } finally {
            engine.release()
        }
    }

    @Test
    fun p1AudioPrioritizesDangerMutesMidBurstAndSurvivesTenLifecycleCyclesWithoutLeak() {
        val probe = PlatformZombieSoundEngine(Context(), initialEnabled = true)
        try {
            assertEquals(3, probe.priorityFor(ZombieSoundEvent.PLAYER_HIT), "Incoming damage must have top priority")
            assertEquals(3, probe.priorityFor(ZombieSoundEvent.BOSS_ROAR), "Boss warning must have top priority")
            assertTrue(probe.priorityFor(ZombieSoundEvent.PLAYER_HIT) > probe.priorityFor(ZombieSoundEvent.SHOT_RIFLE))
            assertTrue(probe.awaitReady(5000L))
            // Mid-burst rapid fire -> mute toggle stops active streams cleanly without stalling
            repeat(12) {
                probe.play(ZombieSoundEvent.SHOT_RIFLE)
                probe.play(ZombieSoundEvent.HIT)
            }
            probe.enabled = false
            probe.play(ZombieSoundEvent.SHOT_RIFLE)
            probe.play(ZombieSoundEvent.RELOAD)
            probe.enabled = true
            probe.play(ZombieSoundEvent.DASH)
            probe.play(ZombieSoundEvent.BOSS_ROAR)
        } finally {
            probe.release()
        }

        // 10 enter/exit lifecycle cycles must not accumulate audio threads
        val threadsBefore = Thread.activeCount()
        repeat(10) {
            val cycleEngine = PlatformZombieSoundEngine(Context(), initialEnabled = true)
            assertTrue(cycleEngine.awaitReady(5000L))
            cycleEngine.play(ZombieSoundEvent.SHOT_PISTOL)
            cycleEngine.play(ZombieSoundEvent.PLAYER_HIT)
            cycleEngine.enabled = false
            cycleEngine.release()
        }
        Thread.sleep(120L)
        val threadsAfter = Thread.activeCount()
        assertTrue(
            threadsAfter <= threadsBefore + 6,
            "10 enter/exit audio cycles leaked threads: before=$threadsBefore, after=$threadsAfter"
        )
    }

    @Test
    fun engineStepEmitsCombatAndLifecycleSoundEventsIntoAudioSink() {
        val sink = RecordingAudioSink()
        val engine = ZombieShooterEngine(Random(42))
        val loadout = ZombieLoadout(
            selectedClass = ZombieClass.ASSAULT,
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.GIGAVOLT_LAUNCHER
            ),
            skillRanks = intArrayOf(0, 2, 0, 0)
        )
        engine.startNewRun(loadout = loadout, seed = 42)
        engine.zombies.clear()
        engine.autoAimEnabled = false
        engine.pointerAiming = false

        fun stepAndDispatch(dt: Float = 1f / 60f) {
            for (ev in engine.step(dt)) sink.play(ev)
        }

        // 1. Shot + Hit + Kill + Auto-Reload
        engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 120f, engine.playerY, hpOverride = 200f)
        engine.aimInputX = 1f
        engine.aimInputY = 0f
        engine.manualFiring = true
        repeat(60) { stepAndDispatch() } // hits and kills shambler
        engine.giveAmmo(1, mag = 1, reserve = 30)
        engine.localPlayer.fireCooldown = 0f
        stepAndDispatch() // fires last bullet -> auto-reload
        engine.manualFiring = false

        // 2. Pickup
        engine.pickups.add(ZombieShooterEngine.PickupEntity(100, engine.playerX, engine.playerY, ZombiePickupKind.MEDKIT))
        stepAndDispatch()

        // 3. Assault Stim-Shot (SKILL) when dropping into 1..25% HP, Player Hit, Boss Phase 2 Roar, Solo Revive, Game Over
        val shambler = engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 40f, engine.playerY, hpOverride = 500f)
        engine.localPlayer.hp = 40 // 40 - ~11 = ~29 (in 1..25% of 135 maxHp) -> triggers Stim-Shot SKILL
        repeat(30) {
            if (ZombieSoundEvent.PLAYER_HIT !in sink.played) stepAndDispatch()
        }
        engine.zombies.remove(shambler)
        engine.localPlayer.invulnTimer = 0f

        val boss = engine.spawnDebugZombie(
            ZombieKind.RIOT_SHIELD,
            engine.playerX,
            engine.playerY,
            bossType = ZombieBossType.REGURGITATOR
        )
        // Trigger boss Phase 2 roar + emergency revive
        boss.hp = boss.maxHp * 0.40f
        engine.localPlayer.hp = 1
        stepAndDispatch() // BOSS_ROAR + PLAYER_HIT + REVIVE
        engine.localPlayer.invulnTimer = 0f
        engine.localPlayer.shield = 0
        engine.localPlayer.hp = 1
        boss.x = engine.playerX + 44f
        boss.y = engine.playerY
        boss.attackCooldown = 5f
        boss.secondaryCooldown = 5f
        repeat(60) {
            if (engine.localPlayer.emergencyReviveAvailable) stepAndDispatch()
        }
        if (engine.status != ZombieGameStatus.GAME_OVER) {
            engine.localPlayer.invulnTimer = 0f
            engine.localPlayer.shield = 0
            engine.localPlayer.hp = 1
            boss.x = engine.playerX + 44f
            boss.y = engine.playerY
            boss.attackPhase = ZombieAttackPhase.IDLE
            boss.meleeCooldown = 0f
            repeat(60) {
                if (engine.status != ZombieGameStatus.GAME_OVER) stepAndDispatch()
            }
        }

        // 4. Wave clear check in fresh run
        val waveEngine = ZombieShooterEngine(Random(99))
        waveEngine.startNewRun(seed = 99)
        var safety = 0
        while (waveEngine.waveBreakTimer <= 0f && safety++ < 500) {
            waveEngine.zombies.clear()
            for (ev in waveEngine.step(0.05f)) sink.play(ev)
        }

        // 5. Manual trigger actions route DASH/SKILL
        val actionEngine = ZombieShooterEngine(Random(7))
        actionEngine.startNewRun(seed = 7)
        if (actionEngine.triggerDash()) sink.play(ZombieSoundEvent.DASH)
        if (actionEngine.triggerSkillQ()) sink.play(ZombieSoundEvent.SKILL)

        assertTrue(ZombieSoundEvent.SHOT_RIFLE in sink.played)
        assertTrue(ZombieSoundEvent.RELOAD in sink.played)
        assertTrue(ZombieSoundEvent.HIT in sink.played)
        assertTrue(ZombieSoundEvent.KILL in sink.played)
        assertTrue(ZombieSoundEvent.PICKUP in sink.played)
        assertTrue(ZombieSoundEvent.PLAYER_HIT in sink.played)
        assertTrue(ZombieSoundEvent.BOSS_ROAR in sink.played)
        assertTrue(ZombieSoundEvent.REVIVE in sink.played)
        assertTrue(ZombieSoundEvent.GAME_OVER in sink.played)
        assertTrue(ZombieSoundEvent.WAVE_CLEAR in sink.played)
        assertTrue(ZombieSoundEvent.DASH in sink.played)
        assertTrue(ZombieSoundEvent.SKILL in sink.played)

        // Disabled sink suppresses further playback
        sink.enabled = false
        val beforeCount = sink.played.size
        sink.play(ZombieSoundEvent.SHOT_PISTOL)
        assertEquals(beforeCount, sink.played.size)
        sink.release()
        assertTrue(sink.released)
        assertFalse(engine.status == ZombieGameStatus.READY)
    }
}
