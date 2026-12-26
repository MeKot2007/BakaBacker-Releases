package com.myplayer.app

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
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
            weaponId = ZombieWeaponDef.SHOCKFIELD_PLASMA.name,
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
                ZombieLobbyPeer("g1", "TetoMedic", ZombieClass.MEDIC, 12, ZombieWeaponDef.SHOCKFIELD_PLASMA, ready = true, isHost = false)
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
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HVM_001_PISTOL)
            )
            val g1Profile = ZombiePlayerProfile(
                playerName = "GuestMedic",
                selectedClass = ZombieClass.MEDIC,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.SHOCKFIELD_PLASMA),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.SHOCKFIELD_PLASMA, ZombieWeaponDef.HVM_001_PISTOL)
            )
            val g2Profile = ZombiePlayerProfile(
                playerName = "GuestHeavy",
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.HOTSPOT_LMG),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HVM_001_PISTOL)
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
                !hostG2Actor.downed && !g2Engine.localPlayer.downed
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
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HVM_001_PISTOL)
            )
            val g1Profile = ZombiePlayerProfile(
                playerName = "MidG1",
                selectedClass = ZombieClass.HEAVY,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.HOTSPOT_LMG),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HVM_001_PISTOL)
            )
            val g2Profile = ZombiePlayerProfile(
                playerName = "Slot2Medic",
                selectedClass = ZombieClass.MEDIC,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.JUPITER_SNIPER),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.JUPITER_SNIPER)
            )
            val g3Profile = ZombiePlayerProfile(
                playerName = "TailG3",
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.STRIPPER_SHOTGUN),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.STRIPPER_SHOTGUN, ZombieWeaponDef.HVM_001_PISTOL)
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

            // g2 switches to slot 2 (JUPITER_SNIPER), fires, reloads, and triggers skillQ after g1 left
            hostEngine.zombies.clear()
            hostEngine.autoAimEnabled = false
            val hostG2Actor = hostEngine.players.first { it.peerId == g2Session.localPeerId }
            val target = hostEngine.spawnDebugZombie(ZombieKind.BLOATER, hostG2Actor.x + 110f, hostG2Actor.y, hpOverride = 90f)

            assertTrue(g2Engine.selectSlot(2))
            assertEquals(ZombieWeaponDef.JUPITER_SNIPER, g2Engine.currentWeapon)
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
            remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Guest", ZombieLoadout(selectedClass = ZombieClass.ASSAULT))),
            isCoop = true,
            authoritativeHost = true
        )
        engine.zombies.clear()
        val guest = engine.players[1]
        guest.x = 400f
        guest.y = 430f

        // Близкая цель на 65px справа; старый фиксированный бросок на 185px бы промахнулся бы на краю,
        // а далёкая цель на 260px не получила бы урон при aimDist=65px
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
        assertEquals(500f, nearZombie.hp)
        assertEquals(guest.index, engine.grenades.single().ownerIndex)
        engine.players.forEach { it.autoAimEnabled = false }
        nearZombie.stunTimer = 1f
        farZombie.stunTimer = 1f
        repeat(18) { engine.step(0.05f) }
        assertTrue(nearZombie.hp < 500f, "Grenade aimed at 65px must hit near zombie")
        assertEquals(500f, farZombie.hp, 0.01f, "Grenade aimed at 65px must not reach 260px zombie")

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
}
