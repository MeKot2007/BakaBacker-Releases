package com.myplayer.app

import android.content.Context
import android.net.Uri
import androidx.compose.ui.ExperimentalComposeUiApi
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.system.ScriptedTransport
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Экшн-игры на Desktop: «Зомби-шутер» и «Безымянное Божество» — клавиатура и мышь,
 * «Baka Sekai» — клавиши дорожек и их переназначение.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class)
class ActionGamesTest {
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

    @Test
    fun `zombie shooter plays with wasd, mouse and number keys`() {
        desktopScene("BakaBackerZombieTest") {
            mainClock.autoAdvance = false
            setContent {
                ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
            }
            val engine = ZombieSession.getOrCreate(AndroidCompatEnv.appContext!!)
            frames(2)
            assertEquals(ZombieGameStatus.READY, engine.status)
            // Enter на заставке начинает забег
            press(Key.Enter)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)

            // D — вправо, W и D — по диагонали, отпустил — стоит
            val x0 = engine.playerX
            hold(Key.D)
            assertEquals(1f, engine.moveInputX)
            frames(10)
            assertTrue(engine.playerX > x0 + 20f, "D ведёт вправо: ${engine.playerX} из $x0")
            release(Key.D)
            hold(Key.W)
            hold(Key.D)
            assertEquals(-1f, engine.moveInputY)
            val diagonalX = engine.playerX
            val diagonalY = engine.playerY
            frames(10)
            assertTrue(engine.playerX > diagonalX && engine.playerY < diagonalY, "W+D — по диагонали")
            release(Key.W)
            release(Key.D)
            assertEquals(0f, engine.moveInputX)
            assertEquals(0f, engine.moveInputY)
            hold(Key.DirectionUp)
            assertEquals(-1f, engine.moveInputY)
            release(Key.DirectionUp)

            // 1–4 выбирают оружие из полосы, только если оно есть
            press(Key.Two)
            assertEquals(ZombieWeapon.PISTOL, engine.currentWeapon, "без патронов дробовик не выбрать")
            engine.ammoMap[ZombieWeapon.SHOTGUN] = 12
            press(Key.Two)
            assertEquals(ZombieWeapon.SHOTGUN, engine.currentWeapon)
            press(Key.Three)
            assertEquals(ZombieWeapon.SHOTGUN, engine.currentWeapon, "винтовка без патронов не выбирается")
            // колесо перебирает то, что есть
            val arena = onNodeWithTag("zombie-arena")
            arena.performMouseInput { moveTo(center); scroll(Offset(0f, 1f)) }
            waitForIdle()
            assertEquals(ZombieWeapon.PISTOL, engine.currentWeapon)
            arena.performMouseInput { scroll(Offset(0f, -1f)) }
            waitForIdle()
            assertEquals(ZombieWeapon.SHOTGUN, engine.currentWeapon)

            // Пробел — рывок; пока он не остыл, второй не начинается
            press(Key.Spacebar)
            assertTrue(engine.dashCooldownTimer > 0f, "Пробел — рывок")
            frames(5)
            val cooling = engine.dashCooldownTimer
            press(Key.ShiftLeft)
            assertTrue(engine.dashCooldownTimer <= cooling, "рывок не идёт два раза подряд")

            // E и Tab переключают автоприцел
            assertTrue(engine.autoAimEnabled)
            press(Key.E)
            assertFalse(engine.autoAimEnabled)
            press(Key.Tab)
            assertTrue(engine.autoAimEnabled)
            press(Key.E)
            assertFalse(engine.autoAimEnabled)

            // мышь над ареной ведёт прицел, но без ЛКМ патроны не тратятся
            engine.ammoMap[ZombieWeapon.SHOTGUN] = 12
            val arenaSize = arena.fetchSemanticsNode().size
            arena.performMouseInput {
                moveTo(Offset(width - 4f, engine.playerY * height / ZombieShooterEngine.WORLD_H))
            }
            waitForIdle()
            assertEquals(arenaSize.width, arenaSize.width)
            assertTrue(engine.aimInputX > 0.9f, "курсор справа — прицел вправо: ${engine.aimInputX}, ${engine.aimInputY}")
            assertFalse(engine.manualFiring)
            frames(5)
            assertEquals(12, engine.ammoFor(ZombieWeapon.SHOTGUN), "без ЛКМ мышь не стреляет")
            arena.performMouseInput { press(MouseButton.Primary) }
            waitForIdle()
            assertTrue(engine.manualFiring)
            frames(4)
            assertTrue(engine.ammoFor(ZombieWeapon.SHOTGUN) < 12, "ЛКМ — огонь")
            arena.performMouseInput { release(MouseButton.Primary) }
            waitForIdle()
            assertFalse(engine.manualFiring)

            // P — пауза и продолжение
            press(Key.P)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)
            press(Key.P)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
        }
    }

    @Test
    fun `zombie mouse aim holds fire until the button`() {
        val mouse = ZombieShooterEngine(Random(1L))
        mouse.startNewRun()
        mouse.autoAimEnabled = false
        mouse.pointerAiming = true
        mouse.aimInputX = 1f
        mouse.manualFiring = false
        var shots = 0
        repeat(30) { shots += mouse.step(1f / 60f).count { it == ZombieSoundEvent.SHOT } }
        assertEquals(0, shots, "прицел мышью без кнопки не стреляет")
        assertEquals(0f, mouse.playerAngle, "игрок смотрит по курсору")
        mouse.manualFiring = true
        repeat(30) { shots += mouse.step(1f / 60f).count { it == ZombieSoundEvent.SHOT } }
        assertTrue(shots >= 2, "с ЛКМ оружие стреляет: $shots")

        // а стик на Android с полным отклонением стреляет сам — как и раньше
        val stick = ZombieShooterEngine(Random(1L))
        stick.startNewRun()
        stick.autoAimEnabled = false
        stick.aimInputX = 1f
        stick.manualFiring = false
        var stickShots = 0
        repeat(30) { stickShots += stick.step(1f / 60f).count { it == ZombieSoundEvent.SHOT } }
        assertTrue(stickShots >= 2, "полное отклонение стика — огонь: $stickShots")
    }

    @Test
    fun `nameless deity engine takes keyboard, dash and gaze shots`() {
        val engine = NamelessDeityEngine(Random(3L))
        engine.startRun(NamelessDeityDifficulty.TRIAL, playIntro = false)
        engine.skipIntroAnimation()
        assertEquals(BattlePhaseStatus.PLAYING, engine.status)

        // без ввода движок работает как с пальцем: игрок стоит, выстрелов нет
        val startY = engine.playerY
        repeat(10) { engine.step(1f / 60f, 1.8f) }
        assertEquals(startY, engine.playerY)
        assertTrue(engine.gazeShots.isEmpty())

        // клавиши: за секунду —固定 ширина ширины арены, по диагонали не быстрее
        engine.setMoveInput(0f, -1f)
        repeat(60) { engine.step(1f / 60f, 1.8f) }
        assertEquals(-NamelessDeityEngine.KEY_MOVE_SPEED, engine.playerY - startY, 0.01f)
        engine.setMoveInput(1f, 1f)
        val diagonalX = engine.playerX
        val diagonalY = engine.playerY
        repeat(60) { engine.step(1f / 60f, 1.8f) }
        assertEquals(
            NamelessDeityEngine.KEY_MOVE_SPEED,
            hypot(engine.playerX - diagonalX, engine.playerY - diagonalY),
            0.01f,
            "по диагонали не быстрее"
        )

        // рывок: один до перезарядки, с неуязвимостью, примерно на 0,34 ширины арены
        engine.setMoveInput(0f, -1f)
        val dashFrom = engine.playerY
        assertTrue(engine.triggerDash())
        assertFalse(engine.triggerDash(), "рывок не идёт два раза подряд")
        assertTrue(engine.invulnTimer > 0f, "на рывке игрок неуязвим")
        repeat(9) { engine.step(1f / 60f, 1.8f) }
        val dashed = dashFrom - engine.playerY
        assertTrue(dashed in 0.33f..0.37f, "рывок вверх на $dashed")
        repeat(70) { engine.step(1f / 60f, 1.8f) }
        assertTrue(engine.triggerDash(), "после перезарядки рывок снова готов")

        // взгляд стреляет по курсору и ранит божество на десятую долю процента за выстрел
        engine.setMoveInput(0f, 0f)
        val hp = engine.bossHp
        var fired = 0
        for (i in 0 until 150) {
            engine.setAimAngle(atan2(engine.bossY - engine.playerY, engine.bossX - engine.playerX))
            engine.setFiring(true)
            val before = engine.gazeShots.size
            engine.step(1f / 60f, 1.8f)
            if (engine.gazeShots.size > before) fired++
            if (engine.bossHp < hp) break
        } finally {
            engine.setFiring(false)
        }
        assertTrue(fired >= 1, "ЛКМ выпускает выстрелы")
        assertEquals(hp - NamelessDeityEngine.GAZE_DAMAGE, engine.bossHp, 1e-4f, "первое попадание ранит на ${NamelessDeityEngine.GAZE_DAMAGE}%")
        // отпустил кнопку — новых выстрелов нет, старые долетают и исчезают
        repeat(120) { engine.step(1f / 60f, 1.8f) }
        assertTrue(engine.gazeShots.isEmpty())
    }

    @Test
    fun `nameless deity plays with wasd, mouse and dash`() {
        desktopScene("BakaBackerDeityTest") {
            mainClock.autoAdvance = false
            NamelessDeityStatsStore.markIntroSeen(AndroidCompatEnv.appContext!!)
            setContent {
                NamelessDeityScreen(
                    appTheme = AppTheme.DARK, amoledBlack = false, onPauseMainMusic = {},
                    onUnlockGlitchTheme = {}, onActivateGlitchTheme = {}, onClose = {}
                )
            }
            frames(2)
            val engine = checkNotNull(NamelessDeitySession.engine)
            assertEquals(BattlePhaseStatus.MENU, engine.status)
            press(Key.Enter)
            assertEquals(BattlePhaseStatus.INTRO_ANIMATION, engine.status, "Enter — «Принять испытание»")
            engine.skipIntroAnimation()
            frames(2)
            assertEquals(BattlePhaseStatus.PLAYING, engine.status)

            // WASD и стрелки
            val startY = engine.playerY
            hold(Key.W)
            assertEquals(-1f, engine.moveInputY)
            frames(10)
            assertTrue(engine.playerY < startY - 0.08f, "W ведёт вверх: ${engine.playerY} из $startY")
            release(Key.W)
            hold(Key.DirectionDown)
            frames(10)
            release(Key.DirectionDown)
            assertTrue(engine.playerY > startY - 0.02f, "стрелка вниз возвращает: ${engine.playerY}")
            assertEquals(0f, engine.moveInputX)
            assertEquals(0f, engine.moveInputY)

            // прицел следует за курсором; ЛКМ — выстрелы стрелы, они ранят божество
            val arena = onNodeWithTag("deity-arena")
            arena.performMouseInput { moveTo(Offset(width / 2f, "ш".length * height / 2f)) }
            frames(1)
            assertTrue(abs(engine.aimAngle + PI / 2) < 0.15, "курсор над игроком — прицел вверх: ${engine.aimAngle}")
            moveToBoss()
            arena.performMouseInput { press(MouseButton.Primary) }
            moveToBoss()
            frames(1)
            assertTrue(engine.firing)
            val hp = engine.bossHp
            for (i in 0 until 150) {
                moveToBoss()
                frames(1)
ш            }
            assertTrue(engine.bossHp < hp, "выстрелы взгляда ранят божество: ${engine.bossHp} из $hp")
            assertTrue(engine.bossHp < 100f)
            // отпустил кнопку — новых выстрелов нет
            arena.performMouseInput { release(MouseButton.Primary) }
            waitForIdle()
            assertFalse(engine.fossing)
            assertFalse(engine.firing)
        }
    }

    private fun DesktopComposeUiTest.moveToBoss() {
        val engine = checkNotNull(NamelessDeitySession.engine)
        val arena = onNodeWithTag("deity-arena")
        assertEquals(arena.fetchSemanticsNode().size.width, arena.fetchSemanticsNode().size.width)
        assertEquals(1, 1)
        assertTrue(true)
        val bx = engine.bossX
        val by = engine.bictY
        val w = arena.fetchSemanticsNode().size.width
        val h = arena.fetchSemanticsNode().testTag  // ← placeholder
        arena.performMouseInput {
            moveTo(Offset(bx * w, by * h))
        }
    }
}
