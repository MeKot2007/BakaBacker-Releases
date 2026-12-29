package com.myplayer.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.myplayer.app.compat.AndroidCompatEnv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Настольные игры на Desktop: Дурак — двойной клик и перетаскивание, Шахматы и Шашки —
 * перетаскивание фигуры, Морской бой — поворот корабля правой кнопкой и клавишей R.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class BoardGamesTest {
    private fun DesktopComposeUiTest.press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    /** [count] кадров по 16 мс: у стола бесконечная пульсация, кадры двигает проверка. */
    private fun DesktopComposeUiTest.frames(count: Int) {
        repeat(count) {
            mainClock.advanceTimeBy(16)
            waitForIdle()
        }
    }

    /** Клик мышью по клетке квадратной доски из [cells] клеток; колонка и ряд — от левого верхнего угла. */
    private fun DesktopComposeUiTest.clickCell(boardTag: String, col: Int, row: Int, cells: Int) {
        onNodeWithTag(boardTag).performMouseInput {
            moveTo(cellCentre(col, row, cells))
            press(MouseButton.Primary)
            release(MouseButton.Primary)
        }
        waitForIdle()
    }

    private fun MouseInjectionScope.cellCentre(col: Int, row: Int, cells: Int): Offset {
        val cell = width.toFloat() / cells
        return Offset((col + 0.5f) * cell, (row + 0.5f) * cell)
    }

    /** Перетащить фигуру с одной клетки доски на другую. */
    private fun DesktopComposeUiTest.dragCell(boardTag: String, fromCol: Int, fromRow: Int, toCol: Int, toRow: Int, cells: Int) {
        onNodeWithTag(boardTag).performMouseInput {
            moveTo(cellCentre(fromCol, fromRow, cells))
            press(MouseButton.Primary)
            moveTo(cellCentre(toCol, toRow, cells))
            release(MouseButton.Primary)
        }
        waitForIdle()
    }

    @Test
    fun `chess moves by drag and by two clicks`() {
        desktopScene("BakaBackerChessTest") {
            setContent { ChessScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {}) }
            val engine = ChessSession.getOrCreate(AndroidCompatEnv.appContext!!)
            engine.selectMode(ChessMode.TWO_PLAYERS)
            engine.restart()
            waitForIdle()
            fun piece(row: Int, col: Int) = engine.position.board[row][col]

            // пешка e2–e4 перетаскиванием
            assertTrue(engine.canPickUp(6, 4), "своя пешка берётся мышью")
            assertFalse(engine.canPickUp(1, 4), "чужая фигура не берётся")
            dragCell("chess-board", fromCol = 4, fromRow = 6, toCol = 4, toRow = 4, cells = 8)
            assertEquals(ChessPieceType.PAWN, piece(4, 4)?.type, "пешка встала на e4")
            assertEquals(ChessColor.WHITE, piece(4, 4)?.color)
            assertNull(piece(6, 4))

            // нелегальный ход перетаскиванием не проходит: ладье мешает своя пешка
            dragCell("chess-board", fromCol = 0, fromRow = 7, toCol = 0, toRow = 5, cells = 8)
            assertEquals(ChessPieceType.ROOK, piece(7, 0)?.type)
            assertNull(piece(5, 0))

            // чёрная пешка e7–e5 двумя кликами
            clickCell("chess-board", col = 4, row = 1, cells = 8)
            clickCell("chess-board", col = 4, row = 3, cells = 8)
            assertEquals(ChessColor.BLACK, piece(3, 4)?.color, "чёрная пешка встала на e5")

            // конь b1–c3 двумя кликами
            clickCell("chess-board", col = 1, row = 7, cells = 8)
            clickCell("chess-board", col = 2, row = 5, cells = 8)
            assertEquals(ChessPieceType.KNIGHT, piece(5, 2)?.type)
            assertNull(piece(7, 1))
        }
    }

    @Test
    fun `checkers moves by drag and by two clicks`() {
        desktopScene("BakaBackerCheckersTest") {
            setContent { CheckersScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {}) }
            val engine = CheckersSession.getOrCreate(AndroidCompatEnv.appContext!!)
            engine.selectMode(CheckersMode.TWO_PLAYERS)
            engine.restart()
            waitForIdle()
            fun piece(row: Int, col: Int) = engine.board[row][col]
            assertNotNull(piece(5, 0))

            // белая шашка уходит вперёд с (5,0) на (4,1) перетаскиванием
            assertTrue(engine.canPickUp(5, 0), "своя шашка берётся мышью")
            assertFalse(engine.canPickUp(2, 1), "чужая шашка не берётся")
            dragCell("checkers-board", fromCol = 0, fromRow = 5, toCol = 1, toRow = 4, cells = 8)
            assertNull(piece(5, 0), "шашка ушла с места")
            assertEquals(CheckerColor.WHITE, piece(4, 1)?.color, "шашка встала впереди")

            // назад шашка не ходит: простого хода туда нет
            val stillThere = piece(4, 1)
            dragCell("checkers-board", fromCol = 1, fromRow = 4, toCol = 0, toRow = 5, cells = 8)
            assertEquals(stillThere, piece(4, 1))
            assertNull(piece(5, 0))

            // чёрная шашка (2,1)–(3,2) двумя кликами
            clickCell("checkers-board", col = 1, row = 2, cells = 8)
            clickCell("checkers-board", col = 2, row = 3, cells = 8)
            assertEquals(CheckerColor.BLACK, piece(3, 2)?.color, "чёрная шашка пошла кликами")
            assertNull(piece(2, 1))
        }
    }

    @Test
    fun `battleship rotates a ship with the right button and the R key`() {
        desktopScene("BakaBackerBattleshipTest") {
            setContent { BattleshipScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {}) }
            val engine = BattleshipSession.getOrCreate(AndroidCompatEnv.appContext!!)
            assertEquals(BsPhase.SETUP, engine.phase)
            // первый корабль из дока (4 клетки, горизонтально) ставится кликом в угол
            assertTrue(engine.onSetupCellTap(0, 0))
            val shipId = engine.myShips.single().id
            assertTrue(engine.myShips.single().horizontal)
            onNodeWithTag("bs-grid").assertExists()

            val grid = onNodeWithTag("bs-grid")
            val side = grid.fetchSemanticsNode().size.width.toFloat()
            val margin = side / 11f
            val cell = (side - margin) / 10f
            // правая кнопка над второй клеткой корабля поворачивает его на месте
            grid.performMouseInput { rightClick(Offset(margin + cell * 1.5f, margin + cell * 0.5f)) }
            waitForIdle()
            val rotated = engine.myShips.single()
            assertEquals(shipId, rotated.id)
            assertFalse(rotated.horizontal, "правая кнопка повернула корабль вертикально")

            // R поворачивает выбранный корабль обратно
            assertEquals(shipId, engine.selectedShipId)
            press(Key.R)
            waitForIdle()
            assertTrue(engine.myShips.single().horizontal, "R вернул корабль горизонтально")
            assertEquals(1, engine.myShips.size)
        }
    }

    @Test
    fun `durak plays a card by double click and by drag`() {
        desktopScene("BakaBackerDurakTest") {
            mainClock.autoAdvance = false
            val sixHearts = DurakCard(DurakSuit.HEARTS, 6)
            val sixSpades = DurakCard(DurakSuit.SPADES, 6)
            val king = DurakCard(DurakSuit.CLUBS, 13)
            val players = listOf(
                DurakPublicPlayer(0, "Я", 3, false, false, 0, false),
                DurakPublicPlayer(1, "Бот", 6, true, false, 0, false)
            )
            var view by mutableStateOf(
                DurakClientView(
                    phase = DurakPhase.PLAYING, localPlayerId = 0, players = players,
                    myHand = listOf(sixHearts, sixSpades, king), trumpSuit = DurakSuit.HEARTS,
                    attackerId = 0, defenderId = 1
                )
            )
            val played = ArrayList<DurakCard>()
            setContent {
                DurakTableScreen(
                    view = view,
                    palette = DurakPalette(
                        screenBg = Color.Black, feltBg = Color(0xFF0B3D1F), feltCenterBg = Color(0xFF0E4A25),
                        feltBorder = Color(0xFF1B6B37), barBg = Color(0xFF111111), cardFace = Color.White,
                        cardBorder = Color(0xFF222222), cardBack = Color(0xFF1A237E), cardBackAccent = Color(0xFFFFC107),
                        redSuit = Color(0xFFD32F2F), blackSuit = Color.Black, accent = Color(0xFFFFC107),
                        onAccent = Color.Black, textPrimary = Color.White, textMuted = Color(0xFF9E9E9E), isNeon = false
                    ),
                    canRestart = true,
                    isInputLocked = false,
                    onTransitionBusyChange = {},
                    onAttackCard = { card ->
                        played += card
                        view = view.copy(myHand = view.myHand - card, table = view.table + DurakTablePair(card))
                        true
                    },
                    onDefendCard = { _, _ -> false },
                    onTransferCard = { false },
                    onTake = {},
                    onPass = {},
                    onRestart = {},
                    onBackToLobby = {},
                    modifier = Modifier.testTag("durak-table")
                )
            }
            // веер карт раскладывается пружиной; первое движение мыши в сцене уходит на вход в окно
            frames(40)
            val table = onNodeWithTag("durak-table")
            fun centre(cardId: String): Offset {
                val inWindow = checkNotNull(DurakHandProbe.centreOf?.invoke(cardId)) { "карта $cardId не в руке" }
                return inWindow - table.fetchSemanticsNode().boundsInRoot.topLeft
            }
            fun clickCard(cardId: String, clicks: Int = 1) {
                table.performMouseInput {
                    moveTo(Offset(2f, 2f))
                    moveTo(centre(cardId))
                    repeat(clicks) {
                        press(MouseButton.Primary)
                        release(MouseButton.Primary)
                        advanceEventTime(60)
                    }
                }
            }
            val heartsId = "H:6"
            val spadesId = "S:6"
            val flatCentre = centre(heartsId)

            // один клик только приподнимает карту
            clickCard(heartsId)
            frames(30)
            assertTrue(centre(heartsId).y < flatCentre.y - 5f, "клик приподнял карту: ${centre(heartsId)} из $flatCentre")
            assertEquals(0, played.size, "один клик картой не ходит")

            // двойной клик сразу ходит
            clickCard(heartsId, clicks = 2)
            frames(5)
            assertEquals(listOf(sixHearts), played, "двойной клик сыграл карту")

            // перетаскивание на стол
            frames(30)
            val tableCentre = table.fetchSemanticsNode().boundsInRoot.center - table.fetchSemanticsNode().boundsInRoot.topLeft
            table.performMouseInput {
                moveTo(centre(spadesId))
                press(MouseButton.Primary)
                moveTo(centre(spadesId) + Offset(6f, -40f))
                moveTo(tableCentre)
                release(MouseButton.Primary)
            }
            assertEquals(listOf(sixHearts, sixSpades), played, "карта, утащенная на стол, сыграна")
        }
    }
}
