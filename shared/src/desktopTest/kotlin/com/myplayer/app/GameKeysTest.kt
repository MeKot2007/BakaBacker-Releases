package com.myplayer.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.myplayer.app.compat.AndroidCompatEnv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Клавиатура игр на Desktop: игра держит фокус, клавиши достаются ей, а не тому, что под ней.
 * Тетрис — первая игра на этом слое.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class GameKeysTest {
    /** Нажатие и отпускание клавиши, как с настоящей клавиатуры. */
    private fun DesktopComposeUiTest.press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    private fun describe(engine: TetrisEngine): String =
        "current=${engine.state.currentPiece.type} next=${engine.state.nextType} hold=${engine.state.holdType} used=${engine.state.holdUsed} " +
            "paused=${engine.state.isPaused} clear=${engine.activeLineClear?.id} rows=" +
            engine.state.board.map { row -> row.joinToString("") { if (it == 0) "." else "#" } }

    /** Кадр сцены: интерфейс перерисовывается по состоянию, до которого только что доиграли. */
    private fun DesktopComposeUiTest.settle() {
        mainClock.advanceTimeByFrame()
        waitForIdle()
    }

    /** Две клавиши раньше, чем игра сделает шаг. */
    private fun DesktopComposeUiTest.press(first: Key, second: Key) {
        scene.sendKeyEvent(KeyEvent(first, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(first, KeyEventType.KeyUp))
        scene.sendKeyEvent(KeyEvent(second, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(second, KeyEventType.KeyUp))
        waitForIdle()
    }

    @Test
    fun `keys go to the game and nowhere else`() {
        desktopScene("BakaBackerGameKeysTest") {
            var moves = 0
            var leaked = 0
            setContent {
                // то, что «под» игрой: глобальные клавиши не должны их достигать
                Box(Modifier.onKeyEvent { leaked++; false }) {
                    Box(
                        modifier = Modifier
                            .size(120.dp)
                            .testTag("game")
                            .gameKeys { event ->
                                if (event.pressed(Key.A)) {
                                    moves++
                                    true
                                } else {
                                    false
                                }
                            }
                            .background(Color.DarkGray),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("поле")
                    }
                }
            }
            // игра сама берёт фокус при открытии
            onNodeWithTag("game").assertIsFocused()

            press(Key.A)
            assertEquals(1, moves)
            // неизвестная игре клавиша глотается: пробел под игрой не жмёт кнопки плеера
            press(Key.Spacebar, Key.B)
            assertEquals(1, moves)
            assertEquals(0, leaked)
            // Esc игра не перехватывает — «назад» доходит до хозяина экрана
            press(Key.Escape)
            assertEquals(1, leaked)
        }
    }

    @Test
    fun `a click inside the game hands the keys back to it`() {
        desktopScene("BakaBackerGameKeysTest") {
            var moves = 0
            var clicks = 0
            setContent {
                Box(
                    modifier = Modifier.size(200.dp).gameKeys { event ->
                        if (event.pressed(Key.A)) {
                            moves++
                            true
                        } else {
                            false
                        }
                    }
                ) {
                    Button(onClick = { clicks++ }, modifier = Modifier.align(Alignment.TopStart)) { Text("кнопка") }
                }
            }
            // после клика по экранной кнопке клавиши всё равно уходят игре, а не кнопке
            onNodeWithText("кнопка").performClick()
            press(Key.Spacebar, Key.A)
            assertEquals(1, clicks)
            assertEquals(1, moves)
        }
    }

    @Test
    fun `tetris plays with the keyboard`() {
        desktopScene("BakaBackerTetrisTest") {
            // фигура падает по часам сцены: пока проверка жмёт клавиши, время стоит
            mainClock.autoAdvance = false
            setContent {
                TetrisScreen(
                    currentTrack = null,
                    isPlaying = false,
                    appTheme = AppTheme.DARK,
                    amoledBlack = false,
                    gameTheme = GameTheme.NEON,
                    gameSecondaryTheme = AppTheme.DARK,
                    onSelectGameTheme = {},
                    onSelectGameSecondaryTheme = {},
                    onTogglePlayPause = {},
                    onSkipNext = {},
                    onClose = {}
                )
            }
            val engine = TetrisSession.getOrCreate(AndroidCompatEnv.appContext!!)
            engine.restart()
            settle()
            val start = engine.state
            val x = start.currentPiece.x
            onNodeWithContentDescription("Холд: пусто").assertExists()

            // ←/→ и A/D — сдвиг, ↑ и X — поворот
            press(Key.DirectionLeft)
            assertEquals(x - 1, engine.state.currentPiece.x)
            press(Key.A)
            assertEquals(x - 2, engine.state.currentPiece.x)
            press(Key.DirectionRight, Key.D)
            assertEquals(x, engine.state.currentPiece.x)
            press(Key.DirectionUp)
            assertEquals(1, engine.state.currentPiece.rotation)
            press(Key.X)
            assertEquals(2, engine.state.currentPiece.rotation)

            // ↓ и S — мягкий сброс: клетка вниз стоит очко
            val scoreBefore = engine.state.score
            press(Key.DirectionDown, Key.S)
            assertTrue(engine.state.score >= scoreBefore + 2, "мягкий сброс ${engine.state.score} из $scoreBefore")

            // C откладывает фигуру; до её блокировки холд нельзя использовать снова
            val current = engine.state.currentPiece.type
            val next = engine.state.nextType
            press(Key.C)
            assertEquals(current, engine.state.holdType)
            assertEquals(next, engine.state.currentPiece.type)
            assertTrue(engine.state.holdUsed)
            settle()
            onNodeWithContentDescription("Холд: ${current.name}").assertExists()
            val afterFirstHold = engine.state.currentPiece.type
            press(Key.ShiftLeft)
            assertEquals(afterFirstHold, engine.state.currentPiece.type)

            // Space — сброс: фигура легла, пришла следующая, холд снова свободен и меняет её на отложенную
            press(Key.Spacebar)
            assertTrue(engine.state.board.any { row -> row.any { it != 0 } }, "фигура легла на поле")
            assertFalse(engine.state.holdUsed)
            assertEquals(current, engine.state.holdType)
            val spawned = engine.state.currentPiece.type
            press(Key.C)
            assertEquals(current, engine.state.currentPiece.type, "после C: ${describe(engine)}")
            assertEquals(spawned, engine.state.holdType)
            assertTrue(engine.state.holdUsed)

            // P — пауза: под паузой клавиши игры не действуют
            press(Key.P)
            assertTrue(engine.state.isPaused)
            val pausedX = engine.state.currentPiece.x
            press(Key.DirectionLeft)
            assertEquals(pausedX, engine.state.currentPiece.x)
            press(Key.P)
            assertFalse(engine.state.isPaused)
            assertNotEquals(current, next)
        }
    }

    private fun DesktopComposeUiTest.hold(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        waitForIdle()
    }

    private fun DesktopComposeUiTest.release(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    /** Экран игры без трека и с тёмной темой. */
    @Composable
    private fun GameScreen(name: String) {
        when (name) {
            "snake" -> SnakeScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            "dino" -> DinoScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            "minesweeper" -> MinesweeperScreen(null, false, AppTheme.DARK, false, GameTheme.SIMPLE, AppTheme.DARK, {}, {}, {}, {}, {})
            else -> error("нет такой игры: $name")
        }
    }

    @Test
    fun `snake turns with arrows and wasd and queues fast turns`() {
        desktopScene("BakaBackerSnakeTest") {
            // у змейки бесконечный кадровый цикл: кадры двигает проверка, а не часы сцены
            mainClock.autoAdvance = false
            setContent { GameScreen("snake") }
            val engine = SnakeSession.getOrCreate(AndroidCompatEnv.appContext!!)
            engine.restart()
            waitForIdle()
            assertEquals(SnakeStatus.RUNNING, engine.status)

            fun awaitDirection(dir: SnakeDirection) {
                repeat(40) {
                    mainClock.advanceTimeBy(20)
                    waitForIdle()
                    if (engine.direction == dir) return
                }
                error("змейка не повернула на $dir, направление ${engine.direction}")
            }

            press(Key.DirectionUp)
            awaitDirection(SnakeDirection.UP)
            press(Key.A)
            awaitDirection(SnakeDirection.LEFT)
            // два поворота раньше, чем змейка сделает шаг: очередь до двух поворотов не даёт врезаться в себя
            press(Key.DirectionUp, Key.D)
            awaitDirection(SnakeDirection.RIGHT)
            assertEquals(SnakeStatus.RUNNING, engine.status)

            // Space — пауза и продолжение
            press(Key.Spacebar)
            assertEquals(SnakeStatus.PAUSED, engine.status)
            press(Key.Spacebar)
            assertEquals(SnakeStatus.RUNNING, engine.status)
        }
    }

    @Test
    fun `dino jumps with space and ducks while the key is held`() {
        desktopScene("BakaBackerDinoTest") {
            mainClock.autoAdvance = false
            setContent { GameScreen("dino") }
            val engine = DinoSession.getOrCreate(AndroidCompatEnv.appContext!!)
            engine.restart()
            waitForIdle()
            assertEquals(DinoGameStatus.RUNNING, engine.status)
            assertTrue(engine.dinoVy >= 0f, "перед прыжком динозаврик на земле")

            // ↓/S — присесть, пока клавиша держится
            hold(Key.S)
            assertTrue(engine.isDucking)
            release(Key.S)
            assertFalse(engine.isDucking)
            hold(Key.DirectionDown)
            assertTrue(engine.isDucking)
            release(Key.DirectionDown)
            assertFalse(engine.isDucking)

            // W — прыжок: динозаврик пошёл вверх
            press(Key.W)
            assertTrue(engine.dinoVy < 0f, "после W вертикальная скорость ${engine.dinoVy}")
            assertEquals(DinoGameStatus.RUNNING, engine.status)
            // Space и ↑ — тот же прыжок (в воздухе запоминается до приземления, ошибкой не становится)
            press(Key.Spacebar)
            press(Key.DirectionUp)
            assertEquals(DinoGameStatus.RUNNING, engine.status)
        }
    }

    @Test
    fun `minesweeper flags with the right button and chords with the middle one`() {
        desktopScene("BakaBackerMinesweeperTest") {
            setContent { GameScreen("minesweeper") }
            val engine = MinesweeperSession.getOrCreate(AndroidCompatEnv.appContext!!)
            engine.restart()
            waitForIdle()
            // первая клетка безопасна и раскрывает область
            onNodeWithTag("mine-5-4").performClick()
            waitForIdle()
            assertEquals(MinesweeperStatus.PLAYING, engine.status)

            fun around(r: Int, c: Int): List<Pair<Int, Int>> = buildList {
                for (dr in -1..1) for (dc in -1..1) {
                    val nr = r + dr
                    val nc = c + dc
                    if ((dr != 0 || dc != 0) && nr in engine.cells.indices && nc in engine.cells[nr].indices) add(nr to nc)
                }
            }

            // правая кнопка — флажок на закрытой клетке
            val covered = engine.cells.flatten().first { !it.isRevealed }
            val flagsBefore = engine.flagCount
            onNodeWithTag("mine-${covered.row}-${covered.col}").performMouseInput { rightClick(center) }
            waitForIdle()
            assertTrue(engine.cells[covered.row][covered.col].isFlagged)
            assertEquals(flagsBefore + 1, engine.flagCount)
            // чужой флажок мешает аккорду на соседней цифре — снимаем его тем же жестом
            onNodeWithTag("mine-${covered.row}-${covered.col}").performMouseInput { rightClick(center) }
            waitForIdle()
            assertFalse(engine.cells[covered.row][covered.col].isFlagged)

            // открытая цифра, вокруг которой все мины отмечены: аккорд открывает остальных соседей
            fun chordTarget(avoid: Pair<Int, Int>? = null): Pair<Pair<Int, Int>, Int>? {
                for (cell in engine.cells.flatten()) {
                    val at = cell.row to cell.col
                    if (!cell.isRevealed || cell.adjacentMines <= 0 || at == avoid) continue
                    for ((nr, nc) in around(cell.row, cell.col)) {
                        val neighbour = engine.cells[nr][nc]
                        if (neighbour.isMine && !neighbour.isRevealed && !neighbour.isFlagged) engine.onCellLongPress(nr, nc)
                    }
                    val closed = around(cell.row, cell.col).count { (nr, nc) ->
                        val nb = engine.cells[nr][nc]
                        !nb.isRevealed && !nb.isFlagged && !nb.isMine
                    }
                    if (closed > 0) return at to closed
                }
                return null
            }
            fun revealedAround(at: Pair<Int, Int>) = around(at.first, at.second).count { (r, c) -> engine.cells[r][c].isRevealed }

            val middle = checkNotNull(chordTarget()) { "нет цифры с закрытыми соседями" }
            val (target, closedCount) = middle
            val before = revealedAround(target)
            onNodeWithTag("mine-${target.first}-${target.second}").performMouseInput {
                moveTo(center)
                press(MouseButton.Tertiary)
                release(MouseButton.Tertiary)
            }
            waitForIdle()
            assertEquals(before + closedCount, revealedAround(target), "средняя кнопка открывает соседей цифры")

            // левая вместе с правой — тот же аккорд
            val both = checkNotNull(chordTarget(avoid = target)) { "нет второй цифры с закрытыми соседями" }
            val (second, secondClosed) = both
            val secondBefore = revealedAround(second)
            onNodeWithTag("mine-${second.first}-${second.second}").performMouseInput {
                moveTo(center)
                press(MouseButton.Primary)
                press(MouseButton.Secondary)
                release(MouseButton.Secondary)
                release(MouseButton.Primary)
            }
            waitForIdle()
            assertEquals(secondBefore + secondClosed, revealedAround(second), "левая и правая вместе открывают соседей цифры")
            assertEquals(MinesweeperStatus.PLAYING, engine.status)
        }
    }
    @Test
    fun `a held key reaches the game once until it is released`() {
    desktopScene("BakaBackerTetrisRepeatTest") {
        mainClock.autoAdvance = false
        setContent {
            TetrisScreen(
                currentTrack = null,
                isPlaying = false,
                appTheme = AppTheme.DARK,
                amoledBlack = false,
                gameTheme = GameTheme.NEON,
                gameSecondaryTheme = AppTheme.DARK,
                onSelectGameTheme = {},
                onSelectGameSecondaryTheme = {},
                onTogglePlayPause = {},
                onSkipNext = {},
                onClose = {}
            )
        }
        val engine = TetrisSession.getOrCreate(AndroidCompatEnv.appContext!!)
        engine.restart()
        settle()

        // удерживаемая клавиша шлёт повторные нажатия: до игры должно дойти только первое
        repeat(3) { scene.sendKeyEvent(KeyEvent(Key.X, KeyEventType.KeyDown)) }
        waitForIdle()
        assertEquals(1, engine.state.currentPiece.rotation, "одно нажатие — один поворот, повторы отсеяны")

        // отпустил и нажал снова — поворот пошёл
        scene.sendKeyEvent(KeyEvent(Key.X, KeyEventType.KeyUp))
        waitForIdle()
        press(Key.X)
        assertEquals(2, engine.state.currentPiece.rotation)
        }
    }
    @Test
    fun `a game pauses when its window loses focus`() {
    desktopScene("BakaBackerGameFocusTest") {
        mainClock.autoAdvance = false
        var focused by mutableStateOf(true)
        setContent {
            GameAutoPause(focused = focused) {
                CommunityPinballScreen(
                    currentTrack = null,
                    isPlaying = false,
                    appTheme = AppTheme.DARK,
                    amoledBlack = false,
                    gameTheme = GameTheme.NEON,
                    gameSecondaryTheme = AppTheme.DARK,
                    onSelectGameTheme = {},
                    onSelectGameSecondaryTheme = {},
                    onTogglePlayPause = {},
                    onSkipNext = {},
                    onClose = {}
                )
            }
        }
        val game = checkNotNull(PinballSession.game)
        settle()
        press(Key.Spacebar)
        assertEquals(PinPhase.RUNNING, game.phase, "Space запустил шар")

        // окно потеряло фокус — игра получает ON_PAUSE, как Activity на Android при уходе в фон
        focused = false
        settle()
        settle()
        assertEquals(PinPhase.PAUSED, game.phase, "потеря фокуса окна ставит игру на паузу")

        // фокус вернулся — ON_RESUME пришёл, но игра не продолжает сама: как и на Android
        focused = true
        settle()
        settle()
        assertEquals(PinPhase.PAUSED, game.phase)
        press(Key.Enter)
        assertEquals(PinPhase.RUNNING, game.phase, "Enter продолжает партию")
        }
    }
}
