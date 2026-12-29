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
import androidx.compose.ui.test.performMouseInput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Экшн-игры сообщества на Desktop: «Тюлень-сумо» — WASD и Space, «На волне» — удержание
 * ЛКМ или Space, «Ввысь» — A/D и мышь, «Пинбол» — Shift/Z/M и Space.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class CommunityActionGamesTest {
    private fun DesktopComposeUiTest.press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    private fun DesktopComposeUiTest.hold(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        waitForIdle()
    }

    private fun DesktopComposeUiTest.release(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        waitForIdle()
    }

    /** [count] кадров по 16 мс: у игр свои кадровые циклы, время двигает проверка. */
    private fun DesktopComposeUiTest.frames(count: Int) {
        repeat(count) {
            mainClock.advanceTimeBy(16)
            waitForIdle()
        }
    }

    /** Первое движение мыши в сцене уходит на вход в окно — разогрев. */
    private fun DesktopComposeUiTest.warmUpMouse(tag: String) {
        onNodeWithTag(tag).performMouseInput { moveTo(Offset(2f, 2f)) }
        frames(1)
    }

    @Test
    fun `seal sumo moves with wasd and dashes with space`() {
        desktopScene("BakaBackerSealTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunitySealSumoScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(SealSumoSession.game)
            assertEquals(SealPhase.READY, game.phase)

            // Enter — начало матча
            press(Key.Enter)
            assertEquals(SealPhase.RUNNING, game.phase)
            frames(2)
            val startX = game.player.pos.x

            // D ведёт тюленя вправо по льду
            hold(Key.D)
            frames(20)
            assertTrue(game.stick.x > .9f && game.stick.y == 0f, "D отклоняет стик вправо: ${game.stick}")
            assertTrue(game.player.pos.x > startX + .1f, "тюлень уехал вправо: ${game.player.pos.x} из $startX")
            release(Key.D)
            frames(2)
            assertEquals(Offset.Zero, game.stick, "отпущенные клавиши возвращают стик в центр — автоприцел")

            // W + D — по диагонали вверх-вправо, стрелки работают как WASD
            hold(Key.W)
            hold(Key.D)
            frames(2)
            assertTrue(game.stick.y < -.5f && game.stick.x > .5f, "W+D — по диагонали: ${game.stick}")
            assertEquals(1f, game.stick.getDistance(), .01f, "стик всегда единичной длины")
            release(Key.W)
            release(Key.D)
            hold(Key.DirectionLeft)
            frames(2)
            assertTrue(game.stick.x < -.9f && game.stick.y == 0f, "стрелка влево тоже движет: ${game.stick}")
            release(Key.DirectionLeft)

            // Space — рывок в сторону движения; до перезарядки второй невозможен
            assertTrue(game.canDash)
            press(Key.Spacebar)
            assertFalse(game.canDash, "рывок уходит в перезарядку")
            assertTrue(game.player.velocity.getDistance() > 3f, "рывок придаёт скорость: ${game.player.velocity}")
            press(Key.Spacebar)
            assertFalse(game.canDash)

            // пауза — Enter продолжает матч
            game.pause()
            assertEquals(SealPhase.PAUSED, game.phase)
            press(Key.Enter)
            assertEquals(SealPhase.RUNNING, game.phase, "Enter снимает паузу")
        }
    }

    @Test
    fun `beat flight holds the wing with space and the mouse button`() {
        desktopScene("BakaBackerBeatTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunityBeatFlightScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(BeatFlightSession.game)
            assertEquals(BeatPhase.READY, game.phase)
            val startY = game.y

            // Enter вооружает полёт, зажатый Space стартует его и машет каждый кадр
            press(Key.Enter)
            assertEquals(BeatPhase.ARMED, game.phase)
            hold(Key.Spacebar)
            assertEquals(BeatPhase.RUNNING, game.phase, "Space с вооружения стартует полёт")
            frames(10)
            assertTrue(game.vy < -230f, "пока Space зажат, взмах не прекращается: vy=${game.vy}")
            release(Key.Spacebar)
            frames(10)
            assertTrue(game.vy > -150f, "отпущенный Space отдаёт шар гравитации: vy=${game.vy}")
            assertTrue(game.y < startY, "шар поднялся: ${game.y} из $startY")

            // удержание ЛКМ — то же, что зажатый Space
            warmUpMouse("beat-field")
            onNodeWithTag("beat-field").performMouseInput {
                moveTo(center)
                press(MouseButton.Primary)
            }
            frames(10)
            assertTrue(game.vy < -230f, "пока ЛКМ зажата, взмах каждый кадр: vy=${game.vy}")
            onNodeWithTag("beat-field").performMouseInput { release(MouseButton.Primary) }
            frames(10)
            assertTrue(game.vy > -150f, "отпущенная ЛКМ отдаёт шар гравитации: vy=${game.vy}")
        }
    }

    @Test
    fun `sky relay steers with keys and mouse`() {
        desktopScene("BakaBackerSkyTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunitySkyRelayScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(SkyRelaySession.game)
            assertEquals(SkyPhase.READY, game.phase)
            assertEquals(180f, game.x)

            press(Key.Enter)
            assertEquals(SkyPhase.RUNNING, game.phase)
            frames(2)

            // D ведёт цель вправо, A — назад влево
            hold(Key.D)
            frames(10)
            val right = game.target
            assertNotNull(right, "D задаёт цель")
            assertTrue(right > 220f, "D ведёт цель вправо: $right")
            release(Key.D)
            frames(2)
            hold(Key.A)
            frames(10)
            val left = game.target
            assertNotNull(left)
            assertTrue(left < right - 30f, "A ведёт цель влево: $left из $right")
            release(Key.A)

            // мышь целится и без нажатия: правый край — вправо, левый — влево
            warmUpMouse("sky-field")
            onNodeWithTag("sky-field").performMouseInput { moveTo(Offset(width - 4f, height * .4f)) }
            waitForIdle()
            val farRight = game.target
            assertNotNull(farRight)
            assertTrue(farRight > 300f, "курсор у правого края ведёт вправо: $farRight")
            onNodeWithTag("sky-field").performMouseInput { moveTo(Offset(4f, height * .4f)) }
            waitForIdle()
            val farLeft = game.target
            assertNotNull(farLeft)
            assertTrue(farLeft < 60f, "курсор у левого края ведёт влево: $farLeft")
        }
    }

    @Test
    fun `pinball flips with both shifts and letters and launches with space`() {
        desktopScene("BakaBackerPinTest") {
            mainClock.autoAdvance = false
            setContent {
                CommunityPinballScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            frames(2)
            val game = checkNotNull(PinballSession.game)
            assertEquals(PinPhase.READY, game.phase)

            // Space — запуск шара
            press(Key.Spacebar)
            assertEquals(PinPhase.RUNNING, game.phase, "Space запускает шар")
            frames(2)

            // левый Shift / Z и правый Shift / M держат флипперы, отпускание опускает
            hold(Key.ShiftLeft)
            assertTrue(game.left.pressed && !game.right.pressed, "левый Shift поднимает левый флиппер")
            release(Key.ShiftLeft)
            assertFalse(game.left.pressed)
            hold(Key.Z)
            assertTrue(game.left.pressed, "Z поднимает левый флиппер")
            release(Key.Z)
            hold(Key.M)
            assertTrue(game.right.pressed && !game.left.pressed, "M поднимает правый флиппер")
            release(Key.M)
            hold(Key.ShiftRight)
            assertTrue(game.right.pressed, "правый Shift поднимает правый флиппер")
            release(Key.ShiftRight)
            assertFalse(game.right.pressed)

            // движок отпускает флипперы при потере шара, но зажатая клавиша поднимает их снова
            hold(Key.Z)
            game.release()
            assertFalse(game.left.pressed)
            frames(1)
            assertTrue(game.left.pressed, "зажатая клавиша переживает отпускание движком")
            release(Key.Z)
            assertFalse(game.left.pressed)

            // мышь: левая половина поля — левый флиппер, правая — правый
            warmUpMouse("pin-field")
            val field = onNodeWithTag("pin-field")
            field.performMouseInput {
                moveTo(Offset(width * .25f, height * .5f))
                press(MouseButton.Primary)
            }
            waitForIdle()
            assertTrue(game.left.pressed && !game.right.pressed, "ЛКМ на левой половине — левый флиппер")
            field.performMouseInput { moveTo(Offset(width * .75f, height * .5f)) }
            waitForIdle()
            assertTrue(game.right.pressed && !game.left.pressed, "курсор на правой половине — правый флиппер")
            field.performMouseInput { release(MouseButton.Primary) }
            waitForIdle()
            assertFalse(game.left.pressed || game.right.pressed, "отпущенная ЛКМ опускает флипперы")
        }
    }
}
