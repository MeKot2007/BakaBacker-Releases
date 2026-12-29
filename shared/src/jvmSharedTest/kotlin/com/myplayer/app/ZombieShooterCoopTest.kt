package com.myplayer.app

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ZombieShooterCoopTest {

    private fun awaitCondition(timeoutMs: Long = 8000L, stepMs: Long = 20L, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return true
            Thread.sleep(stepMs)
        }
        return condition()
    }

    private fun canUseAndroidBase64(): Boolean = runCatching {
        val encoded = android.util.Base64.encodeToString(byteArrayOf(1, 2, 3), android.util.Base64.NO_WRAP)
        !encoded.isNullOrEmpty()
    }.getOrDefault(false)

    private fun findServerScript(): File? {
        val candidates = listOf(
            File("c:/Users/kotme/Downloads/baka_online_server/server.py"),
            File("../baka_online_server/server.py"),
            File("../../baka_online_server/server.py")
        )
        return candidates.firstOrNull { it.isFile }
    }

    private fun findPythonCommand(): String? {
        for (cmd in listOf("python", "python3")) {
            val ok = runCatching {
                val p = ProcessBuilder(cmd, "--version").redirectErrorStream(true).start()
                p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0
            }.getOrDefault(false)
            if (ok) return cmd
        }
        return null
    }

    @Test
    fun wireCodecRoundTripsAllLobbyInputSnapshotAndMatchEndPackets() {
        // 1. L_HELLO
        val hello = ZombieLobbyHello(
            peerId = "g1",
            name = "TetoMedic",
            cls = ZombieClass.MEDIC,
            level = 12,
            weaponId = ZombieWeaponDef.STRIPPER_SHOTGUN.name,
            ready = true
        )
        val helloRaw = ZombieWireCodec.encodeHello(hello)
        assertEquals("L_HELLO", ZombieWireCodec.decodePacketKind(helloRaw))
        assertEquals(hello, ZombieWireCodec.decodeHello(helloRaw))

        // 2. L_STATE
        val lobbyState = ZombieLobbyState(
            location = ZombieLocation.VACCINE_SUBWAY,
            difficulty = ZombieDifficulty.NIGHTMARE,
            started = false,
            players = listOf(
                ZombieLobbyPeer("host", "Host", ZombieClass.ASSAULT, 15, ZombieWeaponDef.MIXMASTER_AR, ready = true, isHost = true),
                ZombieLobbyPeer("g1", "TetoMedic", ZombieClass.MEDIC, 12, ZombieWeaponDef.STRIPPER_SHOTGUN, ready = true, isHost = false)
            )
        )
        val stateRaw = ZombieWireCodec.encodeLobbyState(lobbyState)
        assertEquals("L_STATE", ZombieWireCodec.decodePacketKind(stateRaw))
        assertEquals(lobbyState, ZombieWireCodec.decodeLobbyState(stateRaw))

        // 3. L_START
        val start = ZombieMatchStart(seed = 987654321L, location = ZombieLocation.ONSLAUGHT_HELIPAD, difficulty = ZombieDifficulty.HARD)
        val startRaw = ZombieWireCodec.encodeMatchStart(start)
        assertEquals("L_START", ZombieWireCodec.decodePacketKind(startRaw))
        assertEquals(start, ZombieWireCodec.decodeMatchStart(startRaw))

        // 4. C_IN
        val cin = ZombieClientInput(
            seq = 42,
            x = 320.5f,
            y = 410.2f,
            angle = 1.57f,
            moveMag = 0.85f,
            slot = 2,
            fire = true,
            reload = false,
            dash = true,
            skillQ = true,
            skillE = false,
            interact = true
        )
        val cinRaw = ZombieWireCodec.encodeClientInput(cin)
        assertEquals("C_IN", ZombieWireCodec.decodePacketKind(cinRaw))
        val cinDecoded = assertNotNull(ZombieWireCodec.decodeClientInput(cinRaw))
        assertEquals(cin.seq, cinDecoded.seq)
        assertEquals(cin.x, cinDecoded.x, 0.1f)
        assertEquals(cin.y, cinDecoded.y, 0.1f)
        assertEquals(cin.angle, cinDecoded.angle, 0.02f)
        assertEquals(cin.slot, cinDecoded.slot)
        assertEquals(cin.fire, cinDecoded.fire)
        assertEquals(cin.dash, cinDecoded.dash)
        assertEquals(cin.skillQ, cinDecoded.skillQ)
        assertEquals(cin.interact, cinDecoded.interact)
        val throwInput = cin.copy(skillE = true, aimDist = 140f, skillAngle = -0.75f)
        val thrown = assertNotNull(ZombieWireCodec.decodeClientInput(ZombieWireCodec.encodeClientInput(throwInput)))
        assertEquals(-0.75f, thrown.skillAngle)
        assertEquals(140f, thrown.aimDist)

        // 5. H_SNAP (players, zombies/boss/elite, pickups, turrets, fields, br barrels, hz hazard pools, ev events)
        val snap = ZombieHostSnapshot(
            t = 12.45f,
            wave = 5,
            waveBreak = 0.5f,
            status = ZombieGameStatus.RUNNING,
            score = 4560,
            grenades = listOf(ZombieShooterEngine.FragGrenade(510f, 410f, 125f, -260f, 0.23f, 1, 145f)),
            players = listOf(
                ZombieNetPlayerSnap(
                    peerId = "host", x = 500f, y = 400f, angle = 0.5f,
                    hp = 110, maxHp = 120, shield = 30, downed = false,
                    bleedoutTimer = 0f, reviveProgress = 0f, slot = 1,
                    reloading = true, alive = true, kills = 14, creditsEarned = 320,
                    cls = ZombieClass.ASSAULT, magAmmo = 18, reserveAmmo = 120,
                    xpEarned = 240, skillQCd = 4.2f, skillECd = 1.5f, dashCd = 0.8f
                ),
                ZombieNetPlayerSnap(
                    peerId = "g1", x = 530f, y = 420f, angle = -1.2f,
                    hp = 0, maxHp = 110, shield = 0, downed = true,
                    bleedoutTimer = 13.4f, reviveProgress = 0.65f, slot = 0,
                    reloading = false, alive = true, kills = 9, creditsEarned = 210,
                    cls = ZombieClass.MEDIC, magAmmo = 12, reserveAmmo = -1,
                    xpEarned = 180, skillQCd = 0f, skillECd = 6.0f, dashCd = 0f
                )
            ),
            zombies = listOf(
                ZombieNetZombieSnap(
                    id = 10, kind = ZombieKind.RIOT_SHIELD, x = 700f, y = 450f, angle = 3.1f,
                    hp = 620.5f, maxHp = 1250f, bossType = ZombieBossType.REGURGITATOR, eliteMod = ZombieEliteMod.NONE
                ),
                ZombieNetZombieSnap(
                    id = 11, kind = ZombieKind.BLOATER, x = 620f, y = 380f, angle = 2.0f,
                    hp = 140f, maxHp = 240f, bossType = null, eliteMod = ZombieEliteMod.FRENZIED
                )
            ),
            pickups = listOf(ZombieNetPickupSnap(3, ZombiePickupKind.STRONGBOX, 410f, 390f)),
            turrets = listOf(ZombieNetTurretSnap(430f, 430f, 0.75f, 8.2f, 10f)),
            fields = listOf(ZombieNetFieldSnap(ZombieShooterEngine.ActiveFieldKind.HEALING_FIELD, 515f, 410f, 110f, 3.5f, 5f)),
            barrels = listOf(
                ZombieNetBarrelSnap(1, intact = true, hp = 45f),
                ZombieNetBarrelSnap(2, intact = false, hp = 0f)
            ),
            hazards = listOf(
                ZombieNetHazardSnap(ZombieShooterEngine.HazardPoolKind.ACID, 640f, 430f, 85f, 2.8f, 4.5f)
            ),
            events = listOf(
                ZombieNetEvent(ZombieSoundEvent.BOSS_ROAR.name, 700f, 450f, 0, "ROAR"),
                ZombieNetEvent(ZombieSoundEvent.KILL.name, 600f, 370f)
            )
        )
        val snapRaw = ZombieWireCodec.encodeHostSnapshot(snap)
        assertEquals("H_SNAP", ZombieWireCodec.decodePacketKind(snapRaw))
        val snapDecoded = assertNotNull(ZombieWireCodec.decodeHostSnapshot(snapRaw))
        assertEquals(5, snapDecoded.wave)
        assertEquals(4560, snapDecoded.score)
        assertEquals(-260f, snapDecoded.grenades.single().vy)
        assertEquals(0.23f, snapDecoded.grenades.single().age, 0.01f)
        assertEquals(0f, snapDecoded.grenades.single().damage)
        assertEquals(2, snapDecoded.players.size)
        assertTrue(snapDecoded.players[1].downed)
        assertEquals(0.65f, snapDecoded.players[1].reviveProgress, 0.02f)
        assertEquals(ZombieBossType.REGURGITATOR, snapDecoded.zombies[0].bossType)
        assertEquals(ZombieEliteMod.FRENZIED, snapDecoded.zombies[1].eliteMod)
        assertEquals(1, snapDecoded.pickups.size)
        assertEquals(1, snapDecoded.turrets.size)
        assertEquals(1, snapDecoded.fields.size)
        assertEquals(2, snapDecoded.barrels.size)
        assertTrue(snapDecoded.barrels[0].intact)
        assertFalse(snapDecoded.barrels[1].intact)
        assertEquals(1, snapDecoded.hazards.size)
        assertEquals(ZombieShooterEngine.HazardPoolKind.ACID, snapDecoded.hazards[0].kind)
        assertEquals(2, snapDecoded.events.size)
        assertEquals(ZombieSoundEvent.BOSS_ROAR.name, snapDecoded.events[0].kind)

        // 6. H_END
        val matchEnd = ZombieMatchEnd(
            win = false,
            wave = 8,
            score = 9200,
            stats = listOf(
                ZombiePlayerMatchStat("host", "Host", ZombieClass.ASSAULT, 55, 9, 410, 820),
                ZombiePlayerMatchStat("g1", "TetoMedic", ZombieClass.MEDIC, 31, 4, 290, 610)
            )
        )
        val endRaw = ZombieWireCodec.encodeMatchEnd(matchEnd)
        assertEquals("H_END", ZombieWireCodec.decodePacketKind(endRaw))
        assertEquals(matchEnd, ZombieWireCodec.decodeMatchEnd(endRaw))
    }

    @Test
    fun guestSessionTransitionsToConnectionLostWhenSnapshotsGoStale() {
        val session = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(5))
        guestEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 5L,
            localLoadout = ZombieLoadout(),
            localName = "Guest",
            localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "Host", ZombieLoadout())),
            isCoop = true,
            authoritativeHost = false
        )
        session.bindEngine(guestEngine)
        // Step > 6.0s without receiving any H_SNAP -> CONNECTION_LOST
        repeat(140) {
            session.stepCoop(guestEngine, 0.05f)
        }
        assertEquals(ZombieCoopPhase.CONNECTION_LOST, session.phase)
        assertNotNull(session.statusBanner)
        session.disconnect()
    }

    @Test
    fun threePlayerCoopMatchOverLocalServerSynchronizesLobbyMatchReviveAndDisconnects() {
        if (!canUseAndroidBase64()) return
        val serverScript = findServerScript() ?: return
        val pythonCmd = findPythonCommand() ?: return

        val port = ServerSocket(0).use { it.localPort }
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_zombie_coop_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val dbFile = File(tmpDir, "test_leaderboard.db")
        val pb = ProcessBuilder(pythonCmd, serverScript.absolutePath).apply {
            redirectErrorStream(true)
            environment()["BAKA_HOST"] = "127.0.0.1"
            environment()["BAKA_PORT"] = port.toString()
            environment()["BAKA_DB_PATH"] = dbFile.absolutePath
        }
        val serverProc = pb.start()

        val addr = "127.0.0.1:$port"
        val hostSession = ZombieCoopSession(addr)
        val g1Session = ZombieCoopSession(addr)
        val g2Session = ZombieCoopSession(addr)
        val lateSession = ZombieCoopSession(addr)

        try {
            assertTrue(
                awaitCondition(timeoutMs = 8000L, stepMs = 50L) {
                    OnlineServerConfig.fetchPlayersByGame(addr, 400) != null
                },
                "Local server.py failed to listen on $addr"
            )

            val hostProfile = ZombiePlayerProfile(
                playerName = "HostAlpha",
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, null)
            )
            val g1Profile = ZombiePlayerProfile(
                playerName = "GuestMedic",
                selectedClass = ZombieClass.MEDIC,
                unlockedWeapons = setOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN),
                equippedWeapons = listOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN, null)
            )
            val g2Profile = ZombiePlayerProfile(
                playerName = "GuestHeavy",
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.GIGAVOLT_LAUNCHER),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.GIGAVOLT_LAUNCHER, null)
            )

            // 1. Host creates 3-player ZOMBIE room
            hostSession.setLocalProfile(hostProfile, ready = true)
            hostSession.connect("HostAlpha")
            hostSession.createRoom(ZombieLocation.MELTDOWN_LAB, ZombieDifficulty.HARD, maxPlayers = 3, isPublic = true)
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val code = hostSession.roomCode

            // 2. Guest 1 browses rooms and sees ZOMBIE room, then joins
            g1Session.setLocalProfile(g1Profile, ready = true)
            g1Session.connect("GuestMedic")
            assertTrue(awaitCondition { g1Session.phase == ZombieCoopPhase.BROWSING })
            g1Session.refreshRooms()
            assertTrue(awaitCondition { g1Session.rooms.any { it.code == code && it.game == "ZOMBIE" && it.maxPlayers == 3 } })
            g1Session.joinRoom(code)
            assertTrue(awaitCondition { g1Session.phase == ZombieCoopPhase.IN_LOBBY })
            g1Session.setLocalProfile(g1Profile, ready = true)

            // 3. Guest 2 joins room
            g2Session.setLocalProfile(g2Profile, ready = true)
            g2Session.connect("GuestHeavy")
            assertTrue(awaitCondition { g2Session.phase == ZombieCoopPhase.BROWSING })
            g2Session.joinRoom(code)
            assertTrue(awaitCondition { g2Session.phase == ZombieCoopPhase.IN_LOBBY })
            g2Session.setLocalProfile(g2Profile, ready = true)

            // Verify 3-player roster synchronized to all peers
            assertTrue(
                awaitCondition {
                    hostSession.lobbyPeers.size == 3 &&
                        g1Session.lobbyPeers.size == 3 &&
                        g2Session.lobbyPeers.size == 3
                },
                "Expected all 3 peers in lobbyPeers"
            )

            // 4. Host starts match (locks room)
            val hostEngine = ZombieShooterEngine(Random(4242))
            val g1Engine = ZombieShooterEngine(Random(4242))
            val g2Engine = ZombieShooterEngine(Random(4242))
            g1Session.bindEngine(g1Engine)
            g2Session.bindEngine(g2Engine)

            hostSession.startHostMatch(hostEngine, hostProfile, seed = 4242L)
            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 0.05f)
                g1Session.stepCoop(g1Engine, 0.05f)
                g2Session.stepCoop(g2Engine, 0.05f)
                val hG1 = hostEngine.players.firstOrNull { it.peerId == g1Session.localPeerId }
                hostSession.phase == ZombieCoopPhase.IN_MATCH &&
                    g1Session.phase == ZombieCoopPhase.IN_MATCH &&
                    g2Session.phase == ZombieCoopPhase.IN_MATCH &&
                    g1Engine.players.size == 3 &&
                    g2Engine.players.size == 3 &&
                    hG1 != null &&
                    kotlin.math.hypot(g1Engine.localPlayer.x - hG1.x, g1Engine.localPlayer.y - hG1.y) < 5f
            })

            // 5. Verify C_IN -> H_SNAP synchronization (guest skill Q + firing + zombie sync)
            hostEngine.zombies.clear()
            hostEngine.autoAimEnabled = false
            val hostG1Actor = hostEngine.players.first { it.peerId == g1Session.localPeerId }
            val syncedZombie = hostEngine.spawnDebugZombie(
                ZombieKind.BLOATER,
                hostG1Actor.x + 95f,
                hostG1Actor.y,
                hpOverride = 300f
            )
            g1Session.queueLocalDiscreteAction(skillQ = true)
            g1Engine.localPlayer.aimInputX = 1f
            g1Engine.localPlayer.aimInputY = 0f
            g1Engine.localPlayer.manualFiring = true

            val g1Sounds = ArrayList<ZombieSoundEvent>()
            var syncedDamageAndField = false
            for (tick in 0 until 90) {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                g1Sounds.addAll(g1Session.stepCoop(g1Engine, 1f / 60f))
                g2Session.stepCoop(g2Engine, 1f / 60f)
                val g2Zombie = g2Engine.zombies.firstOrNull { it.id == syncedZombie.id }
                if (g2Engine.activeFields.isNotEmpty() && g2Zombie != null && g2Zombie.hp < 300f) {
                    syncedDamageAndField = true
                    break
                }
                Thread.sleep(10)
            }
            g1Engine.localPlayer.manualFiring = false
            assertTrue(syncedDamageAndField, "Guest 1 input (Q + fire) must sync via Host snapshot to Guest 2")
            assertTrue(g1Sounds.isNotEmpty(), "Guest must receive discrete SFX events from H_SNAP")

            // 6. Downed & Revive sync across host and guest
            hostEngine.zombies.clear()
            val hostG2Actor = hostEngine.players.first { it.peerId == g2Session.localPeerId }
            hostG2Actor.downed = true
            hostG2Actor.bleedoutTimer = 15f
            hostG2Actor.hp = 0
            assertTrue(awaitCondition {
                hostEngine.zombies.clear()
                hostSession.stepCoop(hostEngine, 0.05f)
                g1Session.stepCoop(g1Engine, 0.05f)
                g2Session.stepCoop(g2Engine, 0.05f)
                g2Engine.localPlayer.downed
            }, "Guest 2 should observe downed state from H_SNAP")

            // Host moves local player next to downed Guest 2 to revive
            hostEngine.localPlayer.x = hostG2Actor.x
            hostEngine.localPlayer.y = hostG2Actor.y
            hostEngine.localPlayer.invulnTimer = 5f
            val reviveSounds = ArrayList<ZombieSoundEvent>()
            assertTrue(awaitCondition {
                hostEngine.zombies.clear()
                hostSession.stepCoop(hostEngine, 0.05f)
                reviveSounds.addAll(g1Session.stepCoop(g1Engine, 0.05f))
                g2Session.stepCoop(g2Engine, 0.05f)
                !hostG2Actor.downed && !g2Engine.localPlayer.downed && ZombieSoundEvent.REVIVE in reviveSounds
            }, "Revive completion must synchronize to guests")
            assertTrue(ZombieSoundEvent.REVIVE in reviveSounds)

            // 7. Guest 2 disconnects -> host removes peer and match continues for Host + Guest 1
            g2Session.disconnect()
            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 0.05f)
                g1Session.stepCoop(g1Engine, 0.05f)
                hostEngine.players.size == 2 && hostSession.statusBanner != null
            }, "Host must remove disconnected guest and continue match")
            assertEquals(ZombieCoopPhase.IN_MATCH, hostSession.phase)
            assertEquals(ZombieCoopPhase.IN_MATCH, g1Session.phase)

            // Verify locked room rejects late joiner
            lateSession.connect("LateJoiner")
            assertTrue(awaitCondition { lateSession.phase == ZombieCoopPhase.BROWSING })
            lateSession.joinRoom(code)
            assertTrue(awaitCondition { lateSession.errorText != null })

            // 8. Host disconnects -> remaining Guest 1 enters HOST_LEFT cleanly
            hostSession.disconnect()
            assertTrue(awaitCondition {
                g1Session.stepCoop(g1Engine, 0.05f)
                g1Session.phase == ZombieCoopPhase.HOST_LEFT
            }, "Remaining guest must transition to HOST_LEFT when host disconnects")
            assertNotNull(g1Session.matchEndSummary)
        } finally {
            runCatching { lateSession.disconnect() }
            runCatching { g2Session.disconnect() }
            runCatching { g1Session.disconnect() }
            runCatching { hostSession.disconnect() }
            runCatching { serverProc.destroyForcibly() }
            runCatching { serverProc.waitFor(3, TimeUnit.SECONDS) }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    @Test
    fun wireCodecHandlesNonFiniteNaNAndInfinityFloatsSafely() {
        val nonFiniteInput = ZombieClientInput(
            seq = 12,
            x = Float.NaN,
            y = Float.POSITIVE_INFINITY,
            angle = Float.NEGATIVE_INFINITY,
            moveMag = Float.NaN,
            slot = 2,
            fire = true,
            reload = false,
            dash = false,
            skillQ = false,
            skillE = false,
            interact = false
        )
        val encodedCin = ZombieWireCodec.encodeClientInput(nonFiniteInput)
        val decodedCin = assertNotNull(ZombieWireCodec.decodeClientInput(encodedCin))
        assertTrue(decodedCin.x.isFinite() && decodedCin.y.isFinite())
        assertTrue(decodedCin.angle.isFinite() && decodedCin.moveMag.isFinite())

        val rawBadCin = """{"k":"C_IN","seq":13,"x":"NaN","y":"Infinity","ang":"-Infinity","mv":"NaN","wpn":2,"fire":true}"""
        val decodedBadCin = assertNotNull(ZombieWireCodec.decodeClientInput(rawBadCin))
        assertEquals(0f, decodedBadCin.x)
        assertEquals(0f, decodedBadCin.y)
        assertEquals(0f, decodedBadCin.angle)
        assertEquals(0f, decodedBadCin.moveMag)

        val nonFiniteSnap = ZombieHostSnapshot(
            t = Float.NaN,
            wave = 3,
            waveBreak = Float.POSITIVE_INFINITY,
            status = ZombieGameStatus.RUNNING,
            score = 500,
            players = listOf(
                ZombieNetPlayerSnap(
                    peerId = "host", x = Float.NaN, y = Float.NEGATIVE_INFINITY, angle = Float.POSITIVE_INFINITY,
                    hp = 100, maxHp = 120, shield = 0, downed = false,
                    bleedoutTimer = Float.NaN, reviveProgress = Float.POSITIVE_INFINITY,
                    slot = 2, reloading = false, alive = true, kills = 1, creditsEarned = 10,
                    cls = ZombieClass.ASSAULT, skillQCd = Float.NaN, skillECd = Float.POSITIVE_INFINITY, dashCd = Float.NEGATIVE_INFINITY
                )
            ),
            zombies = listOf(
                ZombieNetZombieSnap(1, ZombieKind.SHAMBLER, Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, Float.POSITIVE_INFINITY)
            ),
            pickups = listOf(ZombieNetPickupSnap(1, ZombiePickupKind.MEDKIT, Float.NaN, Float.NEGATIVE_INFINITY)),
            turrets = listOf(ZombieNetTurretSnap(Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, Float.POSITIVE_INFINITY)),
            fields = listOf(ZombieNetFieldSnap(ZombieShooterEngine.ActiveFieldKind.HEALING_FIELD, Float.NaN, 100f, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN)),
            barrels = listOf(ZombieNetBarrelSnap(1, true, Float.NaN)),
            hazards = listOf(ZombieNetHazardSnap(ZombieShooterEngine.HazardPoolKind.ACID, Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, Float.NaN, Float.NaN)),
            events = listOf(ZombieNetEvent("KILL", Float.NaN, Float.POSITIVE_INFINITY))
        )
        val encodedSnap = ZombieWireCodec.encodeHostSnapshot(nonFiniteSnap)
        val decodedSnap = assertNotNull(ZombieWireCodec.decodeHostSnapshot(encodedSnap))
        assertTrue(decodedSnap.t.isFinite() && decodedSnap.waveBreak.isFinite())
        assertTrue(decodedSnap.players[0].x.isFinite() && decodedSnap.players[0].y.isFinite())
        assertTrue(decodedSnap.zombies[0].hp.isFinite() && decodedSnap.zombies[0].maxHp >= 1f)

        val rawBadSnap = """
            {
              "k":"H_SNAP","t":"NaN","w":4,"wb":"Infinity","st":"RUNNING","sc":100,
              "ps":[["host","NaN","Infinity","-Infinity",100,120,0,0,"NaN","Infinity",2,0,1,0,0,0,10,50,0,"NaN","Infinity","-Infinity"]],
              "zs":[[1,0,"NaN","Infinity","NaN","NaN","Infinity",-1,0]],
              "pk":[[1,0,"NaN","Infinity"]],
              "tr":[["NaN","Infinity","NaN","NaN","Infinity"]],
              "fl":[[0,"NaN","Infinity","NaN","NaN","Infinity"]],
              "br":[[1,1,"NaN"]],
              "hz":[[0,"NaN","Infinity","NaN","NaN","Infinity"]],
              "ev":[["KILL","NaN","Infinity",0,""]]
            }
        """.trimIndent()
        val decodedBadSnap = assertNotNull(ZombieWireCodec.decodeHostSnapshot(rawBadSnap))
        assertTrue(decodedBadSnap.t.isFinite() && decodedBadSnap.waveBreak.isFinite())
        assertTrue(decodedBadSnap.players[0].x.isFinite() && decodedBadSnap.players[0].reviveProgress.isFinite())
        assertTrue(decodedBadSnap.zombies[0].x.isFinite() && decodedBadSnap.zombies[0].maxHp >= 1f)
        assertTrue(decodedBadSnap.turrets[0].maxLife >= 0.1f)
        assertTrue(decodedBadSnap.fields[0].maxLife >= 0.1f)
        assertTrue(decodedBadSnap.hazards[0].maxLife >= 0.1f)
    }

    @Test
    fun fourPlayerCoopMatchMiddleGuestDisconnectPreservesSlot2ActionsAndSync() {
        if (!canUseAndroidBase64()) return
        val serverScript = findServerScript() ?: return
        val pythonCmd = findPythonCommand() ?: return

        val port = ServerSocket(0).use { it.localPort }
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_zombie_coop4_test_${System.nanoTime()}").apply {
            mkdirs()
        }
        val dbFile = File(tmpDir, "test4_leaderboard.db")
        val pb = ProcessBuilder(pythonCmd, serverScript.absolutePath).apply {
            redirectErrorStream(true)
            environment()["BAKA_HOST"] = "127.0.0.1"
            environment()["BAKA_PORT"] = port.toString()
            environment()["BAKA_DB_PATH"] = dbFile.absolutePath
        }
        val serverProc = pb.start()

        val addr = "127.0.0.1:$port"
        val hostSession = ZombieCoopSession(addr)
        val g1Session = ZombieCoopSession(addr)
        val g2Session = ZombieCoopSession(addr)
        val g3Session = ZombieCoopSession(addr)

        try {
            assertTrue(
                awaitCondition(timeoutMs = 8000L, stepMs = 50L) {
                    OnlineServerConfig.fetchPlayersByGame(addr, 400) != null
                }
            )

            val hostProfile = ZombiePlayerProfile(
                playerName = "Host4",
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, null)
            )
            val g1Profile = ZombiePlayerProfile(
                playerName = "MidG1",
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, null, null)
            )
            val g2Profile = ZombiePlayerProfile(
                playerName = "Slot2Medic",
                selectedClass = ZombieClass.MEDIC,
                unlockedWeapons = setOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN, ZombieWeaponDef.SCALPEL_FLECHETTE),
                equippedWeapons = listOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN, ZombieWeaponDef.SCALPEL_FLECHETTE)
            )
            val g3Profile = ZombiePlayerProfile(
                playerName = "TailG3",
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.VALKYRIE_CARBINE),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.VALKYRIE_CARBINE, null)
            )

            hostSession.setLocalProfile(hostProfile, ready = true)
            hostSession.connect("Host4")
            hostSession.createRoom(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, maxPlayers = 4, isPublic = true)
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val code = hostSession.roomCode

            listOf(
                g1Session to (g1Profile to "MidG1"),
                g2Session to (g2Profile to "Slot2Medic"),
                g3Session to (g3Profile to "TailG3")
            ).forEach { (sess, pair) ->
                sess.setLocalProfile(pair.first, ready = true)
                sess.connect(pair.second)
                assertTrue(awaitCondition { sess.phase == ZombieCoopPhase.BROWSING })
                sess.joinRoom(code)
                assertTrue(awaitCondition { sess.phase == ZombieCoopPhase.IN_LOBBY })
                sess.setLocalProfile(pair.first, ready = true)
            }

            assertTrue(awaitCondition {
                hostSession.lobbyPeers.size == 4 &&
                    g2Session.lobbyPeers.size == 4 &&
                    g3Session.lobbyPeers.size == 4
            })

            val hostEngine = ZombieShooterEngine(Random(707))
            val g1Engine = ZombieShooterEngine(Random(707))
            val g2Engine = ZombieShooterEngine(Random(707))
            val g3Engine = ZombieShooterEngine(Random(707))
            g1Session.bindEngine(g1Engine)
            g2Session.bindEngine(g2Engine)
            g3Session.bindEngine(g3Engine)

            hostSession.startHostMatch(hostEngine, hostProfile, seed = 707L)
            assertTrue(
                awaitCondition {
                    hostSession.stepCoop(hostEngine, 0.05f)
                    g1Session.stepCoop(g1Engine, 0.05f)
                    g2Session.stepCoop(g2Engine, 0.05f)
                    g3Session.stepCoop(g3Engine, 0.05f)
                    val hG2 = hostEngine.players.firstOrNull { it.peerId == g2Session.localPeerId }
                    hostEngine.players.size == 4 &&
                        g2Engine.players.size == 4 &&
                        g3Engine.players.size == 4 &&
                        hG2 != null &&
                        kotlin.math.hypot(g2Engine.localPlayer.x - hG2.x, g2Engine.localPlayer.y - hG2.y) < 5f
                },
                "4P match start sync failed: host=${hostEngine.players.size} g1=${g1Engine.players.size}/${g1Session.phase} g2=${g2Engine.players.size}/${g2Session.phase} g3=${g3Engine.players.size}/${g3Session.phase}"
            )

            // Disconnect middle guest g1 mid-match!
            g1Session.disconnect()
            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 0.05f)
                g2Session.stepCoop(g2Engine, 0.05f)
                g3Session.stepCoop(g3Engine, 0.05f)
                val hG2 = hostEngine.players.firstOrNull { it.peerId == g2Session.localPeerId }
                hostEngine.players.size == 3 && hG2 != null && hG2.index == 1
            }, "Removing middle peer g1 must re-index g2 to index 1")

            // g2 switches to slot 2 (SCALPEL_FLECHETTE), fires, reloads, and triggers skillQ after g1 left
            hostEngine.zombies.clear()
            hostEngine.autoAimEnabled = false
            val hostG2Actor = hostEngine.players.first { it.peerId == g2Session.localPeerId }
            val target = hostEngine.spawnDebugZombie(ZombieKind.BLOATER, hostG2Actor.x + 110f, hostG2Actor.y, hpOverride = 90f)

            assertTrue(g2Engine.selectSlot(2))
            assertEquals(ZombieWeaponDef.SCALPEL_FLECHETTE, g2Engine.currentWeapon)
            g2Engine.localPlayer.aimInputX = 1f
            g2Engine.localPlayer.aimInputY = 0f
            g2Engine.localPlayer.manualFiring = true
            g2Session.queueLocalDiscreteAction(skillQ = true)

            val g3Sounds = ArrayList<ZombieSoundEvent>()
            var slot2AndFieldSynced = false
            for (tick in 0 until 80) {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                g2Session.stepCoop(g2Engine, 1f / 60f)
                g3Sounds.addAll(g3Session.stepCoop(g3Engine, 1f / 60f))
                if (tick == 25) {
                    g2Engine.localPlayer.manualFiring = false
                    g2Session.queueLocalDiscreteAction(reload = true)
                }
                val g3SawG2 = g3Engine.players.firstOrNull { it.peerId == g2Session.localPeerId }
                if (hostG2Actor.currentSlot == 2 &&
                    g3SawG2?.currentSlot == 2 &&
                    g3Engine.activeFields.isNotEmpty() &&
                    target !in hostEngine.zombies
                ) {
                    slot2AndFieldSynced = true
                    break
                }
                Thread.sleep(10)
            }
            assertTrue(slot2AndFieldSynced, "g2 slot 2 sniper kill and skillQ field must sync via H_SNAP after g1 left")
            assertTrue(ZombieSoundEvent.SKILL in g3Sounds || ZombieSoundEvent.KILL in g3Sounds)
        } finally {
            runCatching { g3Session.disconnect() }
            runCatching { g2Session.disconnect() }
            runCatching { g1Session.disconnect() }
            runCatching { hostSession.disconnect() }
            runCatching { serverProc.destroyForcibly() }
            runCatching { serverProc.waitFor(3, TimeUnit.SECONDS) }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    @Test
    fun p2GuestDashDirectionMatchesMoveForSmallAndLargeStepsAndStationaryFallback() {
        // Контрольные данные Codex: гость (640,420), initializedPos=true, moveMag=1, angle=-pi/2, pendingDash=true, dt=1/60
        // Для targetX = 645, 655, 668 (targetY=420) dashDir ОБЯЗАН быть (1, 0), а не (0, -1)!
        val session = ZombieCoopSession("127.0.0.1:1")
        for (targetX in listOf(645f, 655f, 668f)) {
            val engine = ZombieShooterEngine(Random(91))
            engine.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 91L,
                localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
                localName = "Host",
                localPeerId = "host",
                remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Guest", ZombieLoadout(selectedClass = ZombieClass.ASSAULT))),
                isCoop = true,
                authoritativeHost = true
            )
            engine.zombies.clear()
            val guest = engine.players[1]
            guest.x = 640f
            guest.y = 420f
            val latch = ZombieCoopSession.GuestInputLatch(
                initializedPos = true,
                targetX = targetX,
                targetY = 420f,
                moveMag = 1f,
                angle = (-kotlin.math.PI / 2.0).toFloat(),
                pendingDash = true
            )
            session.applyGuestLatchOnHost(engine, guest, latch, 1f / 60f)
            assertTrue(guest.dashTimer > 0f, "Dash must trigger for targetX=$targetX")
            assertEquals(1f, guest.dashDirX, 0.01f, "targetX=$targetX must dash right (1,0), got (${guest.dashDirX},${guest.dashDirY})")
            assertEquals(0f, guest.dashDirY, 0.01f, "targetX=$targetX must dash right (1,0), got (${guest.dashDirX},${guest.dashDirY})")
        }

        // Без движения (moveMag=0, target == actor) рывок идёт по углу взгляда (0, -1)
        val stationaryEngine = ZombieShooterEngine(Random(91))
        stationaryEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 91L,
            localLoadout = ZombieLoadout(),
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Guest", ZombieLoadout())),
            isCoop = true,
            authoritativeHost = true
        )
        stationaryEngine.zombies.clear()
        val guest = stationaryEngine.players[1]
        guest.x = 640f
        guest.y = 420f
        val restLatch = ZombieCoopSession.GuestInputLatch(
            initializedPos = true,
            targetX = 640f,
            targetY = 420f,
            moveMag = 0f,
            angle = (-kotlin.math.PI / 2.0).toFloat(),
            pendingDash = true
        )
        session.applyGuestLatchOnHost(stationaryEngine, guest, restLatch, 1f / 60f)
        assertTrue(guest.dashTimer > 0f)
        assertEquals(0f, guest.dashDirX, 0.01f)
        assertEquals(-1f, guest.dashDirY, 0.01f)
    }

    @Test
    fun p2GuestSkillEAimDistanceMatchesCursorAndBackwardCompatibleWithoutAdField() {
        val session = ZombieCoopSession("127.0.0.1:1")
        val engine = ZombieShooterEngine(Random(77))
        engine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 77L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Guest", ZombieLoadout(selectedClass = ZombieClass.MEDIC))),
            isCoop = true,
            authoritativeHost = true
        )
        engine.zombies.clear()
        val guest = engine.players[1]
        guest.x = 400f
        guest.y = 430f

        // Медик бросает крио-бомбу на точную дистанцию aimDist=65px -> задевает близкую цель, не достаёт 260px
        val nearZombie = engine.spawnDebugZombie(ZombieKind.BLOATER, 465f, 430f, hpOverride = 500f)
        val farZombie = engine.spawnDebugZombie(ZombieKind.BLOATER, 660f, 430f, hpOverride = 500f)

        val latch = ZombieCoopSession.GuestInputLatch(
            initializedPos = true,
            targetX = 400f,
            targetY = 430f,
            angle = 3.14f,
            skillAngle = 0f,
            aimDist = 65f,
            pendingSkillE = true
        )
        session.applyGuestLatchOnHost(engine, guest, latch, 1f / 60f)
        assertTrue(nearZombie.cryoTimer > 1f, "Medic Cryo-Bomb aimed at 65px must chill near zombie")
        assertEquals(0f, farZombie.cryoTimer, 0.01f, "Medic Cryo-Bomb aimed at 65px must not reach 260px zombie")

        // Старый пакет без поля "ad" декодируется с aimDist=0f (полная совместимость)
        val legacyRaw = """{"k":"C_IN","seq":5,"x":400,"y":430,"ang":0,"mv":0,"wpn":0,"fire":false,"reload":false,"dash":false,"skQ":false,"skE":true,"rev":false}"""
        val decoded = assertNotNull(ZombieWireCodec.decodeClientInput(legacyRaw))
        assertEquals(0f, decoded.aimDist, 0.001f)
    }

    @Test
    fun p2DelayedCoalescedAndDuplicateClientInputDeliversDiscreteActionExactlyOnce() {
        val hostSession = ZombieCoopSession("127.0.0.1:1")
        val hostEngine = ZombieShooterEngine(Random(88))
        hostEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 88L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "Host",
            localPeerId = "host",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Guest", ZombieLoadout(selectedClass = ZombieClass.ASSAULT))),
            isCoop = true,
            authoritativeHost = true
        )
        hostEngine.zombies.clear()
        hostSession.bindEngine(hostEngine)
        hostSession.setHostModeForTest(true, "host")

        // Сценарий задержанной отправки: коалесированный пустой пакет seq=3 приходит РАНЬШЕ дискретного seq=2 (dash=true),
        // а затем приходит дубликат seq=2. Итог: ровно 1 рывок!
        val emptySeq3 = ZombieWireCodec.encodeClientInput(
            ZombieClientInput(seq = 3, x = 660f, y = 420f, angle = 0f, moveMag = 1f, slot = 0, fire = false, reload = false, dash = false, skillQ = false, skillE = false, interact = false)
        )
        val discreteDashSeq2 = ZombieWireCodec.encodeClientInput(
            ZombieClientInput(seq = 2, x = 650f, y = 420f, angle = 0f, moveMag = 1f, slot = 0, fire = false, reload = false, dash = true, skillQ = false, skillE = false, interact = false)
        )

        hostSession.dispatchWireForTest("g1", emptySeq3)
        hostSession.dispatchWireForTest("g1", discreteDashSeq2)
        hostSession.stepCoop(hostEngine, 1f / 60f)
        val guest = hostEngine.players[1]
        assertTrue(guest.dashTimer > 0f, "Discrete dash must survive out-of-order coalesced empty input")

        // Сбрасываем кулдаун и шлём дубликат seq=2 -> не должен вызвать второй рывок!
        guest.dashTimer = 0f
        guest.dashCooldownTimer = 0f
        hostSession.dispatchWireForTest("g1", discreteDashSeq2)
        hostSession.stepCoop(hostEngine, 1f / 60f)
        assertEquals(0f, guest.dashTimer, 0.001f, "Duplicate discrete seq=2 must NOT trigger a second dash")
    }

    @Test
    fun p2GuestAutoAimUsesSharedLineOfSightRule() {
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(95))
        guestEngine.configureMatch(
            location = ZombieLocation.MELTDOWN_LAB,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 95L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "Guest",
            localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "Host", ZombieLoadout())),
            isCoop = true,
            authoritativeHost = false
        )
        guestEngine.zombies.clear()
        guestEngine.autoAimEnabled = true
        guestEngine.pointerAiming = false
        guestEngine.localPlayer.x = 500f
        guestEngine.localPlayer.y = 430f
        guestEngine.localPlayer.angle = 0f
        // Зомби за реактором (585..695, 375..485) не должен перехватывать прицел гостя
        guestEngine.spawnDebugZombie(ZombieKind.BLOATER, 730f, 430f, hpOverride = 400f)
        // Видимый зомби сверху (500, 180) должен стать целью гостя (angle ≈ -pi/2)
        guestEngine.spawnDebugZombie(ZombieKind.BLOATER, 500f, 180f, hpOverride = 400f)

        guestSession.bindEngine(guestEngine)
        guestSession.setHostModeForTest(false, "g1")
        guestSession.stepCoop(guestEngine, 1f / 60f)
        assertTrue(
            kotlin.math.abs(guestEngine.localPlayer.angle + kotlin.math.PI / 2.0) < 0.2,
            "Guest auto-aim must aim at visible top enemy (-pi/2), got ${guestEngine.localPlayer.angle}"
        )
    }

    @Test
    fun meleeAttackSnapshotSyncHandlesDelayDropDuplicateAndLegacyFormat() {
        // 1. Round-trip опциональных полей атаки + обратная совместимость со старым 9-элементным снимком
        val snapWithAttack = ZombieHostSnapshot(
            t = 1.50f, wave = 1, waveBreak = 0f, status = ZombieGameStatus.RUNNING, score = 0,
            players = listOf(
                ZombieNetPlayerSnap("host", 600f, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT),
                ZombieNetPlayerSnap("g1", 650f, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT)
            ),
            zombies = listOf(
                ZombieNetZombieSnap(
                    id = 7, kind = ZombieKind.SHAMBLER, x = 640f, y = 430f, angle = 3.14f, hp = 65f, maxHp = 65f,
                    attackPhase = ZombieAttackPhase.WINDUP, attackKind = ZombieAttackKind.SHAMBLER_SWIPE,
                    attackCycleId = 3, attackSide = 1, attackTimer = 0.14f
                ),
                ZombieNetZombieSnap(id = 8, kind = ZombieKind.RUNNER, x = 800f, y = 430f, angle = 0f, hp = 42f, maxHp = 42f)
            ),
            pickups = emptyList(), turrets = emptyList(), fields = emptyList(), barrels = emptyList(), hazards = emptyList(), events = emptyList()
        )
        val encoded = ZombieWireCodec.encodeHostSnapshot(snapWithAttack)
        val decoded = assertNotNull(ZombieWireCodec.decodeHostSnapshot(encoded))
        assertEquals(ZombieAttackPhase.WINDUP, decoded.zombies[0].attackPhase)
        assertEquals(ZombieAttackKind.SHAMBLER_SWIPE, decoded.zombies[0].attackKind)
        assertEquals(3, decoded.zombies[0].attackCycleId)
        assertEquals(1, decoded.zombies[0].attackSide)
        assertEquals(0.14f, decoded.zombies[0].attackTimer, 0.02f)
        assertEquals(ZombieAttackPhase.IDLE, decoded.zombies[1].attackPhase)
        assertEquals(ZombieAttackKind.NONE, decoded.zombies[1].attackKind)

        // Старый 9-элементный снимок без полей атаки декодируется безопасно
        val legacyRaw = """{"k":"H_SNAP","t":1.0,"w":1,"wb":0,"st":"RUNNING","sc":0,"ps":[],"zs":[[7,0,640,430,3.14,65,65,-1,0]],"pk":[],"tr":[],"fl":[],"br":[],"hz":[],"ev":[]}"""
        val legacyDecoded = assertNotNull(ZombieWireCodec.decodeHostSnapshot(legacyRaw))
        assertEquals(ZombieAttackPhase.IDLE, legacyDecoded.zombies[0].attackPhase)
        assertEquals(0, legacyDecoded.zombies[0].attackCycleId)

        // 2. Гость с дубликатом, задержкой и пропуском снимка STRIKE: анимация монотонна, не перезапускается, без локального урона
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(96))
        guestEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7, difficulty = ZombieDifficulty.NORMAL, seed = 96L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "Guest", localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "Host", ZombieLoadout())),
            isCoop = true, authoritativeHost = false
        )
        guestSession.bindEngine(guestEngine)
        guestSession.setHostModeForTest(false, "g1")

        // Приходит снимок WINDUP (cycle=1, timer=0.08s)
        val s1 = ZombieWireCodec.encodeHostSnapshot(
            snapWithAttack.copy(
                t = 2.00f,
                zombies = listOf(
                    ZombieNetZombieSnap(
                        id = 7, kind = ZombieKind.SHAMBLER, x = 640f, y = 430f, angle = 3.14f, hp = 65f, maxHp = 65f,
                        attackPhase = ZombieAttackPhase.WINDUP, attackKind = ZombieAttackKind.SHAMBLER_SWIPE,
                        attackCycleId = 1, attackSide = 1, attackTimer = 0.08f
                    )
                )
            )
        )
        guestSession.dispatchWireForTest("host", s1)
        guestSession.stepCoop(guestEngine, 0.05f)
        val gz = guestEngine.zombies.first { it.id == 7 }
        assertEquals(ZombieAttackPhase.WINDUP, gz.attackPhase)
        assertEquals(1, gz.attackCycleId)
        assertEquals(1, gz.attackSide)
        val timerAfterStep = gz.attackTimer
        assertTrue(timerAfterStep >= 0.12f, "Guest dt must advance attackTimer monotonically: $timerAfterStep")

        // Дубликат того же снимка s1 НЕ должен откатывать или перезапускать замах!
        guestSession.dispatchWireForTest("host", s1)
        guestSession.stepCoop(guestEngine, 0.05f)
        assertTrue(gz.attackTimer >= timerAfterStep + 0.04f, "Duplicate snapshot must NOT rewind/restart attackTimer: ${gz.attackTimer}")

        // Пропускаем снимок фазы STRIKE: локальный шаг гостя сам плавно переходит WINDUP -> STRIKE -> RECOVERY без списания HP
        val hpBefore = guestEngine.localPlayer.hp
        var sawGuestStrike = false
        repeat(8) {
            guestSession.stepCoop(guestEngine, 0.04f)
            if (gz.attackPhase == ZombieAttackPhase.STRIKE) sawGuestStrike = true
        }
        assertTrue(sawGuestStrike, "Guest must smoothly reach STRIKE by dt even if STRIKE snapshot was dropped")
        assertEquals(hpBefore, guestEngine.localPlayer.hp, "Guest must NEVER apply local melee damage; host is authoritative")

        // Задержанный старый снимок (t=2.00f < lastApplied) не откатывает фазу обратно в WINDUP
        guestSession.dispatchWireForTest("host", s1)
        guestSession.stepCoop(guestEngine, 0.02f)
        assertTrue(gz.attackPhase != ZombieAttackPhase.WINDUP, "Delayed old snapshot must NOT rewind phase back to WINDUP")
    }

    @Test
    fun wireCodecRoundTripsBulletsAndEnemyProjectilesWithLegacyFallback() {
        val snap = ZombieHostSnapshot(
            t = 4.25f,
            wave = 3,
            waveBreak = 0f,
            status = ZombieGameStatus.RUNNING,
            score = 420,
            players = emptyList(),
            zombies = emptyList(),
            pickups = emptyList(),
            turrets = emptyList(),
            fields = emptyList(),
            barrels = emptyList(),
            hazards = emptyList(),
            events = emptyList(),
            bullets = listOf(
                ZombieNetBulletSnap(310f, 420f, 820f, -140f, 3.5f, 0xFFFFE066.toInt()),
                ZombieNetBulletSnap(512f, 240f, -640f, 320f, 5.0f, 0xFF38BDF8.toInt())
            ),
            enemyProjectiles = listOf(
                ZombieNetEnemyProjSnap(700f, 500f, -260f, 90f, 7.5f, leavesAcid = true, colorArgb = 0xFF84CC16.toInt())
            )
        )
        val encoded = ZombieWireCodec.encodeHostSnapshot(snap)
        val decoded = assertNotNull(ZombieWireCodec.decodeHostSnapshot(encoded))
        assertEquals(2, decoded.bullets.size)
        assertEquals(310f, decoded.bullets[0].x, 0.5f)
        assertEquals(820f, decoded.bullets[0].vx, 1f)
        assertEquals(0xFF38BDF8.toInt(), decoded.bullets[1].colorArgb)
        assertEquals(1, decoded.enemyProjectiles.size)
        assertEquals(true, decoded.enemyProjectiles[0].leavesAcid)
        assertEquals(-260f, decoded.enemyProjectiles[0].vx, 1f)

        // Старый снимок без полей "bs"/"ep" декодируется с пустыми списками
        val legacyRaw = """{"k":"H_SNAP","t":1.5,"w":1,"wb":0,"st":"RUNNING","sc":0,"ps":[],"zs":[],"pk":[],"tr":[],"fl":[],"br":[],"hz":[],"ev":[]}"""
        val legacy = assertNotNull(ZombieWireCodec.decodeHostSnapshot(legacyRaw))
        assertTrue(legacy.bullets.isEmpty())
        assertTrue(legacy.enemyProjectiles.isEmpty())
    }

    @Test
    fun guestCombatVisualSyncReplicatesProjectilesMuzzleFlashDamagePopupsAndWaveBanner() {
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(112))
        guestEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 112L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "GuestFX",
            localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "HostFX", ZombieLoadout())),
            isCoop = true,
            authoritativeHost = false
        )
        guestSession.bindEngine(guestEngine)
        guestSession.setHostModeForTest(false, "g1")

        // Снимок 1: начальное состояние (волна 1, полный магазин, целый зомби)
        val snap1 = ZombieHostSnapshot(
            t = 1.0f, wave = 1, waveBreak = 0f, status = ZombieGameStatus.RUNNING, score = 0,
            players = listOf(
                ZombieNetPlayerSnap("host", 500f, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT, magAmmo = 12, reserveAmmo = -1),
                ZombieNetPlayerSnap("g1", 560f, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT, magAmmo = 12, reserveAmmo = -1)
            ),
            zombies = listOf(
                ZombieNetZombieSnap(10, ZombieKind.SHAMBLER, 720f, 430f, 3.14f, hp = 80f, maxHp = 80f)
            ),
            pickups = emptyList(), turrets = emptyList(), fields = emptyList(), barrels = emptyList(), hazards = emptyList(), events = emptyList()
        )
        guestSession.dispatchWireForTest("host", ZombieWireCodec.encodeHostSnapshot(snap1))
        guestSession.stepCoop(guestEngine, 1f / 60f)

        // Снимок 2: выстрел хоста (magAmmo 12 -> 11), пуля в полёте, вражеский снаряд, урон зомби (80 -> 45), смена волны 1 -> 2
        val snap2 = snap1.copy(
            t = 1.1f,
            wave = 2,
            players = listOf(
                snap1.players[0].copy(magAmmo = 11),
                snap1.players[1].copy(magAmmo = 11)
            ),
            zombies = listOf(
                snap1.zombies[0].copy(hp = 45f)
            ),
            bullets = listOf(
                ZombieNetBulletSnap(580f, 430f, 700f, 0f, 3.5f, 0xFFFFE066.toInt())
            ),
            enemyProjectiles = listOf(
                ZombieNetEnemyProjSnap(700f, 430f, -240f, 0f, 7f, leavesAcid = true, colorArgb = 0xFF84CC16.toInt())
            )
        )
        guestSession.dispatchWireForTest("host", ZombieWireCodec.encodeHostSnapshot(snap2))
        guestSession.stepCoop(guestEngine, 1f / 60f)

        assertEquals(1, guestEngine.bullets.size, "Guest must replicate active bullets from snapshot")
        assertTrue(guestEngine.bullets[0].x > 580f, "Guest visual tick must advance synced bullet")
        assertEquals(1, guestEngine.enemyProjectiles.size, "Guest must replicate active enemy projectiles")
        assertTrue(guestEngine.enemyProjectiles[0].x < 700f, "Guest visual tick must advance synced enemy projectile")
        assertTrue(guestEngine.players.any { it.muzzleFlashTimer > 0f }, "Ammo drop must trigger muzzle flash on guest")
        assertTrue(guestEngine.zombies[0].hitFlash > 0f, "Zombie HP loss must trigger hitFlash on guest")
        assertTrue(guestEngine.particles.isNotEmpty(), "Zombie HP loss must spawn blood hit particles on guest")
        assertFalse(
            guestEngine.popups.any { it.text.matches(Regex("^[+-]?\\d+!?$")) },
            "Guest must NOT spawn floating combat damage number popups: ${guestEngine.popups.map { it.text }}"
        )
        assertEquals("ВОЛНА 2", guestEngine.waveBannerText, "Wave change must set client wave banner")
    }

    @Test
    fun coopSessionReconnectsAfterDisconnectSyncsProfileBeforeJoinAndLeavesMatchCleanly() {
        if (!canUseAndroidBase64()) return
        val serverScript = findServerScript() ?: return
        val pythonCmd = findPythonCommand() ?: return

        val port = ServerSocket(0).use { it.localPort }
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_zombie_reconnect_${System.nanoTime()}").apply {
            mkdirs()
        }
        val dbFile = File(tmpDir, "test_reconnect.db")
        val pb = ProcessBuilder(pythonCmd, serverScript.absolutePath).apply {
            redirectErrorStream(true)
            environment()["BAKA_HOST"] = "127.0.0.1"
            environment()["BAKA_PORT"] = port.toString()
            environment()["BAKA_DB_PATH"] = dbFile.absolutePath
        }
        val serverProc = pb.start()

        val addr = "127.0.0.1:$port"
        val hostSession = ZombieCoopSession(addr)
        val guestSession = ZombieCoopSession(addr)

        try {
            assertTrue(
                awaitCondition(timeoutMs = 8000L, stepMs = 50L) {
                    OnlineServerConfig.fetchPlayersByGame(addr, 400) != null
                },
                "Local relay server must start"
            )

            val hostProfile = ZombiePlayerProfile(
                playerName = "HeavyHost",
                level = 9,
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, null, null)
            )
            val guestProfile = ZombiePlayerProfile(
                playerName = "MedicGuest",
                level = 8,
                selectedClass = ZombieClass.MEDIC,
                unlockedWeapons = setOf(ZombieWeaponDef.MP5_KRAKEN),
                equippedWeapons = listOf(ZombieWeaponDef.MP5_KRAKEN, null, null)
            )

            // 1. Первичное подключение, создание комнаты и полный разрыв (disconnect)
            hostSession.syncLocalProfile(hostProfile)
            hostSession.connect("HeavyHost")
            hostSession.createRoom(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, maxPlayers = 4, isPublic = true)
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val firstCode = hostSession.roomCode

            hostSession.disconnect()
            assertEquals(ZombieCoopPhase.DISCONNECTED, hostSession.phase)

            // 2. Повторное подключение на свежем сокете и создание второй комнаты
            hostSession.connect("HeavyHost")
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.BROWSING }, "Session must reconnect cleanly on fresh relay")
            hostSession.createRoom(ZombieLocation.MELTDOWN_LAB, ZombieDifficulty.HARD, maxPlayers = 4, isPublic = true)
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val secondCode = hostSession.roomCode
            assertTrue(secondCode.isNotEmpty() && secondCode != firstCode || secondCode.length == 4)

            // 3. Гость синхронизирует профиль ДО входа — хост сразу получает MEDIC Lv.8 + MP5_KRAKEN
            guestSession.syncLocalProfile(guestProfile)
            guestSession.connect("MedicGuest")
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.BROWSING })
            guestSession.joinRoom(secondCode)
            assertTrue(awaitCondition {
                hostSession.lobbyPeers.any {
                    it.name == "MedicGuest" &&
                        it.cls == ZombieClass.MEDIC &&
                        it.level == 8 &&
                        it.weapon == ZombieWeaponDef.MP5_KRAKEN
                }
            }, "Host must receive guest's pre-synced class, level and weapon without extra lobby edit: ${hostSession.lobbyPeers}")

            // 4. Старт матча и корректный выход гостя из IN_MATCH обратно в BROWSING
            val hostEngine = ZombieShooterEngine(Random(321))
            val guestEngine = ZombieShooterEngine(Random(321))
            hostSession.startHostMatch(hostEngine, hostProfile, seed = 321L)
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.IN_MATCH })
            guestSession.bindEngine(guestEngine)
            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 0.05f)
                guestSession.stepCoop(guestEngine, 0.05f)
                guestEngine.players.size == 2
            })

            guestSession.leaveRoom()
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.BROWSING }, "Guest leaveRoom from IN_MATCH must return cleanly to BROWSING")
            assertEquals("", guestSession.roomCode)
            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 0.05f)
                hostEngine.players.size == 1
            }, "Host must detect guest leaving match cleanly")
        } finally {
            runCatching { guestSession.disconnect() }
            runCatching { hostSession.disconnect() }
            runCatching { serverProc.destroyForcibly() }
            runCatching { serverProc.waitFor(3, TimeUnit.SECONDS) }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    private data class GuestSmoothnessMetrics(
        val label: String,
        val camZeroFrames: Int,
        val camTotalFrames: Int,
        val camBackwardSteps: Int,
        val camMaxBackwardPx: Float,
        val camMaxDeltaPx: Float,
        val camMeanDeltaPx: Float,
        val localBackwardSteps: Int,
        val localMaxBackwardPx: Float,
        val localMaxStepPx: Float,
        val localStopErrPx: Float,
        val remoteZeroFrames: Int,
        val remoteBackwardSteps: Int,
        val remoteMaxBackwardPx: Float,
        val remoteErrMeanPx: Float,
        val remoteErrP95Px: Float,
        val zombieZeroFrames: Int,
        val zombieBackwardSteps: Int,
        val zombieMaxBackwardPx: Float,
        val zombieErrMeanPx: Float,
        val zombieErrP95Px: Float,
        val duplicateExplosionCount: Int,
        val screenShakeAfterHalfSec: Float,
        val stepP95Ms: Double,
        val stepMaxMs: Double
    ) {
        fun formatLine(): String =
            "$label | camZero=$camZeroFrames/$camTotalFrames camBack=$camBackwardSteps(${"%.2f".format(camMaxBackwardPx)}px) " +
                "camMax/Mean=${"%.2f".format(camMaxDeltaPx)}/${"%.2f".format(camMeanDeltaPx)} | " +
                "locBack=$localBackwardSteps(${"%.2f".format(localMaxBackwardPx)}px) locMax=${"%.2f".format(localMaxStepPx)} stopErr=${"%.2f".format(localStopErrPx)} | " +
                "remZero=$remoteZeroFrames remBack=$remoteBackwardSteps(${"%.2f".format(remoteMaxBackwardPx)}px) remErrMean/P95=${"%.1f".format(remoteErrMeanPx)}/${"%.1f".format(remoteErrP95Px)} | " +
                "zZero=$zombieZeroFrames zBack=$zombieBackwardSteps(${"%.2f".format(zombieMaxBackwardPx)}px) zErrMean/P95=${"%.1f".format(zombieErrMeanPx)}/${"%.1f".format(zombieErrP95Px)} | " +
                "dupExp=$duplicateExplosionCount shakeEnd=${"%.3f".format(screenShakeAfterHalfSec)} | stepP95/Max=${"%.3f".format(stepP95Ms)}/${"%.3f".format(stepMaxMs)}ms"
    }

    private fun runGuestSmoothnessScenario(
        label: String,
        fps: Int,
        rttSec: Float,
        jitterPatternSec: FloatArray,
        dropEveryNthSnap: Int,
        injectDuplicatesAndOutOfOrder: Boolean
    ): GuestSmoothnessMetrics {
        val dt = 1f / fps
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(2026))
        guestEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 2026L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "GuestSmooth",
            localPeerId = "g1",
            remotePlayers = listOf(
                ZombieShooterEngine.RemotePlayerInit("host", "HostSmooth", ZombieLoadout(selectedClass = ZombieClass.HEAVY))
            ),
            isCoop = true,
            authoritativeHost = false
        )
        // Мобильный 16:9 viewport (800×450, zoom 1.18) -> камера шириной ~813 в мире 1280×860:
        // свободное слежение без упора в край от x=410 до x=870
        guestEngine.setCameraZoom(1.18f)
        guestEngine.setViewportSize(800f, 450f, compactPhone = true)
        guestEngine.zombies.clear()
        guestEngine.autoAimEnabled = false
        guestEngine.localPlayer.x = 430f
        guestEngine.localPlayer.y = 430f
        guestSession.bindEngine(guestEngine)
        guestSession.setHostModeForTest(false, "g1")

        // Истинная траектория на хосте:
        // - Локальный гость бежит вправо (moveInputX = 1) с t=0..1.8s (430 -> ~790), затем останавливается t=1.8..2.6s
        // - Хост бежит равномерно вправо со скоростью 180 px/s
        // - Зомби (id=100) идёт равномерно вправо со скоростью 130 px/s + 24 фоновых зомби для нагрузки
        val hostStartX = 300f
        val hostSpeed = 180f
        val zombieStartX = 280f
        val zombieSpeed = 130f

        data class DelayedSnap(val deliverAtSec: Float, val raw: String, val hostT: Float)
        val wireQueue = ArrayList<DelayedSnap>()
        val localHistory = ArrayList<Pair<Float, Float>>() // (simT, localX)

        fun buildSnapAt(hostT: Float, withExplosion: Boolean): ZombieHostSnapshot {
            // Хост видит позицию гостя с задержкой rtt/2 (пока C_IN долетит до хоста)
            val queryT = (hostT - rttSec * 0.5f).coerceAtLeast(0f)
            val hostGuestX = localHistory.lastOrNull { it.first <= queryT }?.second ?: 430f
            val hostX = (hostStartX + hostSpeed * hostT).coerceAtMost(1180f)
            val zX = (zombieStartX + zombieSpeed * hostT).coerceAtMost(1180f)
            val zombies = ArrayList<ZombieNetZombieSnap>(25)
            zombies.add(ZombieNetZombieSnap(100, ZombieKind.RUNNER, zX, 360f, 0f, 80f, 80f))
            for (k in 1..24) {
                val zx = (260f + (k % 6) * 110f + 60f * hostT).coerceAtMost(1200f)
                val zy = 140f + (k / 6) * 140f
                zombies.add(ZombieNetZombieSnap(100 + k, ZombieKind.SHAMBLER, zx, zy, 0f, 65f, 65f))
            }
            val events = if (withExplosion) {
                listOf(ZombieNetEvent(ZombieSoundEvent.EXPLOSION.name, 500f, 430f))
            } else {
                emptyList()
            }
            return ZombieHostSnapshot(
                t = hostT,
                wave = 3,
                waveBreak = 0f,
                status = ZombieGameStatus.RUNNING,
                score = 1500,
                players = listOf(
                    ZombieNetPlayerSnap("host", hostX, 500f, 0f, 165, 165, 25, false, 0f, 0f, 0, false, true, 5, 100, ZombieClass.HEAVY),
                    ZombieNetPlayerSnap("g1", hostGuestX, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 3, 80, ZombieClass.ASSAULT)
                ),
                zombies = zombies,
                pickups = emptyList(),
                turrets = emptyList(),
                fields = emptyList(),
                barrels = emptyList(),
                hazards = emptyList(),
                events = events
            )
        }

        // Начальный снимок t = 0.05s чтобы инициализировать сущности и камеру
        val initSnap = buildSnapAt(0.05f, withExplosion = false)
        guestSession.dispatchWireForTest("host", ZombieWireCodec.encodeHostSnapshot(initSnap))
        guestSession.stepCoop(guestEngine, dt)

        val moveDurationSec = 1.80f
        val totalDurationSec = 2.60f
        val totalFrames = (totalDurationSec * fps).toInt()
        val measureStartFrame = (0.35f * fps).toInt()
        val measureEndFrame = (1.65f * fps).toInt()

        var simT = 0.05f
        var nextHostSnapT = 0.10f
        var snapCounter = 0
        var prevEncodedSnap: String? = null
        var olderEncodedSnap: String? = null
        var explosionTriggered = false
        var explosionSoundCount = 0

        var prevCamX = guestEngine.cameraRect.left
        var prevLocX = guestEngine.localPlayer.x
        var prevRemX = guestEngine.players.first { it.peerId == "host" }.x
        var prevZomX = guestEngine.zombies.first { it.id == 100 }.x

        var camZero = 0
        var camTotal = 0
        var camBack = 0
        var camMaxBack = 0f
        var camMaxDelta = 0f
        var camSumDelta = 0f

        var locBack = 0
        var locMaxBack = 0f
        var locMaxStep = 0f

        var remZero = 0
        var remBack = 0
        var remMaxBack = 0f
        val remErrors = ArrayList<Float>()

        var zomZero = 0
        var zomBack = 0
        var zomMaxBack = 0f
        val zomErrors = ArrayList<Float>()

        val stepTimesMs = ArrayList<Double>(totalFrames)

        for (frame in 0 until totalFrames) {
            simT += dt
            val moving = simT < moveDurationSec
            guestEngine.localPlayer.moveInputX = if (moving) 1f else 0f
            guestEngine.localPlayer.moveInputY = 0f
            localHistory.add(simT to guestEngine.localPlayer.x)

            // Генерация 20 Гц снимков хоста с заданным RTT/джиттером/потерями/дублями
            while (nextHostSnapT <= simT) {
                snapCounter++
                val isExplosionSnap = !explosionTriggered && nextHostSnapT >= 0.60f
                val snap = buildSnapAt(nextHostSnapT, withExplosion = isExplosionSnap)
                val raw = ZombieWireCodec.encodeHostSnapshot(snap)
                if (isExplosionSnap) explosionTriggered = true
                val dropped = dropEveryNthSnap > 0 && (snapCounter % dropEveryNthSnap == 0) && !isExplosionSnap
                if (!dropped) {
                    val jitter = jitterPatternSec[(snapCounter - 1) % jitterPatternSec.size]
                    val deliverAt = (nextHostSnapT + rttSec * 0.5f + jitter).coerceAtLeast(simT)
                    wireQueue.add(DelayedSnap(deliverAt, raw, nextHostSnapT))
                    if (injectDuplicatesAndOutOfOrder && snapCounter % 5 == 0) {
                        // Дубликат текущего снимка (+12ms) и устаревший более ранний снимок (+20ms)
                        wireQueue.add(DelayedSnap(deliverAt + 0.012f, raw, nextHostSnapT))
                        olderEncodedSnap?.let { old ->
                            wireQueue.add(DelayedSnap(deliverAt + 0.020f, old, nextHostSnapT - 0.10f))
                        }
                    }
                    if (injectDuplicatesAndOutOfOrder && isExplosionSnap) {
                        // Дубликат снимка со взрывом не должен дважды сработать!
                        wireQueue.add(DelayedSnap(deliverAt + 0.015f, raw, nextHostSnapT))
                    }
                }
                olderEncodedSnap = prevEncodedSnap
                prevEncodedSnap = raw
                nextHostSnapT += 0.05f
            }

            // Доставляем созревшие пакеты на этот кадр
            val it = wireQueue.iterator()
            while (it.hasNext()) {
                val item = it.next()
                if (item.deliverAtSec <= simT) {
                    guestSession.dispatchWireForTest("host", item.raw)
                    it.remove()
                }
            }

            val t0 = System.nanoTime()
            val sounds = guestSession.stepCoop(guestEngine, dt)
            stepTimesMs.add((System.nanoTime() - t0) / 1_000_000.0)
            for (s in sounds) {
                if (s == ZombieSoundEvent.EXPLOSION) explosionSoundCount++
            }

            val curCamX = guestEngine.cameraRect.left
            val curLocX = guestEngine.localPlayer.x
            val curRemX = guestEngine.players.first { it.peerId == "host" }.x
            val curZomX = guestEngine.zombies.first { it.id == 100 }.x

            if (frame in measureStartFrame..measureEndFrame) {
                val camD = curCamX - prevCamX
                camTotal++
                if (kotlin.math.abs(camD) < 0.05f) camZero++
                if (camD < -0.05f) {
                    camBack++
                    camMaxBack = maxOf(camMaxBack, -camD)
                }
                camMaxDelta = maxOf(camMaxDelta, kotlin.math.abs(camD))
                camSumDelta += kotlin.math.abs(camD)

                val locD = curLocX - prevLocX
                if (locD < -0.05f) {
                    locBack++
                    locMaxBack = maxOf(locMaxBack, -locD)
                }
                locMaxStep = maxOf(locMaxStep, kotlin.math.abs(locD))

                val remD = curRemX - prevRemX
                if (kotlin.math.abs(remD) < 0.05f) remZero++
                if (remD < -0.05f) {
                    remBack++
                    remMaxBack = maxOf(remMaxBack, -remD)
                }
                // Сравниваем с позицией хоста на момент доставки последнего снимка (с учётом RTT/2)
                val truthRemX = (hostStartX + hostSpeed * (simT - rttSec * 0.5f)).coerceAtMost(1180f)
                remErrors.add(kotlin.math.abs(curRemX - truthRemX))

                val zomD = curZomX - prevZomX
                if (kotlin.math.abs(zomD) < 0.05f) zomZero++
                if (zomD < -0.05f) {
                    zomBack++
                    zomMaxBack = maxOf(zomMaxBack, -zomD)
                }
                val truthZomX = (zombieStartX + zombieSpeed * (simT - rttSec * 0.5f)).coerceAtMost(1180f)
                zomErrors.add(kotlin.math.abs(curZomX - truthZomX))
            }

            prevCamX = curCamX
            prevLocX = curLocX
            prevRemX = curRemX
            prevZomX = curZomX
        }

        val finalHostGuestX = localHistory.lastOrNull { it.first <= simT - rttSec * 0.5f }?.second ?: guestEngine.localPlayer.x
        val stopErr = kotlin.math.abs(guestEngine.localPlayer.x - finalHostGuestX)
        remErrors.sort()
        zomErrors.sort()
        stepTimesMs.sort()

        return GuestSmoothnessMetrics(
            label = label,
            camZeroFrames = camZero,
            camTotalFrames = camTotal,
            camBackwardSteps = camBack,
            camMaxBackwardPx = camMaxBack,
            camMaxDeltaPx = camMaxDelta,
            camMeanDeltaPx = if (camTotal > 0) camSumDelta / camTotal else 0f,
            localBackwardSteps = locBack,
            localMaxBackwardPx = locMaxBack,
            localMaxStepPx = locMaxStep,
            localStopErrPx = stopErr,
            remoteZeroFrames = remZero,
            remoteBackwardSteps = remBack,
            remoteMaxBackwardPx = remMaxBack,
            remoteErrMeanPx = remErrors.average().toFloat(),
            remoteErrP95Px = remErrors[(remErrors.size * 95) / 100],
            zombieZeroFrames = zomZero,
            zombieBackwardSteps = zomBack,
            zombieMaxBackwardPx = zomMaxBack,
            zombieErrMeanPx = zomErrors.average().toFloat(),
            zombieErrP95Px = zomErrors[(zomErrors.size * 95) / 100],
            duplicateExplosionCount = explosionSoundCount,
            screenShakeAfterHalfSec = guestEngine.screenShake,
            stepP95Ms = stepTimesMs[(stepTimesMs.size * 95) / 100],
            stepMaxMs = stepTimesMs.last()
        )
    }

    @Test
    fun guestSmoothnessAudit60And120FpsSteadyJitterLossAndDuplicates() {
        val scenarios = listOf(
            runGuestSmoothnessScenario("60fps_steady", 60, 0.08f, floatArrayOf(0f), 0, false),
            runGuestSmoothnessScenario("120fps_steady", 120, 0.08f, floatArrayOf(0f), 0, false),
            runGuestSmoothnessScenario("60fps_jitter", 60, 0.10f, floatArrayOf(-0.015f, 0.025f, -0.010f, 0.030f), 0, false),
            runGuestSmoothnessScenario("120fps_jitter", 120, 0.10f, floatArrayOf(-0.015f, 0.025f, -0.010f, 0.030f), 0, false),
            runGuestSmoothnessScenario("60fps_loss", 60, 0.08f, floatArrayOf(0f, 0.012f), 5, false),
            runGuestSmoothnessScenario("60fps_dup_ooo", 60, 0.08f, floatArrayOf(0f, 0.010f), 0, true),
            runGuestSmoothnessScenario("120fps_dup_ooo", 120, 0.08f, floatArrayOf(0f, 0.010f), 0, true)
        )
        for (m in scenarios) {
            println("SMOOTHNESS_AUDIT: ${m.formatLine()}")
            assertEquals(0, m.camZeroFrames, "${m.label}: camera must move every frame (no 20 Hz freeze)")
            assertEquals(0, m.camBackwardSteps, "${m.label}: camera must never jump backward during steady forward walk")
            assertTrue(
                m.camMaxDeltaPx <= m.camMeanDeltaPx * 1.15f + 0.05f,
                "${m.label}: camera step must stay uniform: max=${m.camMaxDeltaPx} mean=${m.camMeanDeltaPx}"
            )
            assertEquals(0, m.localBackwardSteps, "${m.label}: local guest must not rubberband backward")
            assertTrue(m.localStopErrPx < 1.5f, "${m.label}: local guest must converge cleanly on stop: ${m.localStopErrPx}")
            assertEquals(0, m.remoteZeroFrames, "${m.label}: remote player must not stutter/freeze")
            assertEquals(0, m.remoteBackwardSteps, "${m.label}: remote player must not jump backward")
            assertEquals(0, m.zombieZeroFrames, "${m.label}: zombie must not stutter/freeze")
            assertEquals(0, m.zombieBackwardSteps, "${m.label}: zombie must not jump backward")
            assertEquals(1, m.duplicateExplosionCount, "${m.label}: one-shot explosion event must fire strictly once")
            assertTrue(m.screenShakeAfterHalfSec < 0.01f, "${m.label}: guest screenShake must decay to 0, got ${m.screenShakeAfterHalfSec}")
            assertTrue(m.remoteErrP95Px < 26f, "${m.label}: remote position P95 error too high: ${m.remoteErrP95Px}")
            assertTrue(m.zombieErrP95Px < 19f, "${m.label}: zombie position P95 error too high: ${m.zombieErrP95Px}")
        }
    }

    @Test
    fun guestDashWallCollisionAndKnockbackReconcileSmoothlyWithoutStepTeleport() {
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(3030))
        guestEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 3030L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "GuestDash",
            localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "Host", ZombieLoadout())),
            isCoop = true,
            authoritativeHost = false
        )
        guestEngine.setCameraZoom(1.18f)
        guestEngine.setViewportSize(800f, 450f, compactPhone = true)
        guestEngine.zombies.clear()
        guestEngine.autoAimEnabled = false
        guestEngine.localPlayer.x = 460f
        guestEngine.localPlayer.y = 430f
        guestSession.bindEngine(guestEngine)
        guestSession.setHostModeForTest(false, "g1")

        fun snap(t: Float, gx: Float, gy: Float, dashCd: Float = 0f): String = ZombieWireCodec.encodeHostSnapshot(
            ZombieHostSnapshot(
                t = t, wave = 1, waveBreak = 0f, status = ZombieGameStatus.RUNNING, score = 0,
                players = listOf(
                    ZombieNetPlayerSnap("host", 300f, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT),
                    ZombieNetPlayerSnap("g1", gx, gy, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT, dashCd = dashCd)
                ),
                zombies = emptyList(), pickups = emptyList(), turrets = emptyList(), fields = emptyList(),
                barrels = emptyList(), hazards = emptyList(), events = emptyList()
            )
        )

        val dt = 1f / 60f
        var hostT = 0.05f
        guestSession.dispatchWireForTest("host", snap(hostT, 460f, 430f))
        guestSession.stepCoop(guestEngine, dt)

        // 1. Локальный рывок гостя вправо без задержки управления (предсказание ~99.2px за 0.16s)
        guestEngine.localPlayer.moveInputX = 1f
        guestEngine.localPlayer.moveInputY = 0f
        guestSession.queueLocalDiscreteAction(dash = true)
        assertTrue(guestEngine.localPlayer.dashTimer > 0.1f, "Guest dash must predict immediately with zero input lag")

        val startX = guestEngine.localPlayer.x
        var prevX = startX
        var maxBackwardDuringDash = 0f
        repeat(15) { i ->
            if (i == 4) {
                // Снимок хоста приходит с задержкой (~66ms), отражая середину рывка на хосте
                hostT += 0.05f
                guestSession.dispatchWireForTest("host", snap(hostT, startX + 35f, 430f, dashCd = 1.9f))
            } else if (i == 10) {
                hostT += 0.05f
                guestSession.dispatchWireForTest("host", snap(hostT, startX + 99f, 430f, dashCd = 1.8f))
            }
            guestSession.stepCoop(guestEngine, dt)
            val dx = guestEngine.localPlayer.x - prevX
            if (dx < -0.05f) maxBackwardDuringDash = maxOf(maxBackwardDuringDash, -dx)
            prevX = guestEngine.localPlayer.x
        }
        assertEquals(0f, maxBackwardDuringDash, 0.01f, "Dash prediction + host echo must not yank guest backward")
        assertTrue(guestEngine.localPlayer.x > startX + 95f, "Predicted dash must cover full dash distance")

        // 2. Внезапное отбрасывание зомби вбок на хосте (+28px по Y): должно сгладиться за несколько кадров, без телепорта за 1 кадр
        guestEngine.localPlayer.moveInputX = 0f
        guestEngine.localPlayer.moveInputY = 0f
        val curX = guestEngine.localPlayer.x
        val pushedY = guestEngine.localPlayer.y + 28f
        hostT += 0.05f
        guestSession.dispatchWireForTest("host", snap(hostT, curX, pushedY, dashCd = 1.7f))
        var maxSingleFrameJumpY = 0f
        var prevY = guestEngine.localPlayer.y
        repeat(30) { i ->
            if (i > 0 && i % 3 == 0) {
                hostT += 0.05f
                guestSession.dispatchWireForTest("host", snap(hostT, curX, pushedY, dashCd = 1.6f))
            }
            guestSession.stepCoop(guestEngine, dt)
            maxSingleFrameJumpY = maxOf(maxSingleFrameJumpY, kotlin.math.abs(guestEngine.localPlayer.y - prevY))
            prevY = guestEngine.localPlayer.y
        }
        assertTrue(maxSingleFrameJumpY < 8f, "Knockback correction must bleed smoothly per-frame, maxJumpY=$maxSingleFrameJumpY")
        assertTrue(kotlin.math.abs(guestEngine.localPlayer.y - pushedY) < 1.5f, "Knockback position must converge to host truth")

        // 3. Проверка коллизии со стеной: рывок прямо в препятствие не пробивает стену
        val wall = guestEngine.mapLayout.obstacles.first { it.blocksBullets }
        guestEngine.localPlayer.x = (wall.x - ZombieShooterEngine.PLAYER_RADIUS - 10f).coerceAtLeast(30f)
        guestEngine.localPlayer.y = wall.y + wall.h * 0.5f
        guestEngine.localPlayer.dashCooldownTimer = 0f
        guestEngine.localPlayer.dashTimer = 0f
        guestEngine.localPlayer.moveInputX = 1f
        guestEngine.localPlayer.moveInputY = 0f
        guestSession.queueLocalDiscreteAction(dash = true)
        repeat(12) { guestSession.stepCoop(guestEngine, dt) }
        assertTrue(
            guestEngine.localPlayer.x <= wall.x - ZombieShooterEngine.PLAYER_RADIUS + 1.5f,
            "Guest predicted dash must not penetrate solid wall: x=${guestEngine.localPlayer.x} wall.x=${wall.x}"
        )
    }

    @Test
    fun liveLoopbackHostAndGuestSmoothCameraMovementAndSyncAt60Fps() {
        if (!canUseAndroidBase64()) return
        val serverScript = findServerScript() ?: return
        val pythonCmd = findPythonCommand() ?: return

        val port = ServerSocket(0).use { it.localPort }
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_zombie_smooth_loopback_${System.nanoTime()}").apply {
            mkdirs()
        }
        val dbFile = File(tmpDir, "smooth_loopback.db")
        val pb = ProcessBuilder(pythonCmd, serverScript.absolutePath).apply {
            redirectErrorStream(true)
            environment()["BAKA_HOST"] = "127.0.0.1"
            environment()["BAKA_PORT"] = port.toString()
            environment()["BAKA_DB_PATH"] = dbFile.absolutePath
        }
        val serverProc = pb.start()
        val addr = "127.0.0.1:$port"
        val hostSession = ZombieCoopSession(addr)
        val guestSession = ZombieCoopSession(addr)

        try {
            assertTrue(
                awaitCondition(timeoutMs = 8000L, stepMs = 50L) {
                    OnlineServerConfig.fetchPlayersByGame(addr, 400) != null
                },
                "Local loopback relay failed to start"
            )
            val hostProfile = ZombiePlayerProfile(
                playerName = "LoopHost",
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, null, null)
            )
            val guestProfile = ZombiePlayerProfile(
                playerName = "LoopGuest",
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, null)
            )

            hostSession.setLocalProfile(hostProfile, ready = true)
            hostSession.connect("LoopHost")
            hostSession.createRoom(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, maxPlayers = 2, isPublic = true)
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val code = hostSession.roomCode

            guestSession.setLocalProfile(guestProfile, ready = true)
            guestSession.connect("LoopGuest")
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.BROWSING })
            guestSession.joinRoom(code)
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.IN_LOBBY })
            guestSession.setLocalProfile(guestProfile, ready = true)
            assertTrue(awaitCondition { hostSession.lobbyPeers.size == 2 && guestSession.lobbyPeers.size == 2 })

            val hostEngine = ZombieShooterEngine(Random(5150))
            val guestEngine = ZombieShooterEngine(Random(5150))
            guestEngine.setCameraZoom(1.18f)
            guestEngine.setViewportSize(800f, 450f, compactPhone = true)
            guestSession.bindEngine(guestEngine)
            hostSession.startHostMatch(hostEngine, hostProfile, seed = 5150L)

            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                guestSession.stepCoop(guestEngine, 1f / 60f)
                hostSession.phase == ZombieCoopPhase.IN_MATCH &&
                    guestSession.phase == ZombieCoopPhase.IN_MATCH &&
                    guestEngine.players.size == 2
            })

            // Ставим игроков на чистую центральную линию Аванпоста-7 (y=430, свободно по X от 410 до 870)
            hostEngine.zombies.clear()
            hostEngine.autoAimEnabled = false
            guestEngine.autoAimEnabled = false
            hostEngine.localPlayer.x = 430f
            hostEngine.localPlayer.y = 470f
            val hostGuestActor = hostEngine.players.first { it.peerId == guestSession.localPeerId }
            hostGuestActor.x = 430f
            hostGuestActor.y = 430f
            val targetZombie = hostEngine.spawnDebugZombie(ZombieKind.BLOATER, 760f, 430f, hpOverride = 400f)
            targetZombie.stunTimer = 2.5f

            // Даём первому синхронному снимку выровнять спавн
            repeat(12) {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                guestSession.stepCoop(guestEngine, 1f / 60f)
                Thread.sleep(16)
            }
            guestEngine.localPlayer.x = 430f
            guestEngine.localPlayer.y = 430f
            guestEngine.snapCameraToLocalPlayer()

            // Реальный 60 Гц забег по локальному TCP/WS серверу (1.4с движения + стрельба + 0.5с остановки)
            val dt = 1f / 60f
            var prevCamX = guestEngine.cameraRect.left
            var prevGuestX = guestEngine.localPlayer.x
            var camZero = 0
            var camMeasured = 0
            var camBack = 0
            var camMaxDelta = 0f
            var camSumDelta = 0f
            var locBack = 0
            val guestStepTimesMs = ArrayList<Double>(120)

            for (tick in 0 until 115) {
                val moving = tick < 80
                hostEngine.localPlayer.moveInputX = if (moving) 1f else 0f
                guestEngine.localPlayer.moveInputX = if (moving) 1f else 0f
                guestEngine.localPlayer.aimInputX = 1f
                guestEngine.localPlayer.aimInputY = 0f
                guestEngine.localPlayer.manualFiring = moving && tick in 15..55
                if (tick == 40) {
                    guestSession.queueLocalDiscreteAction(dash = true)
                }

                hostSession.stepCoop(hostEngine, dt)
                val t0 = System.nanoTime()
                guestSession.stepCoop(guestEngine, dt)
                guestStepTimesMs.add((System.nanoTime() - t0) / 1_000_000.0)

                val curCamX = guestEngine.cameraRect.left
                val curGuestX = guestEngine.localPlayer.x
                if (tick in 10..70) {
                    val cd = curCamX - prevCamX
                    camMeasured++
                    if (kotlin.math.abs(cd) < 0.05f) camZero++
                    if (cd < -0.05f) camBack++
                    camMaxDelta = maxOf(camMaxDelta, kotlin.math.abs(cd))
                    camSumDelta += kotlin.math.abs(cd)
                    if (curGuestX - prevGuestX < -0.05f) locBack++
                }
                prevCamX = curCamX
                prevGuestX = curGuestX
                Thread.sleep(16)
            }
            guestEngine.localPlayer.manualFiring = false
            val finalPosErr = kotlin.math.hypot(guestEngine.localPlayer.x - hostGuestActor.x, guestEngine.localPlayer.y - hostGuestActor.y)
            guestStepTimesMs.sort()
            val p95Ms = guestStepTimesMs[(guestStepTimesMs.size * 95) / 100]
            val meanCam = if (camMeasured > 0) camSumDelta / camMeasured else 0f

            println(
                "LIVE_LOOPBACK_GUEST_AUDIT: camZero=$camZero/$camMeasured camBack=$camBack " +
                    "camMax/Mean=${"%.2f".format(camMaxDelta)}/${"%.2f".format(meanCam)} " +
                    "locBack=$locBack finalPosErr=${"%.2f".format(finalPosErr)}px " +
                    "zombieHp=${"%.0f".format(targetZombie.hp)} guestStepP95=${"%.3f".format(p95Ms)}ms"
            )

            assertEquals(0, camZero, "Live loopback guest camera must never stall during walk/dash")
            assertEquals(0, camBack, "Live loopback guest camera must never jump backward")
            assertEquals(0, locBack, "Live loopback guest local movement must never rubberband backward")
            assertTrue(finalPosErr < 12f, "Guest and host must converge cleanly after walk+dash+stop: err=$finalPosErr")
            assertTrue(targetZombie.hp < 400f, "Guest shots during live smooth run must hit target zombie on host")
            assertTrue(guestEngine.elapsedSec > 1.2f, "Guest elapsedSec must advance smoothly: ${guestEngine.elapsedSec}")
        } finally {
            runCatching { guestSession.disconnect() }
            runCatching { hostSession.disconnect() }
            runCatching { serverProc.destroyForcibly() }
            runCatching { serverProc.waitFor(3, TimeUnit.SECONDS) }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    @Test
    fun guestKillSplashParticlesWorkWithoutAudioOnMassKillAfterEntityRemovalAndWithoutDuplicates() {
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEngine = ZombieShooterEngine(Random(7101))
        guestEngine.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 7101L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "Guest",
            localPeerId = "g1",
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("host", "Host", ZombieLoadout(selectedClass = ZombieClass.HEAVY))),
            isCoop = true,
            authoritativeHost = false
        )
        guestSession.bindEngine(guestEngine)
        guestSession.setHostModeForTest(false, "g1")

        // Снимок 1: 12 живых зомби (обычные + Плеватель + Толстяк), чтобы проверить подбор цвета крови/кислоты
        val initialZombies = (0 until 12).map { i ->
            val kind = when {
                i == 0 -> ZombieKind.SPITTER
                i == 1 -> ZombieKind.BLOATER
                else -> ZombieKind.SHAMBLER
            }
            ZombieNetZombieSnap(
                id = 500 + i,
                kind = kind,
                x = 420f + (i % 4) * 55f,
                y = 320f + (i / 4) * 55f,
                angle = 0f,
                hp = 60f,
                maxHp = 60f
            )
        }
        val playersSnap = listOf(
            ZombieNetPlayerSnap("host", 300f, 430f, 0f, 165, 165, 40, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.HEAVY),
            ZombieNetPlayerSnap("g1", 340f, 430f, 0f, 120, 120, 0, false, 0f, 0f, 0, false, true, 0, 0, ZombieClass.ASSAULT)
        )
        val snap1 = ZombieHostSnapshot(
            t = 1.0f, wave = 2, waveBreak = 0f, status = ZombieGameStatus.RUNNING, score = 100,
            players = playersSnap, zombies = initialZombies,
            pickups = emptyList(), turrets = emptyList(), fields = emptyList(), barrels = emptyList(), hazards = emptyList(),
            events = emptyList()
        )
        guestSession.dispatchWireForTest("host", ZombieWireCodec.encodeHostSnapshot(snap1))
        guestSession.stepCoop(guestEngine, 1f / 60f)
        guestEngine.particles.clear()
        guestEngine.decals.clear()
        guestEngine.gibs.clear()

        // Снимок 2: массовое убийство ВСЕХ 12 зомби + 3 убийства для уже исчезнувших/невидимых сущностей + 40 HIT-событий (переполняющих лимит звука 24!) + DISMEMBER
        val massEvents = ArrayList<ZombieNetEvent>()
        repeat(40) { k -> massEvents.add(ZombieNetEvent(ZombieSoundEvent.HIT.name, 450f + k, 360f)) }
        initialZombies.forEach { z ->
            massEvents.add(ZombieNetEvent(ZombieSoundEvent.KILL.name, z.x, z.y))
        }
        // Ещё 3 KILL в местах, где сущности уже не было в guestEngine.zombies
        massEvents.add(ZombieNetEvent(ZombieSoundEvent.KILL.name, 900f, 200f))
        massEvents.add(ZombieNetEvent(ZombieSoundEvent.KILL.name, 940f, 220f))
        massEvents.add(ZombieNetEvent(ZombieSoundEvent.KILL.name, 980f, 240f))
        massEvents.add(ZombieNetEvent(ZombieSoundEvent.DISMEMBER.name, 520f, 360f))

        val snap2 = snap1.copy(
            t = 1.05f,
            score = 1600,
            zombies = emptyList(), // все убитые уже удалены из снимка!
            events = massEvents
        )
        val encoded2 = ZombieWireCodec.encodeHostSnapshot(snap2)
        val decoded2 = ZombieWireCodec.decodeHostSnapshot(encoded2)!!
        assertEquals(
            15,
            decoded2.events.count { it.kind == ZombieSoundEvent.KILL.name },
            "Wire encoder must prioritize ALL 15 KILL events even when 40+ HIT events exceed cap"
        )

        guestSession.dispatchWireForTest("host", encoded2)
        val soundEvents = guestSession.stepCoop(guestEngine, 1f / 60f)
        val particlesAfterMassKill = guestEngine.particles.size
        val decalsAfterMassKill = guestEngine.decals.size
        val gibsAfterMassKill = guestEngine.gibs.size

        assertTrue(soundEvents.size <= 24, "Sound queue cap stays bounded (<=24)")
        assertTrue(
            particlesAfterMassKill >= 40,
            "Guest mass kill must spawn blood/acid splash burst particles even when audio queue saturated & entities already removed: particles=$particlesAfterMassKill"
        )
        assertTrue(
            guestEngine.particles.any { it.color.green > it.color.red },
            "Spitter/Bloater kill splash on guest must preserve acid/green droplets"
        )
        assertTrue(
            guestEngine.particles.any { it.color.red > it.color.green && it.x > 860f },
            "KILL after entity already absent must still spawn fallback crimson splash at death coords"
        )
        assertTrue(decalsAfterMassKill >= 15, "Floor decals must remain preserved for all 15 kills: decals=$decalsAfterMassKill")
        assertTrue(gibsAfterMassKill >= 1, "Severed limbs/gibs must remain preserved: gibs=$gibsAfterMassKill")

        // Дубликат того же снимка (snap.t == 1.05f) НЕ должен повторно спавнить брызги или пятна
        val countBeforeDup = guestEngine.particles.size
        val decalsBeforeDup = guestEngine.decals.size
        guestSession.dispatchWireForTest("host", encoded2)
        guestSession.stepCoop(guestEngine, 1f / 60f)
        assertEquals(decalsBeforeDup, guestEngine.decals.size, "Duplicate snapshot must NOT duplicate death decals")
        assertTrue(
            guestEngine.particles.size <= countBeforeDup,
            "Duplicate snapshot must NOT spawn duplicate splash particles: before=$countBeforeDup after=${guestEngine.particles.size}"
        )
    }

    @Test
    fun coopTeammatesHudSnapshotExcludesSelfHandles2To4PlayersReorderDisconnectDamageHealShieldAndRevive() {
        val eng = ZombieShooterEngine(Random(7201))
        eng.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 7201L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.ASSAULT),
            localName = "MeHero",
            localPeerId = "peer-me",
            remotePlayers = listOf(
                ZombieShooterEngine.RemotePlayerInit("peer-h1", "Alpha", ZombieLoadout(selectedClass = ZombieClass.HEAVY)),
                ZombieShooterEngine.RemotePlayerInit("peer-med", "Doc", ZombieLoadout(selectedClass = ZombieClass.MEDIC)),
                ZombieShooterEngine.RemotePlayerInit("peer-h2", "Bravo", ZombieLoadout(selectedClass = ZombieClass.HEAVY))
            ),
            isCoop = true,
            authoritativeHost = true
        )

        // 4 игрока: себя строго нет в списке, оба HEAVY различимы по slotNumber и имени
        val snap4 = eng.coopTeammatesHudSnapshot("peer-me")
        assertEquals(3, snap4.size, "4-player match must expose strictly 3 teammates (excluding self)")
        assertTrue(snap4.none { it.peerId == "peer-me" }, "Local player must NEVER appear in squad strip")
        val heavies = snap4.filter { it.playerClass == ZombieClass.HEAVY }
        assertEquals(2, heavies.size)
        assertNotEquals(heavies[0].slotNumber, heavies[1].slotNumber, "Same-class teammates must have distinct slot numbers")
        assertNotEquals(heavies[0].name, heavies[1].name)

        // Урон, щит, лечение, ранение (SOS), оживление и смерть напарников сразу отражаются в новых неизменяемых снимках
        val alpha = eng.players.first { it.peerId == "peer-h1" }
        val doc = eng.players.first { it.peerId == "peer-med" }
        val bravo = eng.players.first { it.peerId == "peer-h2" }
        alpha.hp = 92; alpha.shield = 65
        doc.downed = true; doc.bleedoutTimer = 11.2f; doc.reviveProgress = 0.44f
        bravo.alive = false; bravo.hp = 0

        val snapDamaged = eng.coopTeammatesHudSnapshot("peer-me")
        assertNotEquals(snap4, snapDamaged, "Immutable squad snapshot must change immediately when HP/shield/status mutates")
        val alphaState = snapDamaged.first { it.peerId == "peer-h1" }
        assertEquals(92, alphaState.hp)
        assertEquals(65, alphaState.shield)
        val docState = snapDamaged.first { it.peerId == "peer-med" }
        assertTrue(docState.downed)
        assertEquals(12, docState.bleedoutSec)
        assertEquals(0.44f, docState.reviveProgress, 0.03f)
        val bravoState = snapDamaged.first { it.peerId == "peer-h2" }
        assertFalse(bravoState.alive)

        // Лечение Alpha
        alpha.hp = 140; alpha.shield = 20
        val snapHealed = eng.coopTeammatesHudSnapshot("peer-me")
        assertEquals(140, snapHealed.first { it.peerId == "peer-h1" }.hp)
        assertEquals(20, snapHealed.first { it.peerId == "peer-h1" }.shield)

        // Смена порядка и отключение игрока на госте: локальный игрок НЕ на индексе 0, затем отключается peer до него
        val guestSession = ZombieCoopSession("127.0.0.1:1")
        val guestEng = ZombieShooterEngine(Random(7202))
        guestEng.configureMatch(
            location = ZombieLocation.OUTPOST_7,
            difficulty = ZombieDifficulty.NORMAL,
            seed = 7202L,
            localLoadout = ZombieLoadout(selectedClass = ZombieClass.MEDIC),
            localName = "GuestDoc",
            localPeerId = "g2",
            remotePlayers = listOf(
                ZombieShooterEngine.RemotePlayerInit("host", "HostTank", ZombieLoadout(selectedClass = ZombieClass.HEAVY)),
                ZombieShooterEngine.RemotePlayerInit("g1", "Wingman", ZombieLoadout(selectedClass = ZombieClass.ASSAULT))
            ),
            isCoop = true,
            authoritativeHost = false
        )
        guestSession.bindEngine(guestEng)
        guestSession.setHostModeForTest(false, "g2")

        // Переставляем порядок игроков в списке (g2 на индексе 2)
        val reordered = listOf(
            guestEng.players.first { it.peerId == "host" },
            guestEng.players.first { it.peerId == "g1" },
            guestEng.players.first { it.peerId == "g2" }
        )
        guestEng.players.clear()
        guestEng.players.addAll(reordered)
        guestEng.players.forEachIndexed { idx, a -> a.index = idx }
        guestEng.localPlayerIndex = 2

        // Хост присылает снимок, где g1 отключился (остались host и g2) и обновились HP/щит
        val snapAfterDc = ZombieHostSnapshot(
            t = 2.0f, wave = 3, waveBreak = 0f, status = ZombieGameStatus.RUNNING, score = 500,
            players = listOf(
                ZombieNetPlayerSnap("host", 600f, 430f, 0f, 130, 165, 55, false, 0f, 0f, 0, false, true, 5, 100, ZombieClass.HEAVY),
                ZombieNetPlayerSnap("g2", 640f, 430f, 0f, 88, 125, 35, false, 0f, 0f, 0, false, true, 3, 70, ZombieClass.MEDIC)
            ),
            zombies = emptyList(), pickups = emptyList(), turrets = emptyList(), fields = emptyList(),
            barrels = emptyList(), hazards = emptyList(), events = emptyList()
        )
        guestSession.dispatchWireForTest("host", ZombieWireCodec.encodeHostSnapshot(snapAfterDc))
        guestSession.stepCoop(guestEng, 1f / 60f)

        assertEquals("g2", guestEng.localPlayer.peerId, "Local player index must re-sync after peer removal")
        assertEquals(88, guestEng.playerHp)
        assertEquals(35, guestEng.playerShield)
        val guestMates = guestEng.coopTeammatesHudSnapshot("g2")
        assertEquals(1, guestMates.size, "Disconnected peer must disappear from squad strip")
        assertEquals("host", guestMates.single().peerId)
        assertEquals(130, guestMates.single().hp)
        assertEquals(55, guestMates.single().shield)
    }

    @Test
    fun wave10MechBossScalingPhase2DeathAndNextWaveSyncBetweenHostAndGuestOverLoopback() {
        if (!canUseAndroidBase64()) return
        val serverScript = findServerScript() ?: return
        val pythonCmd = findPythonCommand() ?: return

        val port = ServerSocket(0).use { it.localPort }
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "baka_zombie_wave10_mech_${System.nanoTime()}").apply {
            mkdirs()
        }
        val dbFile = File(tmpDir, "test_wave10.db")
        val pb = ProcessBuilder(pythonCmd, serverScript.absolutePath).apply {
            redirectErrorStream(true)
            environment()["BAKA_HOST"] = "127.0.0.1"
            environment()["BAKA_PORT"] = port.toString()
            environment()["BAKA_DB_PATH"] = dbFile.absolutePath
        }
        val serverProc = pb.start()
        val addr = "127.0.0.1:$port"
        val hostSession = ZombieCoopSession(addr)
        val guestSession = ZombieCoopSession(addr)

        try {
            assertTrue(
                awaitCondition(timeoutMs = 8000L, stepMs = 50L) {
                    OnlineServerConfig.fetchPlayersByGame(addr, 400) != null
                },
                "Local relay server must start"
            )
            val hostProfile = ZombiePlayerProfile(
                playerName = "MechHost",
                level = 10,
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HEAVY_AUTOCANNON),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HEAVY_AUTOCANNON, null)
            )
            val guestProfile = ZombiePlayerProfile(
                playerName = "MechGuest",
                level = 10,
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, null)
            )

            hostSession.setLocalProfile(hostProfile, ready = true)
            hostSession.connect("MechHost")
            hostSession.createRoom(ZombieLocation.OUTPOST_7, ZombieDifficulty.NORMAL, maxPlayers = 2, isPublic = true)
            assertTrue(awaitCondition { hostSession.phase == ZombieCoopPhase.IN_LOBBY && hostSession.roomCode.length == 4 })
            val code = hostSession.roomCode

            guestSession.setLocalProfile(guestProfile, ready = true)
            guestSession.connect("MechGuest")
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.BROWSING })
            guestSession.joinRoom(code)
            assertTrue(awaitCondition { guestSession.phase == ZombieCoopPhase.IN_LOBBY })
            guestSession.setLocalProfile(guestProfile, ready = true)
            assertTrue(awaitCondition { hostSession.lobbyPeers.size == 2 && guestSession.lobbyPeers.size == 2 })

            val hostEngine = ZombieShooterEngine(Random(1010))
            val guestEngine = ZombieShooterEngine(Random(1010))
            guestSession.bindEngine(guestEngine)
            hostSession.startHostMatch(hostEngine, hostProfile, seed = 1010L)

            assertTrue(awaitCondition {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                guestSession.stepCoop(guestEngine, 1f / 60f)
                hostSession.phase == ZombieCoopPhase.IN_MATCH &&
                    guestSession.phase == ZombieCoopPhase.IN_MATCH &&
                    guestEngine.players.size == 2
            })

            fun syncPair(steps: Int = 18) {
                repeat(steps) {
                    hostSession.stepCoop(hostEngine, 1f / 60f)
                    guestSession.stepCoop(guestEngine, 1f / 60f)
                    Thread.sleep(16)
                }
            }

            // Переводим матч в волну 10 и ждём настоящий спавн Мех-босса (DEVASTATOR) с реальным масштабированием под 2 игроков
            hostEngine.zombies.clear()
            hostEngine.autoAimEnabled = false
            guestEngine.autoAimEnabled = false
            hostEngine.localPlayer.x = 460f; hostEngine.localPlayer.y = 430f
            val hostGuestActor = hostEngine.players.first { it.peerId == guestSession.localPeerId }
            hostGuestActor.x = 500f; hostGuestActor.y = 430f
            guestEngine.localPlayer.x = 500f; guestEngine.localPlayer.y = 430f
            hostEngine.applyClientSnapshot(10, 0f, ZombieGameStatus.RUNNING, 25000) {}

            assertTrue(awaitCondition(timeoutMs = 4000L, stepMs = 16L) {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                guestSession.stepCoop(guestEngine, 1f / 60f)
                hostEngine.activeBoss != null
            }, "Real wave-10 spawner must spawn DEVASTATOR Mech boss")
            val mechBoss = hostEngine.activeBoss!!
            val expectedScale = (1f + (10 - 1) * 0.16f) * (1f + 0.35f * (2 - 1)) * ZombieDifficulty.NORMAL.hpMul
            val expectedScaledMaxHp = (ZombieBossType.DEVASTATOR.baseHp * expectedScale).toInt()
            assertTrue(
                kotlin.math.abs(mechBoss.maxHp.toInt() - expectedScaledMaxHp) <= 2,
                "Real wave-10 Mech boss maxHp must match 2-player group scaling: actual=${mechBoss.maxHp} expected~$expectedScaledMaxHp"
            )
            // Убираем случайных рядовых и ставим реального Меха на чистую линию огня
            hostEngine.zombies.retainAll { it.id == mechBoss.id }
            mechBoss.x = 700f
            mechBoss.y = 430f
            mechBoss.stunTimer = 10f
            mechBoss.attackCooldown = 99f
            mechBoss.secondaryCooldown = 99f
            mechBoss.bossShieldTimer = 0f

            // 1. Первичная синхронизация Меха волны 10: ID, HP, maxHp и fill-доля идентичны на хосте и госте (верхняя + мировая полоса)
            syncPair(20)
            val hostHud1 = hostEngine.activeBossHudSnapshot()!!
            val guestHud1 = guestEngine.activeBossHudSnapshot()!!
            val guestBossEntity = guestEngine.activeBoss!!
            assertEquals(ZombieBossType.DEVASTATOR, hostHud1.bossType)
            assertEquals(hostHud1.id, guestHud1.id, "Boss ID must match on host and guest")
            assertEquals(hostHud1.maxHp, guestHud1.maxHp, "Scaled wave-10 Mech maxHp must match on host and guest")
            assertEquals(hostHud1.hp, guestHud1.hp, "Initial wave-10 Mech hp must match on host and guest")
            assertEquals(
                guestHud1.hpFraction,
                ZombieShooterEngine.bossBarFractionFor(guestBossEntity),
                0.0001f,
                "Guest top boss bar and in-world boss bar must share identical fraction"
            )
            assertFalse(hostHud1.phase2)
            assertFalse(guestHud1.phase2)

            // 2. Урон со стороны хоста + урон со стороны гостя (стрельба гостя по сети!) + проверка отсутствия числовых попапов
            hostEngine.selectSlot(1)
            hostEngine.aimInputX = 1f; hostEngine.aimInputY = 0f; hostEngine.manualFiring = true
            guestEngine.selectSlot(1)
            guestEngine.aimInputX = 1f; guestEngine.aimInputY = 0f; guestEngine.manualFiring = true
            syncPair(22)
            hostEngine.manualFiring = false
            hostEngine.aimInputX = 0f
            hostEngine.aimInputY = 0f
            guestEngine.manualFiring = false
            guestEngine.aimInputX = 0f
            guestEngine.aimInputY = 0f
            assertTrue(awaitCondition(timeoutMs = 3000L, stepMs = 16L) {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                guestSession.stepCoop(guestEngine, 1f / 60f)
                val hSnap = hostEngine.activeBossHudSnapshot()
                val gSnap = guestEngine.activeBossHudSnapshot()
                hostEngine.bullets.isEmpty() && hSnap != null && hSnap == gSnap
            }, "Host and guest Mech HP must converge cleanly after fire ceases (host=${hostEngine.activeBossHudSnapshot()} guest=${guestEngine.activeBossHudSnapshot()} bullets=${hostEngine.bullets.size})")

            val hostHud2 = hostEngine.activeBossHudSnapshot()!!
            val guestHud2 = guestEngine.activeBossHudSnapshot()!!
            assertTrue(hostHud2.hp < hostHud1.hp, "Combined host+guest fire must reduce wave-10 Mech HP")
            assertEquals(hostHud2.hp, guestHud2.hp, "Host and guest Mech HP must stay synced after damage from both sides")
            assertEquals(hostHud2.maxHp, guestHud2.maxHp)
            assertFalse(
                hostEngine.popups.any { it.text.matches(Regex("^[+-]?\\d+!?$")) } ||
                    guestEngine.popups.any { it.text.matches(Regex("^[+-]?\\d+!?$")) },
                "Neither host nor guest may show floating combat damage numbers"
            )

            // 3. Переход в фазу ЯРОСТИ (<= 50% HP) -> phase2=true и точные hp/maxHp совпадают на обеих сторонах
            mechBoss.hp = mechBoss.maxHp * 0.44f
            mechBoss.stunTimer = 0f
            hostSession.stepCoop(hostEngine, 1f / 60f)
            mechBoss.stunTimer = 10f
            syncPair(16)
            val hostRage = hostEngine.activeBossHudSnapshot()!!
            val guestRage = guestEngine.activeBossHudSnapshot()!!
            assertTrue(hostRage.phase2, "Host Mech must enter Rage phase <= 50% HP")
            assertTrue(guestRage.phase2, "Guest Mech must sync Rage phase <= 50% HP")
            assertEquals(hostRage.hp, guestRage.hp, "Rage HP must match between host and guest")
            assertEquals(hostRage.maxHp, guestRage.maxHp, "Rage maxHp must match between host and guest")
            assertEquals(
                guestRage.hpFraction,
                ZombieShooterEngine.bossBarFractionFor(guestEngine.activeBoss!!),
                0.0001f
            )

            // 4. Убийство обычного зомби и добивание Меха ГОСТИНЫМ огнём по loopback -> брызги крови у гостя + сброс полосы босса + волна 11
            val lowMob = hostEngine.spawnDebugZombie(ZombieKind.SHAMBLER, 620f, 430f, hpOverride = 12f)
            lowMob.stunTimer = 10f
            mechBoss.hp = 18f
            syncPair(12)
            guestEngine.particles.clear()
            guestEngine.decals.clear()

            guestEngine.aimInputX = 1f; guestEngine.aimInputY = 0f; guestEngine.manualFiring = true
            var sawGuestKillSplash = false
            repeat(45) {
                hostSession.stepCoop(hostEngine, 1f / 60f)
                guestSession.stepCoop(guestEngine, 1f / 60f)
                if (guestEngine.particles.size >= 8 && guestEngine.decals.isNotEmpty()) {
                    sawGuestKillSplash = true
                }
                Thread.sleep(16)
            }
            guestEngine.manualFiring = false
            guestEngine.aimInputX = 0f
            guestEngine.aimInputY = 0f
            syncPair(14)

            assertTrue(sawGuestKillSplash, "Guest kill over live loopback must produce blood splash particles and decal on guest")
            assertNull(hostEngine.activeBossHudSnapshot(), "Host boss bar must clear after Mech dies")
            assertNull(guestEngine.activeBossHudSnapshot(), "Guest boss bar must clear after Mech dies")

            // Переход к волне 11
            hostEngine.applyClientSnapshot(11, 0f, ZombieGameStatus.RUNNING, hostEngine.score) {}
            syncPair(14)
            assertEquals(11, guestEngine.wave, "Guest must advance cleanly to wave 11")
            assertNull(guestEngine.activeBossHudSnapshot(), "Wave 11 must have no stale wave-10 boss bar")
            assertEquals("ВОЛНА 11", guestEngine.waveBannerText)

            println(
                "LOOPBACK_WAVE10_MECH_AUDIT: id=${hostHud1.id} scaledMaxHp=${hostHud1.maxHp} " +
                    "afterFire=${hostHud2.hp}/${hostHud2.maxHp} rage=${hostRage.hp}/${hostRage.maxHp} " +
                    "guestPhase2=${guestRage.phase2} guestKillSplash=$sawGuestKillSplash nextWave=${guestEngine.wave}"
            )
        } finally {
            runCatching { guestSession.disconnect() }
            runCatching { hostSession.disconnect() }
            runCatching { serverProc.destroyForcibly() }
            runCatching { serverProc.waitFor(3, TimeUnit.SECONDS) }
            runCatching { tmpDir.deleteRecursively() }
        }
    }
}
