package com.myplayer.app

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class ZombieShooterAndroidSmokeTest {

    private class FakeSharedPreferences : SharedPreferences {
        private val store = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = store.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = (store[key] as? String) ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? {
            @Suppress("UNCHECKED_CAST")
            return (store[key] as? Set<String>)?.toMutableSet() ?: defValues
        }

        override fun getInt(key: String?, defValue: Int): Int = (store[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (store[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (store[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (store[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = store.containsKey(key)
        override fun edit(): SharedPreferences.Editor = FakeEditor()
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private inner class FakeEditor : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false
            private val removeMarker = Any()

            override fun putString(key: String?, value: String?) = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?) =
                apply { if (key != null) pending[key] = values?.toSet() }
            override fun putInt(key: String?, value: Int) = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long) = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float) = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?) = apply { if (key != null) pending[key] = removeMarker }
            override fun clear() = apply { clearAll = true }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun apply() {
                if (clearAll) store.clear()
                for ((k, v) in pending) {
                    if (v === removeMarker) store.remove(k) else store[k] = v
                }
            }
        }
    }

    private class FakeZombieAudioSink : ZombieAudioSink {
        override var enabled: Boolean = true
        val recorded = ArrayList<ZombieSoundEvent>()

        override fun play(event: ZombieSoundEvent) {
            if (enabled) recorded.add(event)
        }
    }

    private fun findRawResDir(): File {
        val candidates = listOf(
            File("shared/src/androidMain/res/raw"),
            File("../shared/src/androidMain/res/raw"),
            File("../../shared/src/androidMain/res/raw")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate shared/src/androidMain/res/raw from ${File(".").absolutePath}")
    }

    private fun u16le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun u32le(bytes: ByteArray, offset: Int): Int =
        u16le(bytes, offset) or (u16le(bytes, offset + 2) shl 16)

    @Test
    fun allTwentyWavSfxAssetsExistOnDiskWithValid16BitPcmRiffWaveHeaders() {
        val rawDir = findRawResDir()
        assertEquals(20, ZombieSoundEvent.entries.size)

        for (event in ZombieSoundEvent.entries) {
            val file = File(rawDir, "${event.sfxResName}.wav")
            assertTrue("Missing SFX asset ${file.absolutePath}", file.isFile)
            val bytes = file.readBytes()
            assertTrue("Empty WAV asset ${file.name}", bytes.size > 44)
            assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
            assertEquals("WAVE", String(bytes, 8, 4, Charsets.US_ASCII))

            var pos = 12
            var foundFmt = false
            var foundData = false
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val size = u32le(bytes, pos + 4)
                val body = pos + 8
                if (id == "fmt " && body + 16 <= bytes.size) {
                    foundFmt = true
                    assertEquals("${file.name} audioFormat must be PCM (1)", 1, u16le(bytes, body))
                    val channels = u16le(bytes, body + 2)
                    assertTrue("${file.name} invalid channels=$channels", channels in 1..2)
                    assertEquals("${file.name} sampleRate", 44100, u32le(bytes, body + 4))
                    assertEquals("${file.name} bitsPerSample", 16, u16le(bytes, body + 14))
                } else if (id == "data") {
                    foundData = true
                    assertTrue("${file.name} empty data chunk", size > 0)
                }
                pos += 8 + size + (size and 1)
            }
            assertTrue("Missing fmt chunk in ${file.name}", foundFmt)
            assertTrue("Missing data chunk in ${file.name}", foundData)
        }
    }

    @Test
    fun engineMechanicsAndAudioSinkDispatchWorkOnAndroidJvmWithoutSoundPool() {
        val sink = FakeZombieAudioSink()
        val engine = ZombieShooterEngine(Random(2026))
        val loadout = ZombieLoadout(
            selectedClass = ZombieClass.ASSAULT,
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.JUPITER_SNIPER
            )
        )
        engine.startNewRun(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            loadout = loadout,
            playerName = "AndroidSmoke",
            seed = 2026
        )
        engine.zombies.clear()
        engine.autoAimEnabled = false
        engine.pointerAiming = false

        fun tick(dt: Float = 1f / 60f) {
            for (ev in engine.step(dt)) sink.play(ev)
        }

        val zombie = engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 120f, engine.playerY, hpOverride = 120f)
        engine.aimInputX = 1f
        engine.aimInputY = 0f
        engine.manualFiring = true
        repeat(45) { tick() }
        assertFalse("Target zombie should be killed", zombie in engine.zombies)
        assertTrue(engine.score > 0)
        assertTrue(engine.killsThisRun >= 1)

        // Trigger auto-reload on last bullet
        engine.giveAmmo(1, mag = 1, reserve = 20)
        engine.localPlayer.fireCooldown = 0f
        tick()
        engine.manualFiring = false
        assertTrue(engine.reloadTimer > 0f)

        // Pickup & solo revive -> game over
        engine.pickups.add(ZombieShooterEngine.PickupEntity(77, engine.playerX, engine.playerY, ZombiePickupKind.SHIELD))
        tick()
        assertTrue(engine.playerShield >= 40)

        val killer = engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 36f, engine.playerY, hpOverride = 500f)
        engine.localPlayer.shield = 0
        engine.localPlayer.hp = 1
        tick() // windup begins; touch alone must not instant-kill before strike
        assertEquals(1, engine.playerHp)
        repeat(60) { if (engine.localPlayer.emergencyReviveAvailable) tick() } // emergency revive on strike
        assertFalse(engine.localPlayer.emergencyReviveAvailable)
        assertEquals(ZombieGameStatus.RUNNING, engine.status)

        engine.localPlayer.invulnTimer = 0f
        engine.localPlayer.shield = 0
        engine.localPlayer.hp = 1
        killer.x = engine.playerX + 36f
        killer.y = engine.playerY
        killer.vx = 0f
        killer.vy = 0f
        killer.attackPhase = ZombieAttackPhase.IDLE
        killer.attackKind = ZombieAttackKind.NONE
        killer.attackTimer = 0f
        killer.attackHitDealt = false
        killer.meleeCooldown = 0f
        repeat(60) { if (engine.status != ZombieGameStatus.GAME_OVER) tick() } // lethal hit -> GAME_OVER
        assertEquals(ZombieGameStatus.GAME_OVER, engine.status)

        assertTrue(ZombieSoundEvent.SHOT_RIFLE in sink.recorded)
        assertTrue(ZombieSoundEvent.HIT in sink.recorded)
        assertTrue(ZombieSoundEvent.KILL in sink.recorded)
        assertTrue(ZombieSoundEvent.RELOAD in sink.recorded)
        assertTrue(ZombieSoundEvent.PICKUP in sink.recorded)
        assertTrue(ZombieSoundEvent.REVIVE in sink.recorded)
        assertTrue(ZombieSoundEvent.GAME_OVER in sink.recorded)
    }

    @Test
    fun profileStorePersistsProgressionRecoversCorruptJsonAndClampsBounds() {
        val prefs = FakeSharedPreferences()
        var profile = ZombiePlayerProfile(
            playerName = "DroidOne",
            credits = 2500,
            selectedClass = ZombieClass.HEAVY,
            selectedLocation = ZombieLocation.ONSLAUGHT_HELIPAD,
            unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG),
            equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, null, null)
        )
        profile = profile.grantCase(ZombieLootCase("android_smoke_case_1", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1))
        profile = requireNotNull(profile.upgradeWeapon(ZombieWeaponDef.HOTSPOT_LMG))
        profile = requireNotNull(profile.allocateSkillPoint(ZombieClass.HEAVY, 0))
        profile = profile.copy(bestScore = 44_000, bestWave = 11, totalKills = 320)

        ZombieProfileStore.save(prefs, profile)
        assertEquals(44_000, prefs.getInt(KEY_ZOMBIE_BEST_SCORE, 0))
        assertEquals(11, prefs.getInt(KEY_ZOMBIE_BEST_WAVE, 0))
        assertEquals(320, prefs.getInt(KEY_ZOMBIE_TOTAL_KILLS, 0))

        val loaded = ZombieProfileStore.load(prefs)
        assertEquals("DroidOne", loaded.playerName)
        assertEquals(ZombieClass.HEAVY, loaded.selectedClass)
        assertEquals(ZombieLocation.ONSLAUGHT_HELIPAD, loaded.selectedLocation)
        assertTrue(ZombieWeaponDef.HOTSPOT_LMG in loaded.unlockedWeapons)
        assertEquals(2, loaded.weaponLevel(ZombieWeaponDef.HOTSPOT_LMG))
        assertEquals(1, loaded.cases.size)
        assertEquals(1, loaded.skillRanksFor(ZombieClass.HEAVY)[0])
        assertEquals(44_000, loaded.bestScore)

        // Corrupt JSON recovery retains legacy stats
        prefs.edit().putString("zombie_profile_v2", "{broken").commit()
        val recovered = ZombieProfileStore.load(prefs)
        assertEquals(1, recovered.level)
        assertEquals(44_000, recovered.bestScore)
        assertEquals(11, recovered.bestWave)
        assertEquals(320, recovered.totalKills)

        // Bounds clamping
        prefs.edit()
            .putInt(KEY_ZOMBIE_BEST_SCORE, 0)
            .putString("zombie_profile_v2", """{"level":500,"credits":-100,"bestScore":999999999}""")
            .commit()
        val clamped = ZombieProfileStore.load(prefs)
        assertEquals(ZOMBIE_MAX_PLAYER_LEVEL, clamped.level)
        assertEquals(0, clamped.credits)
        assertEquals(ZOMBIE_MAX_LEADERBOARD_SCORE, clamped.bestScore)
    }

    @Test
    fun wireCodecRoundTripsLobbyInputAndSnapshotOnAndroidJvm() {
        val hello = ZombieLobbyHello("g1", "AndroidPeer", ZombieClass.MEDIC, 5, ZombieWeaponDef.MP5_KRAKEN.name, true)
        assertEquals(hello, ZombieWireCodec.decodeHello(ZombieWireCodec.encodeHello(hello)))

        val cin = ZombieClientInput(7, 250f, 340f, 0.5f, 0.9f, 1, true, false, false, true, false, false)
        val decodedCin = requireNotNull(ZombieWireCodec.decodeClientInput(ZombieWireCodec.encodeClientInput(cin)))
        assertEquals(7, decodedCin.seq)
        assertTrue(decodedCin.fire && decodedCin.skillQ)

        val snap = ZombieHostSnapshot(
            t = 4.2f,
            wave = 2,
            waveBreak = 0f,
            status = ZombieGameStatus.RUNNING,
            score = 620,
            players = listOf(
                ZombieNetPlayerSnap(
                    peerId = "host", x = 300f, y = 300f, angle = 0f,
                    hp = 120, maxHp = 120, shield = 0, downed = false,
                    bleedoutTimer = 0f, reviveProgress = 0f, slot = 1,
                    reloading = false, alive = true, kills = 8, creditsEarned = 90,
                    cls = ZombieClass.ASSAULT
                )
            ),
            zombies = listOf(ZombieNetZombieSnap(1, ZombieKind.BLOATER, 450f, 300f, 3.1f, 150f, 155f)),
            pickups = emptyList(),
            turrets = emptyList(),
            fields = emptyList(),
            barrels = listOf(ZombieNetBarrelSnap(1, intact = false, hp = 0f)),
            hazards = listOf(ZombieNetHazardSnap(ZombieShooterEngine.HazardPoolKind.ACID, 450f, 300f, 85f, 3.0f, 4.5f)),
            events = listOf(ZombieNetEvent(ZombieSoundEvent.KILL.name, 450f, 300f))
        )
        val decodedSnap = requireNotNull(ZombieWireCodec.decodeHostSnapshot(ZombieWireCodec.encodeHostSnapshot(snap)))
        assertEquals(2, decodedSnap.wave)
        assertEquals(620, decodedSnap.score)
        assertEquals(1, decodedSnap.barrels.size)
        assertFalse(decodedSnap.barrels[0].intact)
        assertEquals(1, decodedSnap.hazards.size)
        assertEquals(1, decodedSnap.events.size)
    }

    @Test
    fun mainActivityHandlesOrientationChangesWithoutRecreatingRunOrPlayer() {
        val manifest = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
            File("../app/src/main/AndroidManifest.xml")
        ).firstOrNull { it.isFile }
            ?: error("Could not locate app/src/main/AndroidManifest.xml from ${File(".").absolutePath}")
        val xml = manifest.readText()
        assertTrue("MainActivity must declare orientation in configChanges", xml.contains("orientation"))
        assertTrue("MainActivity must declare screenSize in configChanges", xml.contains("screenSize"))
        assertTrue("MainActivity must declare smallestScreenSize in configChanges", xml.contains("smallestScreenSize"))
        assertTrue("MainActivity must declare screenLayout in configChanges", xml.contains("screenLayout"))
    }
}
