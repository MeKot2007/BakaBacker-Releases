package com.myplayer.app

import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Карты и доски от сообщества на Desktop: «Косынка» — перетаскивание стопки и двойной клик,
 * «Паук» — перетаскивание ряда и клик по колоде, «Нарды» — клики и перетаскивание шашек,
 * «Го» — камень-призрак под курсором и подтверждение вторым кликом или Enter.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class CommunityBoardGamesTest {
    private fun DesktopComposeUiTest.press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    /** [count] кадров по 16 мс: время в сцене двигает проверка. */
    private fun DesktopComposeUiTest.frames(count: Int) {
        repeat(count) {
            mainClock.advanceTimeBy(16)
            waitForIdle()
        }
    }

    /** Первый жест мыши в сцене уходит на вход в окно — разогрев. */
    private fun DesktopComposeUiTest.warmUp(tag: String) {
        onNodeWithTag(tag).performMouseInput { moveTo(Offset(2f, 2f)) }
        frames(1)
    }

    /** Левый верхний угол узла в окне: координаты из игры заданы от окна. */
    private fun DesktopComposeUiTest.origin(tag: String): Offset =
        onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.topLeft

    private fun DesktopComposeUiTest.clickAt(tag: String, at: Offset, clicks: Int = 1) {
        onNodeWithTag(tag).performMouseInput {
            moveTo(at)
            repeat(clicks) {
                press(MouseButton.Primary)
                release(MouseButton.Primary)
                advanceEventTime(60)
            }
        }
        frames(2)
    }

    private fun DesktopComposeUiTest.dragTo(tag: String, from: Offset, to: Offset) {
        onNodeWithTag(tag).performMouseInput {
            moveTo(from)
            press(MouseButton.Primary)
            moveTo(from + (to - from) * .25f)
            moveTo(to)
            release(MouseButton.Primary)
        }
        frames(2)
    }

    @Test
    fun `klondike drags stacks and sends cards home by double click`() {
        desktopScene("BakaBackerKlondikeTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunityKlondikeScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(KlondikeSession.game)
            assertEquals(KlPhase.READY, game.phase)
            press(Key.Enter)
            assertEquals(KlPhase.RUNNING, game.phase, "Enter начинает партию")
            frames(2)

            // детерминированная раскладка: K♣ | K♥ | Q♦ J♣ | J♥ | Q♠ | — | — ; в отбое A♠, в колоде 2♠ 3♠ 4♠ 5♠
            game.board = KlBoard(
                piles = arrayOf(
                    listOf(38), listOf(25), listOf(50, 36), listOf(23), listOf(11),
                    emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), listOf(0), listOf(1, 2, 3, 4)
                ),
                hidden = IntArray(7), moves = 0
            )
            frames(2)
            warmUp("klondike-board")
            val origin = origin("klondike-board")
            // координаты из игры — от полотна карт; мышь в проверке отсчитывается от узла с тегом
            val canvas = checkNotNull(KlondikeSession.originInRoot) { "полотно ещё не разложилось" }
            fun at(pick: KlPick): Offset = checkNotNull(KlondikeSession.centreOf).invoke(pick) + canvas - origin
            fun pile(i: Int) = game.board.piles[i]

            // стопка Q♦+J♣ перетаскивается на короля треф
            dragTo("klondike-board", at(KlPick(2, 0)), at(KlPick(0, 0)))
            assertEquals(listOf(38, 50, 36), pile(0), "стопка легла на короля")
            assertTrue(pile(2).isEmpty(), "столбец опустел")

            // двойной клик по валету червей уносит его на пиковую даму
            clickAt("klondike-board", at(KlPick(3, 0)), clicks = 2)
            assertEquals(listOf(11, 23), pile(4), "двойной клик сыграл лучшим ходом")
            assertTrue(pile(3).isEmpty())

            // двойной клик по тузу в отбое отправляет его в дом
            clickAt("klondike-board", at(KlPick(11, 0)), clicks = 2)
            assertEquals(listOf(0), pile(7), "туз пик ушёл в дом")
            assertTrue(pile(11).isEmpty())

            // перетащить валета треф на короля червей нельзя
            dragTo("klondike-board", at(KlPick(0, 2)), at(KlPick(1, 0)))
            assertEquals(listOf(38, 50, 36), pile(0), "нелегальный перелёт ничего не меняет")
            assertEquals(listOf(25), pile(1))
            assertTrue(game.note.contains("нельзя"), "игра объясняет отказ: ${game.note}")

            // клик по колоде открывает карту
            clickAt("klondike-board", at(KlPick(12, 3)))
            assertEquals(listOf(4), pile(11), "из колоды открылась верхняя карта")
            assertEquals(listOf(1, 2, 3), pile(12))
        }
    }

    @Test
    fun `spider drags runs and deals the stock by click`() {
        desktopScene("BakaBackerSpiderTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunitySpiderScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(SpiderSession.game)
            assertEquals(SpPhase.READY, game.phase)
            game.start(1)
            assertEquals(SpPhase.RUNNING, game.phase)
            frames(1)

            // детерминированный расклад: K Q J | 10 | K | Q J 10 | A 2 3 4 5 6 ; в колоде один ряд
            game.board = SpBoard(
                count = 1,
                piles = arrayOf(
                    listOf(12, 11, 10), listOf(35), listOf(25), listOf(24, 23, 22),
                    listOf(26), listOf(27), listOf(28), listOf(29), listOf(30), listOf(31)
                ),
                hidden = IntArray(10), stock = (36..45).toList(), finished = emptyList(), moves = 0
            )
            frames(2)
            warmUp("spider-board")
            val origin = origin("spider-board")
            // координаты из игры — от полотна карт; мышь в проверке отсчитывается от узла с тегом
            val canvas = checkNotNull(SpiderSession.originInRoot) { "полотно ещё не разложилось" }
            fun at(pick: SpPick): Offset = checkNotNull(SpiderSession.centreOf).invoke(pick) + canvas - origin
            fun pile(i: Int) = game.board.piles[i]

            // ряд Q+J перетаскивается на второго короля
            dragTo("spider-board", at(SpPick(0, 1)), at(SpPick(2, 0)))
            assertEquals(listOf(25, 11, 10), pile(2), "ряд лёг на короля")
            assertEquals(listOf(12), pile(0))

            // одиночная карта — тем же перетаскиванием
            dragTo("spider-board", at(SpPick(3, 2)), at(SpPick(2, 2)))
            assertEquals(listOf(25, 11, 10, 22), pile(2), "нижняя карта перетащилась")
            assertEquals(listOf(24, 23), pile(3))

            // короля на валета положить нельзя
            dragTo("spider-board", at(SpPick(0, 0)), at(SpPick(3, 1)))
            assertEquals(listOf(12), pile(0), "нелегальный перелёт ничего не меняет")
            assertEquals(listOf(24, 23), pile(3))
            assertTrue(game.note.contains("нельзя"), "игра объясняет отказ: ${game.note}")

            // клик по колоде («Раздать») раскладывает ряд по столбцам
            onNodeWithText("Раздать · 1").performMouseInput {
                moveTo(center)
                press(MouseButton.Primary)
                release(MouseButton.Primary)
            }
            frames(2)
            assertTrue(game.board.stock.isEmpty(), "колода опустела")
            assertEquals(2, pile(0).size, "в каждый столбец пришла карта")
            assertEquals(5, pile(2).size)
        }
    }

    @Test
    fun `backgammon moves checkers by clicks and by drag`() {
        desktopScene("BakaBackerBackgammonTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunityBackgammonScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(BackgammonSession.game)
            assertEquals(BgPhase.READY, game.phase)
            press(Key.Enter)
            assertEquals(BgPhase.RUNNING, game.phase, "Enter начинает партию с ботом")
            // белые ходят на 3 и 5
            game.side = 1
            game.dice = listOf(3, 5)
            game.thrown = game.dice
            game.update()
            frames(2)

            warmUp("bg-board")
            val size = onNodeWithTag("bg-board").fetchSemanticsNode().size
            // точка поля — колонка и половина доски
            fun at(point: Int): Offset {
                val slot = (0..12).first { col -> listOf(true, false).any { bgPoint(col, it) == point } }
                val top = bgPoint(slot, true) == point
                return Offset((slot + .5f) * size.width / 13f, if (top) size.height * .25f else size.height * .75f)
            }
            fun checkers(point: Int) = game.board[point]

            // шашку с восьмой точки тащат мышью на пятую — кость 3
            assertEquals(3, checkers(8))
            dragTo("bg-board", at(8), at(5))
            assertEquals(2, checkers(8), "шашка ушла с восьмой точки")
            assertEquals(1, checkers(5), "шашка встала на пятую")
            assertEquals(listOf(5), game.dice, "потрачена кость 3")

            // два клика: взять с тринадцатой, положить на восьмую — кость 5
            clickAt("bg-board", at(13))
            assertEquals(13, game.selected, "клик берёт шашку")
            clickAt("bg-board", at(8))
            assertEquals(4, checkers(13), "шашка ушла с тринадцатой точки")
            assertEquals(3, checkers(8), "шашка встала на восьмую")
            assertTrue(game.dice.isEmpty(), "обе кости потрачены")
            assertEquals(2, checkers(24), "дальние шашки не трогались")
        }
    }

    @Test
    fun `go previews the stone under the cursor and places it with a click`() {
        desktopScene("BakaBackerGoTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunityGoScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(GoSession.game)
            assertEquals(GoPhase.READY, game.phase)
            press(Key.Enter)
            assertEquals(GoPhase.RUNNING, game.phase, "Enter начинает партию")
            game.solo = false // без бота: ход белых делает проверка
            frames(2)

            warmUp("go-board")
            val size = onNodeWithTag("go-board").fetchSemanticsNode().size
            val step = minOf(size.width, size.height) / 9.4f
            fun at(x: Int, y: Int) = Offset(size.width / 2f + (x - 4) * step, size.height / 2f + (y - 4) * step)

            // курсор показывает камень-призрак до клика
            onNodeWithTag("go-board").performMouseInput { moveTo(at(4, 4)) }
            waitForIdle()
            assertEquals(40, game.hover, "курсор над центром доски")
            assertEquals(0, game.board[40], "призрак камня ничего не ставит")
            onNodeWithTag("go-board").performMouseInput { exit() }
            waitForIdle()
            assertEquals(GO_PASS, game.hover, "курсор ушёл с доски — призрака нет")

            // клик по пересечению сразу ставит камень — превью под курсором и было превью
            clickAt("go-board", at(4, 4))
            assertEquals(GO_BLACK, game.board[40], "клик поставил чёрный камень")
            assertEquals(1, game.moves)

            // белые — тем же кликом
            onNodeWithTag("go-board").performMouseInput { moveTo(at(3, 4)) }
            waitForIdle()
            assertEquals(39, game.hover, "призрак перешёл на соседнее пересечение")
            clickAt("go-board", at(3, 4))
            assertEquals(GO_WHITE, game.board[39], "второй клик поставил белый камень")
            assertEquals(2, game.moves)

            // занятое пересечение не выбирается
            clickAt("go-board", at(4, 4))
            assertEquals(GO_PASS, game.selected)
            assertTrue(game.note.contains("уже стоит"), "игра объясняет отказ: ${game.note}")
            assertEquals(2, game.moves)
        }
    }
}
