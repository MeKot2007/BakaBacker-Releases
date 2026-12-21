package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class BluetoothDuelProtocolTest {

    @Test
    fun roundTripAllPackets() {
        val packets = listOf(
            BtPacket.Join(BtGameType.CHECKERS),
            BtPacket.Join(BtGameType.CHESS),
            BtPacket.Join(BtGameType.BATTLESHIP),
            BtPacket.Hello(BtGameType.CHECKERS, hostPlaysWhite = true, isReconnect = false, statePayload = ""),
            BtPacket.Hello(BtGameType.CHESS, hostPlaysWhite = false, isReconnect = true, statePayload = "rnbqkbnr;B;1111;-;0;PLAYING"),
            BtPacket.Hello(BtGameType.BATTLESHIP, hostPlaysWhite = true, isReconnect = true, statePayload = "BATTLE;1;1;-"),
            BtPacket.Mismatch(BtGameType.CHESS),
            BtPacket.Mismatch(BtGameType.BATTLESHIP),
            BtPacket.CheckersMovePacket(5, 2, listOf(3 to 4, 1 to 6)),
            BtPacket.ChessMovePacket(1, 4, 0, 4, "QUEEN"),
            BtPacket.ChessMovePacket(6, 4, 4, 4, null),
            BtPacket.SyncState(hostPlaysWhite = false, statePayload = "payload;with|pipes"),
            BtPacket.Resign,
            BtPacket.RematchRequest,
            BtPacket.RematchAccept(newHostPlaysWhite = true),
            BtPacket.Bye,
            BtPacket.BsReady,
            BtPacket.BsShot(9, 9),
            BtPacket.BsShot(0, 0),
            BtPacket.BsShotResult(3, 5, "MISS", emptyList()),
            BtPacket.BsShotResult(4, 2, "HIT", emptyList()),
            BtPacket.BsShotResult(0, 0, "SUNK", listOf(0 to 0, 0 to 1, 0 to 2)),
            BtPacket.BsShotResult(9, 8, "WIN", listOf(9 to 8)),
            BtPacket.BsRevealFleet("0,0,4,H;2,0,3,V")
        )

        for (pkt in packets) {
            val encoded = BtProtocol.encode(pkt)
            val decoded = BtProtocol.decode(encoded)
            assertEquals("Failed round-trip for $pkt ($encoded)", pkt, decoded)
        }
    }

    @Test
    fun invalidPacketsReturnNull() {
        assertNull(BtProtocol.decode(""))
        assertNull(BtProtocol.decode("UNKNOWN|123"))
        assertNull(BtProtocol.decode("CKMOVE|9,0|1,1"))
        assertNull(BtProtocol.decode("CHMOVE|0,0|8,0|"))
        assertNull(BtProtocol.decode("BSSHOT|10,0"))
        assertNull(BtProtocol.decode("BSSHOT|-1,5"))
        assertNull(BtProtocol.decode("BSRES|2,2|BAD_OUTCOME|"))
        assertNull(BtProtocol.decode("BSRES|2,2|SUNK|10,1"))
        assertNull(BtProtocol.decode("HELLO|INVALID|W|0|"))
        assertNull(BtProtocol.decode("REMATCH_ACK|Z"))
    }

    @Test
    fun flipBoardCoordIsSelfInverse() {
        for (i in 0..7) {
            assertEquals(i, flipBoardCoord(i, flipped = false))
            assertEquals(7 - i, flipBoardCoord(i, flipped = true))
            assertTrue(flipBoardCoord(flipBoardCoord(i, true), true) == i)
        }
    }

    @Test
    fun battleshipRandomFleetHasNoTouchingShipsAndValidCounts() {
        val rng = Random(42)
        repeat(15) {
            val fleet = BattleshipRules.generateRandomFleet(rng)
            assertEquals(10, fleet.size)
            assertEquals(BS_FLEET_SPEC.sorted(), fleet.map { it.length }.sorted())
            val allCells = fleet.flatMap { it.cells() }
            assertEquals(20, allCells.toSet().size)
            for (ship in fleet) {
                assertTrue(
                    "Ship $ship violates 1-cell clearance",
                    BattleshipRules.canPlaceShip(fleet, ship.row, ship.col, ship.length, ship.horizontal, ignoreShipId = ship.id)
                )
                assertFalse(BattleshipRules.canPlaceShip(fleet, ship.row, ship.col, 1, true, ignoreShipId = -1))
            }
            val encoded = BattleshipRules.encodeFleet(fleet)
            val decoded = BattleshipRules.decodeFleet(encoded)
            assertEquals(fleet.map { it.cells().toSet() }, decoded.map { it.cells().toSet() })
        }
    }

    @Test
    fun battleshipEvaluateShotAndHaloWorkAccurately() {
        val ships = listOf(
            BsShip(1, row = 0, col = 0, length = 2, horizontal = true),
            BsShip(2, row = 4, col = 4, length = 1, horizontal = true)
        )
        val (missOut, missShip) = BattleshipRules.evaluateShot(ships, emptySet(), BsPos(0, 3))
        assertEquals(BsShotOutcome.MISS, missOut)
        assertNull(missShip)

        val (hitOut, hitShip) = BattleshipRules.evaluateShot(ships, emptySet(), BsPos(0, 0))
        assertEquals(BsShotOutcome.HIT, hitOut)
        assertNotNull(hitShip)

        val (sunkOut, sunkShip) = BattleshipRules.evaluateShot(ships, setOf(BsPos(0, 0)), BsPos(0, 1))
        assertEquals(BsShotOutcome.SUNK, sunkOut)
        assertEquals(1, sunkShip?.id)

        val halo = BattleshipRules.surroundingHalo(sunkShip!!.cells())
        assertEquals(setOf(BsPos(0, 2), BsPos(1, 0), BsPos(1, 1), BsPos(1, 2)), halo)

        val (winOut, winShip) = BattleshipRules.evaluateShot(
            ships,
            setOf(BsPos(0, 0), BsPos(0, 1)),
            BsPos(4, 4)
        )
        assertEquals(BsShotOutcome.WIN, winOut)
        assertEquals(2, winShip?.id)
    }

    @Test
    fun battleshipBotAiAlwaysPicksUnknownCellAndFinishesWoundedShip() {
        val marks = BattleshipRules.emptyMarks()
        for (diff in BattleshipDifficulty.entries) {
            val pick = BattleshipBotAi.chooseShot(marks, BS_FLEET_SPEC, diff, Random(123))
            assertTrue(pick.row in 0 until BS_SIZE && pick.col in 0 until BS_SIZE)
            assertEquals(BsCellMark.UNKNOWN, marks[pick.row][pick.col])
        }

        // Ранен 2+ палубный горизонтально в (3,4) и (3,5): средний и сложный бот обязаны бить в (3,3) или (3,6)
        marks[3][4] = BsCellMark.HIT
        marks[3][5] = BsCellMark.HIT
        for (diff in listOf(BattleshipDifficulty.MEDIUM, BattleshipDifficulty.HARD)) {
            val follow = BattleshipBotAi.chooseShot(marks, listOf(4, 3), diff, Random(7))
            assertTrue("Expected endpoint (3,3) or (3,6), got $follow", follow == BsPos(3, 3) || follow == BsPos(3, 6))
        }
    }

    @Test
    fun battleshipFindRotatedPlacementHandlesCenterEdgesAndBlocks() {
        // 1) Простой поворот в свободной области
        val shipOpen = BsShip(id = 1, row = 4, col = 3, length = 3, horizontal = true)
        val rotatedOpen = BattleshipRules.findRotatedPlacement(listOf(shipOpen), shipOpen)
        assertNotNull(rotatedOpen)
        assertFalse(rotatedOpen!!.horizontal)
        assertTrue(BattleshipRules.canPlaceShip(listOf(rotatedOpen), rotatedOpen.row, rotatedOpen.col, rotatedOpen.length, rotatedOpen.horizontal, ignoreShipId = rotatedOpen.id))

        // 2) Поворот у правого края поля (привязка внутрь границ 0..9)
        val shipEdge = BsShip(id = 2, row = 8, col = 6, length = 4, horizontal = true)
        val rotatedEdge = BattleshipRules.findRotatedPlacement(listOf(shipEdge), shipEdge)
        assertNotNull(rotatedEdge)
        assertFalse(rotatedEdge!!.horizontal)
        assertTrue(rotatedEdge.row + rotatedEdge.length <= BS_SIZE)

        // 3) Сдвиг от соседнего корабля сверху при повороте горизонтального в вертикальный
        val mainShip = BsShip(id = 10, row = 4, col = 4, length = 3, horizontal = true)
        val blockerAbove = BsShip(id = 11, row = 2, col = 3, length = 3, horizontal = true)
        val rotatedShifted = BattleshipRules.findRotatedPlacement(listOf(mainShip, blockerAbove), mainShip)
        assertNotNull(rotatedShifted)
        assertFalse(rotatedShifted!!.horizontal)
        assertTrue(BattleshipRules.canPlaceShip(listOf(blockerAbove), rotatedShifted.row, rotatedShifted.col, rotatedShifted.length, rotatedShifted.horizontal))

        // 4) Полностью заблокированный поворот возвращает null
        val trapped = BsShip(id = 20, row = 4, col = 4, length = 4, horizontal = true)
        val topWall = BsShip(id = 21, row = 2, col = 2, length = 4, horizontal = true)
        val bottomWall = BsShip(id = 22, row = 6, col = 2, length = 4, horizontal = true)
        val blocked = BattleshipRules.findRotatedPlacement(listOf(trapped, topWall, bottomWall), trapped)
        assertNull(blocked)
    }
}
