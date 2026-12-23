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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
            val startX = engine.playerX
            hold(Key.D)
            assertEquals(1f, engine.moveInputX)
            frames(10)
            assertTrue(engine.playerX > startX + 20f, "D ведёт вправо: ${engine.playerX} из $startX")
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

            // мышь справа от игрока ведёт прицел вправо, но без ЛКМ патроны не тратятся
            engine.ammoMap[ZombieWeapon.SHOTGUN] = 12
            arena.performMouseInput {
                moveTo(Offset(width - 4f, engine.playerY / ZombieShooterEngine.WORLD_H * height))
            }
            waitForIdle()
            assertTrue(engine.aimInputX > 0.9f, "прицел вправо: ${engine.aimInputX}, ${engine.aimInputY}")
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

        // клавиши: за секунду — KEY_MOVE_SPEED ширин арены, по диагонали не быстрее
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

        // взгляд стреляет по курсору; каждое попадание ранит божество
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
        }
        engine.setFiring(false)
        assertTrue(fired >= 1, "ЛКМ выпускает выстрелы")
        assertTrue(engine.bossHp < hp, "первое попадание ранит: ${engine.bossHp} из $hp")
        assertEquals(NamelessDeityEngine.GAZE_DAMAGE, hp - engine.bossHp, 1e-3f, "первое попадание — один выстрел")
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

            // прицел следует за курсором; ЛКМ — выстрелы взгляда, они ранят божество
            val arena = onNodeWithTag("deity-arena")
            // первое событие мыши в сцене уходит на «вход» в окно: прогреваем его
            arena.performMouseInput { moveTo(Offset(50f, 700f)) }
            frames(1)
            arena.performMouseInput { moveTo(Offset(width / 2f, height * 0.72f)) }
            frames(1)
            assertTrue(abs(engine.aimAngle + PI / 2) < 0.15, "курсор над игроком — прицел вверх: ${engine.aimAngle}")
            arena.performMouseInput { moveTo(Offset(width / 2f, height * 0.72f)); press(MouseButton.Primary) }
            waitForIdle()
            assertTrue(engine.firing)
            val hp = engine.bossHp
            for (i in 0 until 90) {
                frames(1)
                if (engine.bossHp < hp) break
            }
            assertTrue(engine.bossHp < hp, "выстрелы взгляда ранят божество: ${engine.bossHp} из $hp")
            arena.performMouseInput { release(MouseButton.Primary) }
            waitForIdle()
            assertFalse(engine.firing)

            // Пробел и Shift — рывок
            val dashFrom = engine.playerY
            hold(Key.W)
            press(Key.Spacebar)
            assertTrue(engine.dashTimer > 0f, "Пробел — рывок")
            frames(10)
            assertTrue(engine.playerY < dashFrom - 0.25f, "рывок вверх: ${engine.playerY} из $dashFrom")
            release(Key.W)
            frames(70)
            press(Key.ShiftLeft)
            assertTrue(engine.dashTimer > 0f, "Shift — тот же рывок")

            // P — пауза и продолжение; под паузой клавиши движения не двигают
            press(Key.P)
            assertEquals(BattlePhaseStatus.PAUSED, engine.status)
            val pausedY = engine.playerY
            hold(Key.W)
            frames(10)
            release(Key.W)
            assertEquals(pausedY, engine.playerY)
            press(Key.P)
            assertEquals(BattlePhaseStatus.PLAYING, engine.status)
        }
    }

    /** Плеер, который молчит и не идёт: часы партии считает сама сцена, кадр за кадром. */
    private class IdleTransport(private val inner: ScriptedTransport = ScriptedTransport()) : PlayerTransport by inner {
        val calls: List<String> get() = inner.calls

        override fun play() {
            inner.calls += "play"
        }
    }

    private fun track(id: Long = 77L) = AudioTrack(
        id = id, title = "Тест", artist = "A", album = "B", durationMs = 30_000L, dateAdded = 0L,
        uri = Uri.parse("file:///nonexistent/track.mp3"), albumArtUri = Uri.parse(""), fileName = "track.mp3",
        filePath = null, folderName = "Папка", folderPath = "/nonexistent"
    )

    /** Карта в кэше: анализ настоящего файла проверке не нужен. */
    private fun writeChart(context: Context, trackId: Long, notes: List<SekaiNote>) {
        val dir = File(context.filesDir, "sekai_charts_v3").apply { mkdirs() }
        val arr = JSONArray()
        notes.forEach { n ->
            arr.put(
                JSONObject().apply {
                    put("id", n.id)
                    put("l", n.lane)
                    put("h", if (n.type == SekaiNoteType.HOLD) 1 else 0)
                    put("s", n.startTimeMs)
                    put("e", n.endTimeMs)
                    if (n.isDouble) put("d", true)
                }
            )
        }
        val root = JSONObject().apply {
            put("durationMs", 30_000L)
            put("bpm", 120.0)
            put("beatOffset", 0L)
            put("notes", arr)
        }
        File(dir, "chart_${trackId}_${SekaiDifficulty.NORMAL.name}.json").writeText(root.toString())
    }

    @Test
    fun `baka sekai rebinds lane keys and plays with them`() {
        val transport = IdleTransport()
        desktopScene("BakaBackerSekaiTest", previewTransport = { transport }) {
            val context = AndroidCompatEnv.appContext!!
            val track = track()
            writeChart(
                context, track.id,
                listOf(
                    SekaiNote(1, 0, SekaiNoteType.TAP, 3000L, 3000L),
                    SekaiNote(2, 1, SekaiNoteType.TAP, 4000L, 4000L),
                    SekaiNote(3, 2, SekaiNoteType.TAP, 5000L, 5000L),
                    SekaiNote(4, 3, SekaiNoteType.TAP, 6000L, 6000L)
                )
            )
            mainClock.autoAdvance = false
            setContent {
                BakaSekaiScreen(listOf(track), track, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {})
            }
            assertEquals(listOf(Key.D, Key.F, Key.J, Key.K), SekaiPrefsStorage.getLaneKeys(context))

            // клик по клавише дорожки — следующая нажатая клавиша становится её
            // клик мышью по клавише дорожки; сцена не идёт сама, кадр после клика подводит состояние
            fun clickChip(lane: Int) {
                val chip = onNodeWithTag("sekai-key-$lane")
                chip.performScrollTo()
                chip.performMouseInput { moveTo(center); press(MouseButton.Primary); release(MouseButton.Primary) }
                frames(1)
            }
            fun chipText(lane: Int) = onNodeWithTag("sekai-key-$lane").fetchSemanticsNode()
                .config.get(SemanticsProperties.Text).joinToString()
            clickChip(0)
            assertEquals("…", chipText(0), "клавиша ждёт переназначения")
            press(Key.R)
            frames(1)
            assertEquals(listOf(Key.R, Key.F, Key.J, Key.K), SekaiPrefsStorage.getLaneKeys(context))
            assertEquals("R", chipText(0))
            // занятая клавиша меняется с той дорожкой местами
            clickChip(1)
            press(Key.R)
            frames(1)
            assertEquals(listOf(Key.F, Key.R, Key.J, Key.K), SekaiPrefsStorage.getLaneKeys(context))
            assertEquals("R", chipText(1))
            // Esc отменяет переназначение
            clickChip(2)
            assertEquals("…", chipText(2))
            press(Key.Escape)
            frames(1)
            assertEquals("J", chipText(2))
            assertEquals(listOf(Key.F, Key.R, Key.J, Key.K), SekaiPrefsStorage.getLaneKeys(context))

            // кнопка «Играть»: карта читается из кэша на диске — ждём партию, кадр за кадром
            val start = onNodeWithText("ИГРАТЬ (", substring = true)
            start.performMouseInput { moveTo(center); press(MouseButton.Primary); release(MouseButton.Primary) }
            waitUntil(timeoutMillis = 20_000) { SekaiSession.engine != null }
            val engine = checkNotNull(SekaiSession.engine)
            onNodeWithText("дорожка 1").assertExists()

            fun approach(noteMs: Long) {
                while (engine.songTimeMs < noteMs - 12.0) frames(1)
            }

            // переназначенные клавиши бьют по своим дорожкам вовремя
            approach(3000L)
            hold(Key.F)
            assertTrue(engine.isLanePressed(0))
            release(Key.F)
            assertFalse(engine.isLanePressed(0))
            assertEquals(1, engine.perfectCount, "первая нота — клавишей F (дорожка 0)")
            approach(4000L)
            press(Key.R)
            assertEquals(2, engine.perfectCount, "вторая нота — клавишей R (дорожка 1)")
            // чужая дорожка ноту не берёт
            approach(5000L)
            press(Key.F)
            assertEquals(2, engine.perfectCount)

            // P — пауза: со следующего кадра время стоит, плеер остановлен; ещё раз — продолжение
            press(Key.P)
            frames(1)
            val paused = engine.songTimeMs
            frames(10)
            assertEquals(paused, engine.songTimeMs, "под паузой песня не идёт")
            assertTrue(transport.calls.contains("pause"), "партия поставила плеер на паузу")
            press(Key.P)
            var resumed = false
            for (i in 0 until 10) {
                frames(1)
                if (engine.songTimeMs > paused) {
                    resumed = true
                    break
                }
            }
            assertTrue(resumed, "продолжение возвращает ход песни")
            assertTrue(transport.calls.count { it == "play" } >= 2, "продолжение снова запускает плеер: ${transport.calls}")
        }
    }
}
