package com.myplayer.app

import java.io.*
import kotlin.test.*
import kotlin.random.Random

class ZombieOfflineTest {
    @Test fun visibilityMatchesAimWallsAndTeammates() {
        val engine = ZombieShooterEngine(Random(34))
        engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 34)
        assertTrue(engine.illuminated(800f,430f))
        val p = engine.localPlayer
        p.x = 275f
        p.y = 125f
        p.angle = 0f
        assertTrue(engine.illuminated(430f,125f))
        assertFalse(engine.illuminated(130f,125f))
        assertTrue(engine.illuminated(220f,125f))
        p.angle = 1.5707964f
        assertFalse(engine.illuminated(275f,260f))
        assertFalse(engine.illuminated(430f,125f))
        engine.startNewRun(location = ZombieLocation.VACCINE_SUBWAY, seed = 49)
        engine.zombies.clear()
        engine.localPlayer.angle = 0f
        val z = engine.spawnDebugZombie(ZombieKind.SHAMBLER,engine.playerX-135f, engine.playerY)
        assertFalse(engine.illuminated(z.x,z.y))
        assertNull(engine.findBestAutoAimTarget(engine.playerX,engine.playerY,460f))
        engine.localPlayer.angle = 3.14159f
        assertEquals(z.id,engine.findBestAutoAimTarget(engine.playerX,engine.playerY,460f)?.id)
        engine.startNewRun(location = ZombieLocation.ONSLAUGHT_HELIPAD, seed = 34)
        assertTrue(engine.illuminated(15f,15f))
    }

    private fun waitFor(condition: () -> Boolean) {
        val until = System.nanoTime() + 3_000_000_000L
        while (!condition() && System.nanoTime() < until) Thread.sleep(5)
        assertTrue(condition())
    }

    @Test fun simultaneousLargeFramesDrainEvenWithTinyBuffers() {
        val a = PipedInputStream(256)
        val b = PipedInputStream(256)
        val ao = PipedOutputStream(b)
        val bo = PipedOutputStream(a)
        val host = ZombieLocalLink(a, ao, Closeable { ao.close(); a.close() })
        val guest = ZombieLocalLink(b, bo, Closeable { bo.close(); b.close() })
        val received = java.util.concurrent.CountDownLatch(2)
        val large = "x".repeat(32768)
        try {
            host.onMessage = { _, data -> if (data == "g" + large) received.countDown() }
            guest.onMessage = { _, data -> if (data == "h" + large) received.countDown() }
            host.sendPayload("guest", "h" + large)
            guest.sendPayload("host", "g" + large)
            host.start(true)
            guest.start(false)
            waitFor { received.count == 0L && host.roundTripMs >= 0 && guest.roundTripMs >= 0 }
        } finally {
            host.close()
            guest.close()
        }
    }

    @Test fun pairedStreamsStartMatchAndReconnectWithoutDuplicates() {
        val host = ZombieCoopSession()
        val guest = ZombieCoopSession()
        val hp = ZombiePlayerProfile(playerName = "Alpha")
        val gp = ZombiePlayerProfile(playerName = "Bravo", selectedClass = ZombieClass.MEDIC)
        try {
            repeat(2) {
                val a = PipedInputStream(262144)
                val b = PipedInputStream(262144)
                val ao = PipedOutputStream(b)
                val bo = PipedOutputStream(a)
                host.useLocalLink(ZombieLocalLink(a, ao, Closeable { ao.close(); a.close() }), true, hp)
                guest.useLocalLink(ZombieLocalLink(b, bo, Closeable { bo.close(); b.close() }), false, gp)
                guest.setLocalProfile(gp, ready = true)
                waitFor { host.lobbyPeers.size == 2 && host.lobbyPeers.all { it.ready } }
                waitFor { (host.relay as ZombieLocalLink).roundTripMs >= 0 && (guest.relay as ZombieLocalLink).roundTripMs >= 0 }
                val he = ZombieShooterEngine(Random(1))
                val ge = ZombieShooterEngine(Random(2))
                host.startHostMatch(he, hp, 555L)
                waitFor { guest.phase == ZombieCoopPhase.IN_MATCH }
                guest.bindEngine(ge)
                assertEquals(2, ge.players.size)
                assertEquals("guest", ge.localPlayer.peerId)
                assertEquals(2, he.players.size)
                he.localPlayer.x = 125f
                he.localPlayer.y = 120f
                he.localPlayer.angle = 0f
                he.players[1].x = 720f
                he.players[1].y = 120f
                he.players[1].angle = 0f
                assertTrue(he.illuminated(870f,120f))
                repeat(12) {
                    host.stepCoop(he,.05f)
                    guest.stepCoop(ge,.05f)
                    Thread.sleep(5)
                }
                assertEquals(125f, ge.players.first { it.peerId == "host" }.x, 2f)
                host.disconnect()
                waitFor { guest.phase == ZombieCoopPhase.CONNECTION_LOST }
                guest.disconnect()
            }
        } finally {
            host.disconnect()
            guest.disconnect()
        }
    }
}
