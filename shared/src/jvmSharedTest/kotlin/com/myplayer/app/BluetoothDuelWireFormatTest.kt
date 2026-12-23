package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlin.test.assertNotNull
import org.junit.Test

/**
 * Провода Bluetooth-дуэли: байтовая запись пакетов закреплена — её читает и старый Android-клиент,
 * и Desktop. Проверка держит точные строки, а не только «закодировали — раскодировали».
 */
class BluetoothDuelWireFormatTest {
    @Test
    fun everyPacketHasItsDocumentedWireLine() {
        val lines = listOf(
            BtPacket.Join(BtGameType.CHESS) to "JOIN|CHESS",
            BtPacket.Hello(BtGameType.CHECKERS, hostPlaysWhite = true, isReconnect = false) to "HELLO|CHECKERS|W|0|",
            BtPacket.Hello(BtGameType.BATTLESHIP, hostPlaysWhite = false, isReconnect = true, statePayload = "a|b\r\nc") to
                "HELLO|BATTLESHIP|B|1|a|bc",
            BtPacket.Mismatch(BtGameType.BATTLESHIP) to "MISMATCH|BATTLESHIP",
            BtPacket.CheckersMovePacket(5, 0, listOf(4 to 1, 3 to 2)) to "CKMOVE|5,0|4,1;3,2",
            BtPacket.ChessMovePacket(6, 4, 4, 4) to "CHMOVE|6,4|4,4|",
            BtPacket.ChessMovePacket(1, 7, 0, 7, promo = "Q") to "CHMOVE|1,7|0,7|Q",
            BtPacket.SyncState(hostPlaysWhite = true, statePayload = "rnbq|k\n") to "SYNC|W|rnbq|k",
            BtPacket.Resign to "RESIGN",
            BtPacket.RematchRequest to "REMATCH_REQ",
            BtPacket.RematchAccept(newHostPlaysWhite = false) to "REMATCH_ACK|B",
            BtPacket.Bye to "BYE",
            BtPacket.BsReady to "BSREADY",
            BtPacket.BsShot(9, 0) to "BSSHOT|9,0",
            BtPacket.BsShotResult(3, 4, "SUNK", listOf(3 to 4, 3 to 5)) to "BSRES|3,4|SUNK|3,4;3,5",
            BtPacket.BsShotResult(0, 9, "MISS") to "BSRES|0,9|MISS|",
            BtPacket.BsRevealFleet("1,2;3,4\n") to "BSREVEAL|1,2;3,4"
        )
        for ((packet, line) in lines) {
            assertEquals("encode($packet)", line, BtProtocol.encode(packet))
            // переносы строк из поля состояния вычищаются при записи, поэтому сверяем канонический круг:
            // прочитанная строка снова кодируется в ту же строку
            assertEquals("decode($line)", line, BtProtocol.encode(checkNotNull(BtProtocol.decode(line)) { "«$line» не читается" }))
        }
    }

    @Test
    fun anAndroidClientLineSurvivesTrimmingAndLineBreaks() {
        assertEquals(BtPacket.Bye, BtProtocol.decode("  BYE\r\n"))
        assertEquals(
            BtPacket.ChessMovePacket(6, 4, 4, 4, promo = null),
            BtProtocol.decode("CHMOVE|6,4|4,4|")
        )
    }

    @Test
    fun linesAnOldClientNeverSendsAreRejectedRatherThanGuessed() {
        for (line in listOf("", "   ", "JOIN", "JOIN|POKER", "HELLO|CHESS", "HELLO|CHESS|X|0", "HELLO|CHESS|W|2",
            "CHMOVE|6,4", "CHMOVE|6,4|9,9|", "CKMOVE|5,0|", "SYNC|W", "REMATCH_ACK", "REMATCH_ACK|Z",
            "BSSHOT|10,0", "BSSHOT|-1,5", "BSRES|2,2|MAYBE|", "BSRES|2,2|SUNK|10,1", "MISMATCH")) {
            assertNull("«$line» должен быть отброшен", BtProtocol.decode(line))
        }
    }
}
