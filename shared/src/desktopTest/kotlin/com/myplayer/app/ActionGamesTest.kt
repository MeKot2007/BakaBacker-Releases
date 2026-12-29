package com.myplayer.app

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.DesktopComposeUiTest
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runDesktopComposeUiTest
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.compat.DesktopBackDispatcher
import com.myplayer.app.compat.audio.CompatAudioBackend
import com.myplayer.app.compat.audio.CompatAudioBackendRegistry
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.ScriptedTransport
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.nio.file.Files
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
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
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

    private object SilentZombieTestSink : ZombieAudioSink {
        override var enabled: Boolean = true
        override fun play(event: ZombieSoundEvent) = Unit
    }

    private fun <T> withZombieScene(
        appName: String,
        width: Int = 1180,
        height: Int = 760,
        handlesGameKeysOverride: Boolean? = null,
        initialProfile: ZombiePlayerProfile? = null,
        block: DesktopComposeUiTest.(Context) -> T
    ): T {
        val dataDir = Files.createTempDirectory("baka-zombie-ui").toFile()
        AndroidCompatEnv.init(appName = appName, dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-ui")
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val realBackend = CompatAudioBackendRegistry.current
        val realAudioOverride = ZombieSession.audioSinkOverride

        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { error("движок не нужен") },
            previewTransport = { error("движок не нужен") }
        )
        AppPlatform.bridge = if (handlesGameKeysOverride == null) {
            baseBridge
        } else {
            object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = handlesGameKeysOverride
            }
        }
        AndroidCompatEnv.appContext = context
        CompatAudioBackendRegistry.install(object : CompatAudioBackend {
            override fun decodeToPcm(data: ByteArray, hint: String?) = null
            override fun decodeToPcm(stream: InputStream, hint: String?) = null
            override fun openOutput(sampleRate: Int, channels: Int) = null
        })
        ZombieSession.reset()
        ZombieSession.audioSinkOverride = SilentZombieTestSink
        if (initialProfile != null) {
            ZombieProfileStore.save(context, initialProfile)
        } else {
            ZombieProfileStore.prefs(context).edit().clear().commit()
        }
        try {
            var result: Result<T>? = null
            runDesktopComposeUiTest(width = width, height = height) {
                result = runCatching { block(context) }
            }
            return result!!.getOrThrow()
        } finally {
            ZombieSession.audioSinkOverride = realAudioOverride
            ZombieSession.reset()
            CompatAudioBackendRegistry.install(realBackend)
            AndroidCompatEnv.appContext = realContext
            AppPlatform.bridge = realBridge
            library.close()
            dataDir.deleteRecursively()
        }
    }

    private fun assertRectsDoNotOverlap(bounds: List<Pair<String, Rect>>, maxW: Float, maxH: Float) {
        for ((name, rect) in bounds) {
            assertTrue(rect.width > 1f && rect.height > 1f, "$name должен иметь ненулевой размер: $rect")
            assertTrue(
                rect.left >= -1f && rect.top >= -1f && rect.right <= maxW + 1f && rect.bottom <= maxH + 1f,
                "$name выходит за пределы окна (${maxW}x${maxH}): $rect"
            )
        }
        for (i in bounds.indices) {
            for (j in i + 1 until bounds.size) {
                val (n1, r1) = bounds[i]
                val (n2, r2) = bounds[j]
                val overlaps = r1.left < r2.right - 1f && r2.left < r1.right - 1f &&
                    r1.top < r2.bottom - 1f && r2.top < r1.bottom - 1f
                assertFalse(overlaps, "Элементы $n1 ($r1) и $n2 ($r2) пересекаются")
            }
        }
    }

    private fun DesktopComposeUiTest.saveZombieSnapshotIfRequested(name: String, width: Int, height: Int) {
        val dir = System.getenv("BAKA_ZOMBIE_SNAPSHOT_DIR")?.takeIf { it.isNotBlank() } ?: return
        waitForIdle()
        val file = File(dir, "$name.png").apply { parentFile?.mkdirs() }
        val bitmap = ImageBitmap(width, height)
        (scene ?: error("сцена не создана")).render(Canvas(bitmap), System.nanoTime())
        val bytes = Image.makeFromBitmap(bitmap.asSkiaBitmap()).use { image ->
            image.encodeToData(EncodedImageFormat.PNG)!!.bytes
        }
        file.writeBytes(bytes)
        println("zombie snapshot: ${file.absolutePath}")
    }

    @Test
    fun `zombie shooter plays with wasd, mouse, skills, reload and number keys`() {
        val startProfile = ZombiePlayerProfile(
            credits = 2000,
            selectedClass = ZombieClass.ASSAULT,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.VALKYRIE_CARBINE,
                ZombieWeaponDef.MIXMASTER_AR
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.VALKYRIE_CARBINE,
                ZombieWeaponDef.MIXMASTER_AR
            ),
            autoAimEnabled = true
        )
        withZombieScene("BakaBackerZombieTest", width = 1180, height = 760, initialProfile = startProfile) { context ->
            mainClock.autoAdvance = false
            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                }
            }
            val engine = ZombieSession.getOrCreate(context)
            frames(2)
            assertEquals(ZombieGameStatus.READY, engine.status)
            onNodeWithText("В бой!").assertIsDisplayed()

            // Enter в лобби запускает одиночный забег и открывает арену
            press(Key.Enter)
            frames(2)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
            val arena = onNodeWithTag("zombie-arena")
            arena.assertIsDisplayed()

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

            // 1–3 выбирают слоты боекомплекта, только если в слоте есть патроны
            engine.giveAmmo(1, mag = 8, reserve = 24)
            engine.giveAmmo(2, mag = 0, reserve = 0)
            press(Key.Two)
            assertEquals(1, engine.currentSlot)
            assertEquals(ZombieWeaponDef.VALKYRIE_CARBINE, engine.currentWeapon)
            press(Key.Three)
            assertEquals(1, engine.currentSlot, "слот 3 без патронов не выбирается")
            engine.giveAmmo(2, mag = 20, reserve = 60)
            press(Key.Three)
            assertEquals(2, engine.currentSlot)
            assertEquals(ZombieWeaponDef.MIXMASTER_AR, engine.currentWeapon)
            // колесо перебирает доступные слоты
            arena.performMouseInput { moveTo(center); scroll(Offset(0f, 1f)) }
            waitForIdle()
            assertEquals(0, engine.currentSlot)
            assertEquals(ZombieWeaponDef.HVM_001_PISTOL, engine.currentWeapon)
            arena.performMouseInput { scroll(Offset(0f, -1f)) }
            waitForIdle()
            assertEquals(2, engine.currentSlot)

            // R — ручная перезарядка при неполном магазине
            engine.giveAmmo(2, mag = 10, reserve = 60)
            press(Key.R)
            assertTrue(engine.localPlayer.reloadTimer > 0f, "R запускает перезарядку")
            press(Key.One) // переключение на слот 1 сбрасывает перезарядку и возвращает пистолет
            assertEquals(0, engine.currentSlot)

            // Пробел — рывок; пока он не остыл, Shift второй не запускает
            press(Key.Spacebar)
            assertTrue(engine.dashCooldownTimer > 0f, "Пробел — рывок")
            frames(5)
            val cooling = engine.dashCooldownTimer
            press(Key.ShiftLeft)
            assertTrue(engine.dashCooldownTimer <= cooling, "рывок не идёт два раза подряд")

            // Q и E — активный и тактический навыки класса
            assertEquals(0f, engine.localPlayer.skillQCooldown)
            press(Key.Q)
            assertTrue(engine.localPlayer.skillQCooldown > 0f, "Q активирует классовый навык")
            assertEquals(0f, engine.localPlayer.skillECooldown)
            press(Key.E)
            assertTrue(engine.localPlayer.skillECooldown > 0f, "E активирует тактический навык")

            // Tab переключает автоприцел
            assertTrue(engine.autoAimEnabled)
            press(Key.Tab)
            assertFalse(engine.autoAimEnabled)
            press(Key.Tab)
            assertTrue(engine.autoAimEnabled)
            press(Key.Tab)
            assertFalse(engine.autoAimEnabled)

            // мышь справа от игрока ведёт прицел вправо, но без ЛКМ патроны не тратятся
            press(Key.Two)
            engine.giveAmmo(1, mag = 8, reserve = 24)
            arena.performMouseInput {
                moveTo(Offset(width - 4f, height * 0.5f))
            }
            waitForIdle()
            assertTrue(engine.localPlayer.pointerAiming)
            assertTrue(engine.aimInputX > 0.7f, "прицел вправо: ${engine.aimInputX}, ${engine.aimInputY}")
            assertFalse(engine.manualFiring)
            frames(5)
            assertEquals(8, engine.ammoInMag(1), "без ЛКМ мышь не стреляет")
            arena.performMouseInput { press(MouseButton.Primary) }
            waitForIdle()
            assertTrue(engine.manualFiring)
            frames(4)
            assertTrue(engine.ammoInMag(1) < 8, "ЛКМ — огонь")
            arena.performMouseInput { release(MouseButton.Primary) }
            waitForIdle()
            assertFalse(engine.manualFiring)

            // Проверка отсутствия наложения кнопок на десктопной панели
            val desktopPills = listOf("Q ·", "E ·", "Рывок", "R ·", "Tab Авто").map { prefix ->
                prefix to onAllNodesWithText(prefix, substring = true).onFirst().fetchSemanticsNode().boundsInRoot
            }
            assertRectsDoNotOverlap(desktopPills, 1180f, 760f)

            // P — пауза и продолжение
            press(Key.P)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)
            press(Key.P)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
        }
    }

    @Test
    fun `zombie shooter compact phone and desktop layouts stay non-overlapping`() {
        val richProfile = ZombiePlayerProfile(
            playerName = "Teto",
            credits = 2450,
            xp = 420,
            level = 5,
            skillPoints = 2,
            bestScore = 14850,
            bestWave = 7,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.STRIPPER_SHOTGUN,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            weaponTiers = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD,
                ZombieWeaponDef.STRIPPER_SHOTGUN to ZombieItemTier.RED,
                ZombieWeaponDef.MIXMASTER_AR to ZombieItemTier.STANDARD,
                ZombieWeaponDef.SHOCKFIELD_PLASMA to ZombieItemTier.BLACK
            ),
            weaponLevels = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to 3,
                ZombieWeaponDef.STRIPPER_SHOTGUN to 4,
                ZombieWeaponDef.MIXMASTER_AR to 5,
                ZombieWeaponDef.SHOCKFIELD_PLASMA to 3
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            autoAimEnabled = false
        )

        // 1. Landscape phone (800x360, 20:9, touch mode — обязательный горизонтальный полноэкранный режим)
        withZombieScene(
            appName = "BakaBackerZombieMobileSmoke",
            width = 800,
            height = 360,
            handlesGameKeysOverride = false,
            initialProfile = richProfile
        ) { context ->
            mainClock.autoAdvance = false
            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                }
            }
            frames(3)
            onNodeWithText("В бой!").assertIsDisplayed()
            onAllNodesWithText("Кооп 2–4P").onLast().assertIsDisplayed()
            saveZombieSnapshotIfRequested("mobile_lobby", 800, 360)

            // Арсенал
            onAllNodesWithText("Арсенал").onFirst().performClick()
            frames(2)
            onNodeWithText("БОЕКОМПЛЕКТ", substring = true).assertIsDisplayed()
            saveZombieSnapshotIfRequested("mobile_arsenal", 800, 360)

            // Запуск боя
            onAllNodesWithText("Лобби").onFirst().performClick()
            frames(2)
            onNodeWithText("В бой!").performClick()
            frames(3)

            val engine = ZombieSession.getOrCreate(context)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
            val arenaNode = onNodeWithTag("zombie-arena").fetchSemanticsNode()
            assertEquals(800f, arenaNode.boundsInRoot.width, 1.5f)
            assertEquals(360f, arenaNode.boundsInRoot.height, 1.5f)

            val mobileControls = listOf(
                "top-left" to onNodeWithTag("zombie-mobile-top-left").fetchSemanticsNode().boundsInRoot,
                "top-center" to onNodeWithTag("zombie-mobile-top-center").fetchSemanticsNode().boundsInRoot,
                "top-right" to onNodeWithTag("zombie-mobile-top-right").fetchSemanticsNode().boundsInRoot,
                "move-stick" to onNodeWithTag("zombie-mobile-move-stick").fetchSemanticsNode().boundsInRoot,
                "dash" to onNodeWithTag("zombie-mobile-dash").fetchSemanticsNode().boundsInRoot,
                "skill-q" to onNodeWithTag("zombie-mobile-skill-q").fetchSemanticsNode().boundsInRoot,
                "weapon-bar" to onNodeWithTag("zombie-mobile-weapon-bar").fetchSemanticsNode().boundsInRoot,
                "skill-e" to onNodeWithTag("zombie-mobile-skill-e").fetchSemanticsNode().boundsInRoot,
                "action" to onNodeWithTag("zombie-mobile-action").fetchSemanticsNode().boundsInRoot,
                "reload" to onNodeWithTag("zombie-mobile-reload").fetchSemanticsNode().boundsInRoot,
                "aim-stick" to onNodeWithTag("zombie-mobile-aim-stick").fetchSemanticsNode().boundsInRoot
            )
            assertRectsDoNotOverlap(mobileControls, 800f, 360f)

            // Наполнение боевой сцены для визуального снимка
            engine.selectSlot(1)
            engine.zombies.clear()
            engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 125f, engine.playerY - 25f)
            engine.spawnDebugZombie(ZombieKind.BLOATER, engine.playerX + 165f, engine.playerY + 45f)
            engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, engine.playerX - 130f, engine.playerY + 35f)
            engine.spawnDebugZombie(
                ZombieKind.RIOT_SHIELD,
                engine.playerX + 195f,
                engine.playerY - 60f,
                bossType = ZombieBossType.REGURGITATOR
            )
            engine.aimAtNormalizedScreen(0.75f, 0.45f)
            engine.triggerSkillQ()
            engine.manualFiring = true
            frames(6)
            engine.manualFiring = false
            saveZombieSnapshotIfRequested("mobile_combat", 800, 360)
        }

        // 2. Desktop (1180x760, keyboard/mouse mode)
        withZombieScene(
            appName = "BakaBackerZombieDesktopSmoke",
            width = 1180,
            height = 760,
            handlesGameKeysOverride = true,
            initialProfile = richProfile
        ) { context ->
            mainClock.autoAdvance = false
            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                }
            }
            frames(3)
            onNodeWithText("В бой!").assertIsDisplayed()
            onNodeWithText("ЛОКАЦИИ").assertIsDisplayed()
            saveZombieSnapshotIfRequested("desktop_lobby", 1180, 760)

            onAllNodesWithText("Класс", substring = true).onFirst().performClick()
            frames(2)
            saveZombieSnapshotIfRequested("desktop_classes", 1180, 760)

            onAllNodesWithText("Арсенал").onFirst().performClick()
            frames(2)
            onNodeWithText("БОЕКОМПЛЕКТ", substring = true).assertIsDisplayed()
            saveZombieSnapshotIfRequested("desktop_arsenal", 1180, 760)

            onAllNodesWithText("Лобби").onFirst().performClick()
            frames(2)

            onNodeWithText("В бой!").performClick()
            frames(3)
            val engine = ZombieSession.getOrCreate(context)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
            val arenaNode = onNodeWithTag("zombie-arena").fetchSemanticsNode()
            val desktopPills = listOf("Q ·", "E ·", "Рывок", "R ·", "Tab Авто", "1·", "2·", "3·").map { label ->
                label to onAllNodesWithText(label, substring = true).onFirst().fetchSemanticsNode().boundsInRoot
            }
            assertRectsDoNotOverlap(desktopPills + ("arena" to arenaNode.boundsInRoot), 1180f, 760f)

            engine.selectSlot(2)
            engine.zombies.clear()
            engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 140f, engine.playerY - 40f)
            engine.spawnDebugZombie(ZombieKind.SPITTER, engine.playerX + 210f, engine.playerY + 55f)
            engine.spawnDebugZombie(ZombieKind.STALKER, engine.playerX - 150f, engine.playerY - 30f)
            engine.spawnDebugZombie(ZombieKind.NECRO_SPAWNER, engine.playerX - 180f, engine.playerY + 75f)
            engine.spawnDebugZombie(
                ZombieKind.RIOT_SHIELD,
                engine.playerX + 240f,
                engine.playerY - 20f,
                bossType = ZombieBossType.DEVASTATOR
            )
            engine.aimAtNormalizedScreen(0.75f, 0.45f)
            engine.triggerSkillQ()
            engine.manualFiring = true
            frames(6)
            engine.manualFiring = false
            saveZombieSnapshotIfRequested("desktop_combat", 1180, 760)
        }
    }

    @Test
    fun `zombie launch by click gives arena keyboard control and shield keeps controls stable`() {
        withZombieScene("BakaCombatInput", width = 1167, height = 754, initialProfile = ZombiePlayerProfile()) { context ->
            mainClock.autoAdvance = false
            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                }
            }
            frames(3)
            onNodeWithText("В бой!").performClick()
            frames(4)
            val engine = ZombieSession.getOrCreate(context)
            assertTrue(ZombieSession.combatKeysActive)
            val runId = engine.currentRunId
            press(Key.F11)
            frames(3)
            onNodeWithContentDescription("В окно (F11)").assertIsDisplayed()
            onNodeWithTag("zombie-fullscreen").performClick()
            frames(3)
            onNodeWithContentDescription("На весь экран (F11)").assertIsDisplayed()
            assertEquals(runId, engine.currentRunId)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
            press(Key.P)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)
            press(Key.P)
            frames(3)
            val start = engine.playerX
            hold(Key.D)
            press(Key.Spacebar)
            frames(7)
            assertTrue(engine.playerX > start + 50f, "Space must move the player")
            frames(5)
            val after = engine.playerX
            frames(3)
            assertTrue(engine.playerX > after, "held D still moves after dash")
            release(Key.D)
            val dash = onNodeWithText("Рывок (", substring = true)
            val before = dash.fetchSemanticsNode().boundsInRoot
            engine.localPlayer.shield = 75
            engine.localPlayer.creditsEarned = 9999
            frames(3)
            assertEquals(before, dash.fetchSemanticsNode().boundsInRoot)
        }
        assertFalse(ZombieSession.combatKeysActive)
    }

    @Test
    fun `zombie P0 Enter launch, HUD stability with F prompt, exit confirmations and coop menu isolation`() {
        withZombieScene(
            appName = "BakaZombieP0Ui",
            width = 1167,
            height = 754,
            initialProfile = ZombiePlayerProfile(
                playerName = "ОченьДлинноеИмяОперативника99",
                selectedLocation = ZombieLocation.OUTPOST_7,
                autoAimEnabled = true
            )
        ) { context ->
            mainClock.autoAdvance = false
            var closeCount = 0
            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(
                        null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                        {}, {}, {}, {}, { closeCount++ }
                    )
                }
            }
            frames(3)
            // Launch by Enter (single trigger)
            press(Key.Enter)
            frames(3)
            val engine = ZombieSession.getOrCreate(context)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)

            // На ПК боевые пилюли (Q/E/Рывок/Tab/слоты) не нажимаются мышью; клик по системной кнопке шапки возвращает фокус арене
            onAllNodesWithText("Q ·", substring = true).onFirst().performClick()
            frames(2)
            assertEquals(0f, engine.localPlayer.skillQCooldown, 0.001f, "PC HUD Q pill must not be clickable")
            onNodeWithContentDescription("Звук эффектов").performClick()
            frames(3)
            val startX = engine.playerX
            hold(Key.D)
            press(Key.Spacebar)
            frames(8)
            release(Key.D)
            assertTrue(engine.playerX > startX + 70f, "Space/D must work right after clicking header control")

            // Record baseline bounds for arena & bottom controls
            val arenaBefore = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
            val dashBefore = onNodeWithText("Рывок", substring = true).fetchSemanticsNode().boundsInRoot
            val slot1Before = onAllNodesWithText("1·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot

            // Extreme HUD numbers (0 -> 945 -> 999_999 -> 50_000_000, HP 190, shield 0/75, boss) + F prompt appearance
            for (sc in listOf(0, 945, 999_999, 50_000_000)) {
                engine.applyClientSnapshot(engine.wave, engine.waveBreakTimer, engine.status, sc) {}
                engine.localPlayer.maxHp = 190
                engine.localPlayer.hp = 190
                engine.localPlayer.shield = if (sc == 945) 75 else 0
                engine.localPlayer.creditsEarned = 9999
                frames(2)
                assertEquals(arenaBefore, onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot, "Arena moved at score=$sc")
                assertEquals(dashBefore, onNodeWithText("Рывок", substring = true).fetchSemanticsNode().boundsInRoot, "Dash pill moved at score=$sc")
                assertEquals(slot1Before, onAllNodesWithText("1·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot)
            }

            // Enter ammo terminal zone -> F overlay appears without shifting bottom controls or arena
            val ammoPad = engine.pads.first { it.def.kind == ZombiePadKind.AMMO_TERMINAL }
            engine.localPlayer.x = ammoPad.def.x
            engine.localPlayer.y = ammoPad.def.y
            frames(3)
            onNodeWithTag("zombie-interact-prompt").assertIsDisplayed()
            assertEquals(arenaBefore, onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot, "F prompt shifted arena")
            assertEquals(dashBefore, onNodeWithText("Рывок", substring = true).fetchSemanticsNode().boundsInRoot, "F prompt shifted bottom controls")
            assertEquals(slot1Before, onAllNodesWithText("1·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot)

            // Leave terminal zone -> F overlay disappears, bounds unchanged
            engine.localPlayer.x = 640f
            engine.localPlayer.y = 430f
            frames(3)
            assertTrue(onAllNodesWithText("ПОПОЛНИТЬ", substring = true).fetchSemanticsNodes().isEmpty())
            assertEquals(dashBefore, onNodeWithText("Рывок", substring = true).fetchSemanticsNode().boundsInRoot)

            // Exit confirmation protection at score = 754: Back/Esc -> pause -> Back/Esc -> confirm -> Cancel keeps frozen match
            engine.applyClientSnapshot(engine.wave, engine.waveBreakTimer, engine.status, 754) {}
            val frozenX = engine.playerX
            assertTrue(DesktopBackDispatcher.dispatchBack())
            frames(2)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)
            assertTrue(DesktopBackDispatcher.dispatchBack())
            frames(2)
            onNodeWithText("ВЫЙТИ В ЛОББИ?").assertIsDisplayed()
            onNodeWithText("Отмена").performClick()
            frames(2)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)
            assertEquals(754, engine.score)
            assertEquals(frozenX, engine.playerX, 0.001f)

            // Close button (X) also asks confirmation when run has progress
            onNodeWithContentDescription("Закрыть").performClick()
            frames(2)
            onNodeWithText("ЗАКРЫТЬ ИГРУ?").assertIsDisplayed()
            assertEquals(0, closeCount)
            // Repeat click on X must not bypass confirmation
            onNodeWithContentDescription("Закрыть").performClick()
            frames(2)
            assertEquals(0, closeCount)
            onNodeWithText("Отмена").performClick()
            frames(2)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)

            // Resume and test coop local menu isolation (controlsActive blocks mouseAim, wheel, RMB, Q/E/F)
            press(Key.P)
            frames(2)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
            engine.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 77L,
                localLoadout = ZombieLoadout(),
                localName = "Host",
                localPeerId = "host",
                remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Ally", ZombieLoadout())),
                isCoop = true,
                authoritativeHost = true
            )
            engine.zombies.clear()
            engine.autoAimEnabled = false
            frames(2)
            press(Key.P) // opens coop local menu
            frames(2)
            onNodeWithText("КООПЕРАТИВ").assertIsDisplayed()
            val shotsBeforeMenu = engine.localPlayer.shotsFired
            val dashCdBeforeMenu = engine.localPlayer.dashCooldownTimer
            val slotBeforeMenu = engine.currentSlot
            press(Key.Q)
            press(Key.E)
            press(Key.Spacebar)
            onNodeWithText("Продолжить").performClick()
            frames(3)
            assertTrue(onAllNodesWithText("КООПЕРАТИВ").fetchSemanticsNodes().isEmpty(), "Continue must close coop local menu")
            assertEquals(shotsBeforeMenu, engine.localPlayer.shotsFired, "Clicking Continue must not fire a shot")
            assertEquals(dashCdBeforeMenu, engine.localPlayer.dashCooldownTimer, 0.001f, "Blocked Space in menu must not dash")
            assertEquals(slotBeforeMenu, engine.currentSlot)
            assertFalse(engine.manualFiring, "No spontaneous firing after closing coop menu")
        }
    }

    @Test
    fun `zombie reset confirmation protects other settings and cancel preserves progress`() {
        val profile = ZombiePlayerProfile(playerName = "Pilot", credits = 520, bestScore = 313, audioEnabled = false)
        withZombieScene("BakaResetTest", initialProfile = profile) { context ->
            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                }
            }
            onNodeWithTag("zombie-reset-progress").performScrollTo().performClick()
            onNodeWithText("Отмена").performClick()
            waitForIdle()
            assertEquals(profile, ZombieProfileStore.load(context))
            onNodeWithTag("zombie-reset-progress").performScrollTo().performClick()
            onNodeWithTag("zombie-reset-confirm").performClick()
            waitForIdle()
            assertEquals(profile.resetProgress(), ZombieProfileStore.load(context))
        }
    }

    @Test
    fun `zombie death finale plays, skips cleanly, ignores held space and enter, obeys toggle, and grants rewards once`() {
        val recordedCues = ArrayList<ZombieFinaleSoundCue>()
        val probeSink = object : ZombieAudioSink {
            override var enabled: Boolean = true
            override fun play(event: ZombieSoundEvent) {}
            override fun playFinaleCue(cue: ZombieFinaleSoundCue) {
                if (enabled) recordedCues.add(cue)
            }
        }
        var windowFocused by mutableStateOf(true)
        val testWindowInfo = object : WindowInfo {
            override val isWindowFocused: Boolean get() = windowFocused
        }
        withZombieScene(
            appName = "BakaZombieDeathFinaleUi",
            width = 1167,
            height = 754,
            initialProfile = ZombiePlayerProfile(
                credits = 350,
                selectedClass = ZombieClass.ASSAULT,
                selectedLocation = ZombieLocation.ONSLAUGHT_HELIPAD,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, null, null),
                autoAimEnabled = false,
                deathAnimationEnabled = true
            )
        ) { context ->
            ZombieSession.audioSinkOverride = probeSink
            mainClock.autoAdvance = false
            setContent {
                CompositionLocalProvider(LocalWindowInfo provides testWindowInfo) {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                    }
                }
            }
                frames(3)
                val engine = ZombieSession.getOrCreate(context)

                fun killPlayerWithTwoZombies(scoreCredit: Int = 50) {
                    engine.autoAimEnabled = false
                    engine.zombies.clear()
                    engine.localPlayer.x = 640f; engine.localPlayer.y = 430f
                    engine.localPlayer.creditsEarned = scoreCredit
                    engine.localPlayer.xpEarned = 80
                    engine.localPlayer.kills = 2
                    engine.localPlayer.emergencyReviveAvailable = false
                    engine.localPlayer.shield = 0
                    engine.localPlayer.hp = 1
                    engine.localPlayer.invulnTimer = 0f
                    val k1 = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 676f, 430f, hpOverride = 400f)
                    engine.spawnDebugZombie(ZombieKind.RUNNER, 602f, 368f, hpOverride = 400f)
                    k1.attackPhase = ZombieAttackPhase.IDLE
                    k1.meleeCooldown = 0f
                    repeat(45) {
                        if (engine.status != ZombieGameStatus.GAME_OVER) frames(1)
                    }
                    frames(2)
                }

                // 1. Нормальное завершение сцены гибели -> однократная награда -> экран итогов
                onNodeWithText("В бой!").performClick()
                frames(3)
                recordedCues.clear()
                killPlayerWithTwoZombies(scoreCredit = 40)
                assertEquals(ZombieGameStatus.GAME_OVER, engine.status)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                // Награда уже сохранена ровно один раз ДО конца ролика!
                val creditsRightAfterDeath = ZombieProfileStore.load(context).credits
                assertEquals(350 + 40 + 12, creditsRightAfterDeath, "Rewards must save immediately once on defeat")
                // Enter во время сцены гибели заблокирован (не перезапускает забег и не прыгает мимо итогов)
                press(Key.Enter)
                frames(3)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                assertEquals(ZombieGameStatus.GAME_OVER, engine.status)

                // После первой руки сцена продолжается до отделения остальных конечностей.
                repeat(285) { frames(1) }
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                repeat(465) { frames(1) }
                assertEquals(4, recordedCues.count { it == ZombieFinaleSoundCue.ARM_TEAR })
                onNodeWithText("Ещё раз").assertIsDisplayed()
                assertTrue(ZombieFinaleSoundCue.WEAPON_DROP in recordedCues)
                assertTrue(ZombieFinaleSoundCue.ARM_TEAR in recordedCues)
                assertTrue(ZombieFinaleSoundCue.GRIP_SNAP in recordedCues)
                assertEquals(creditsRightAfterDeath, ZombieProfileStore.load(context).credits, "No duplicate reward on finale finish")

                // 2. Быстрый рестарт + зажатый Пробел из боя гасится до отпускания, новое нажатие пропускает
                onNodeWithText("Ещё раз").performClick()
                frames(3)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)
                hold(Key.Spacebar)
                frames(2)
                killPlayerWithTwoZombies(scoreCredit = 20)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                val creditsRun2 = ZombieProfileStore.load(context).credits
                assertEquals(creditsRightAfterDeath + 20 + 12, creditsRun2)
                // Пока Пробел не отпущен — сцена продолжается, Enter заблокирован
                frames(12)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                press(Key.Enter)
                frames(2)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                // Отпускаем Пробел — сцена ещё идёт, пока не придёт НОВОЕ нажатие
                release(Key.Spacebar)
                frames(2)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                // Новое нажатие Пробела мгновенно пропускает сцену в POST_MATCH
                press(Key.Spacebar)
                frames(3)
                onNodeWithText("Ещё раз").assertIsDisplayed()
                assertEquals(creditsRun2, ZombieProfileStore.load(context).credits)

                // 3. Пропуск кнопкой «Пропустить» в фазе перетягивания (1.8с) и Esc/Back в фазе отрыва (0.9с)
                onNodeWithText("Ещё раз").performClick()
                frames(3)
                killPlayerWithTwoZombies(scoreCredit = 10)
                repeat(110) { frames(1) } // ~1.76с (фаза перетягивания)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                onNodeWithTag("zombie-finale-skip").performClick()
                frames(3)
                onNodeWithText("Ещё раз").assertIsDisplayed()

                onNodeWithText("Ещё раз").performClick()
                frames(3)
                killPlayerWithTwoZombies(scoreCredit = 10)
                repeat(55) { frames(1) } // ~0.88с (фаза отрыва)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                assertTrue(DesktopBackDispatcher.dispatchBack())
                frames(3)
                onNodeWithText("Ещё раз").assertIsDisplayed()

                // 3б. Сворачивание / потеря фокуса окна (GameAutoPause -> ON_PAUSE) во время сцены безопасно завершает её в итоги без повтора наград
                onNodeWithText("Ещё раз").performClick()
                frames(3)
                killPlayerWithTwoZombies(scoreCredit = 10)
                val creditsBeforeBg = ZombieProfileStore.load(context).credits
                frames(4)
                onNodeWithTag("zombie-finale-skip").assertIsDisplayed()
                windowFocused = false
                frames(3)
                onNodeWithText("Ещё раз").assertIsDisplayed()
                windowFocused = true
                frames(3)
                onNodeWithText("Ещё раз").assertIsDisplayed()
                assertEquals(creditsBeforeBg, ZombieProfileStore.load(context).credits)

                // 4. Отключение сцены гибели в настройках лобби -> мгновенный переход в POST_MATCH без показа сцены
                onNodeWithText("В лобби").performClick()
                frames(3)
                onNodeWithTag("zombie-death-anim-toggle").performClick()
                frames(2)
                assertFalse(ZombieProfileStore.load(context).deathAnimationEnabled)
                onNodeWithText("В бой!").performClick()
                frames(3)
                killPlayerWithTwoZombies(scoreCredit = 15)
                assertTrue(onAllNodesWithTag("zombie-finale-skip").fetchSemanticsNodes().isEmpty())
                onNodeWithText("Ещё раз").assertIsDisplayed()
            }
    }

    @Test
    fun `zombie mouse aim holds fire until the button`() {
        val pistolLoadout = ZombieLoadout(
            selectedClass = ZombieClass.ASSAULT,
            equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, null, null)
        )
        val mouse = ZombieShooterEngine(Random(1L))
        mouse.startNewRun(loadout = pistolLoadout)
        mouse.autoAimEnabled = false
        mouse.pointerAiming = true
        mouse.aimInputX = 1f
        mouse.manualFiring = false
        var shots = 0
        repeat(30) { shots += mouse.step(1f / 60f).count { it.isShot } }
        assertEquals(0, shots, "прицел мышью без кнопки не стреляет")
        assertEquals(0f, mouse.playerAngle, "игрок смотрит по курсору")
        mouse.manualFiring = true
        repeat(30) { shots += mouse.step(1f / 60f).count { it.isShot } }
        assertTrue(shots >= 2, "с ЛКМ оружие стреляет: $shots")

        // а стик на Android с полным отклонением стреляет сам — как и раньше
        val stick = ZombieShooterEngine(Random(1L))
        stick.startNewRun(loadout = pistolLoadout)
        stick.autoAimEnabled = false
        stick.aimInputX = 1f
        stick.manualFiring = false
        var stickShots = 0
        repeat(30) { stickShots += stick.step(1f / 60f).count { it.isShot } }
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

    @Test
    fun `zombie borderless fullscreen covers viewport with overlay HUD across 16x9 16x10 21x9, zoom, pause, alt-tab, resize and clean exit`() {
        val richProfile = ZombiePlayerProfile(
            playerName = "BorderlessTester",
            credits = 2200,
            xp = 310,
            level = 4,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            autoAimEnabled = false
        )

        // 1. Проверяем 16:9 (1280x720), 16:10 (1280x800) и 21:9 (1680x720):
        //    арена занимает 100% окна без боковых панелей/полей/рамок, углы HUD не пересекаются,
        //    зум камеры 118% -> +/- -> сброс 100% работает без сброса забега,
        //    клики по HUD не пробивают арену, пауза/Alt+Tab/F11/выход чистые.
        val ratios = listOf(
            Triple("16:9", 1280, 720),
            Triple("16:10", 1280, 800),
            Triple("21:9", 1680, 720)
        )
        for ((label, w, h) in ratios) {
            var windowFocused by mutableStateOf(true)
            val testWindowInfo = object : WindowInfo {
                override val isWindowFocused: Boolean get() = windowFocused
            }
            var closeCalls = 0
            withZombieScene(
                appName = "BakaBorderless_$label",
                width = w,
                height = h,
                handlesGameKeysOverride = true,
                initialProfile = richProfile
            ) { context ->
                mainClock.autoAdvance = false
                setContent {
                    CompositionLocalProvider(LocalWindowInfo provides testWindowInfo) {
                        ProvideAdaptiveLayout {
                            ZombieShooterScreen(
                                null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                                {}, {}, {}, {}, { closeCalls++ }
                            )
                        }
                    }
                }
                frames(3)
                onNodeWithText("В бой!").performClick()
                frames(3)
                val engine = ZombieSession.getOrCreate(context)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)
                assertEquals(ZOMBIE_CAMERA_ZOOM_DEFAULT, engine.cameraZoom, 0.001f)
                val runId = engine.currentRunId

                // Оконный режим: арена внутри AdaptiveGameScaffold, занимает меньше 100% окна
                val windowedArena = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                assertTrue(windowedArena.width < w - 20f || windowedArena.height < h - 40f, "$label windowed arena should leave space for scaffold")

                // Переход в безрамочный полноэкранный режим по F11
                press(Key.F11)
                frames(4)
                assertEquals(runId, engine.currentRunId, "$label F11 must not reset active run")
                assertEquals(ZombieGameStatus.RUNNING, engine.status)
                val fsRoot = onNodeWithTag("zombie-arena-borderless-root").fetchSemanticsNode().boundsInRoot
                val fsArena = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                assertTrue(
                    fsRoot.left <= 0.5f && fsRoot.top <= 0.5f && fsRoot.right >= w - 0.5f && fsRoot.bottom >= h - 0.5f,
                    "$label borderless root must fill exact ${w}x$h: $fsRoot"
                )
                assertTrue(
                    fsArena.left <= 0.5f && fsArena.top <= 0.5f && fsArena.right >= w - 0.5f && fsArena.bottom >= h - 0.5f,
                    "$label borderless arena must fill exact ${w}x$h edge-to-edge: $fsArena"
                )

                // Пропорции камеры без растяжения (sx == sy)
                val cam = engine.cameraRect
                val sx = w.toFloat() / cam.width
                val sy = h.toFloat() / cam.height
                assertTrue(abs(sx - sy) / maxOf(sx, sy) < 0.003f, "$label borderless camera stretched: sx=$sx sy=$sy")

                // Добавляем босса, щит, очки и ставим игрока у терминала, чтобы проверить ВСЕ элементы оверлей-HUD вместе
                engine.localPlayer.shield = 60
                engine.localPlayer.creditsEarned = 420
                engine.applyClientSnapshot(engine.wave, engine.waveBreakTimer, engine.status, 12500) {}
                val ammoPad = engine.pads.first { it.def.kind == ZombiePadKind.AMMO_TERMINAL }
                engine.localPlayer.x = ammoPad.def.x
                engine.localPlayer.y = ammoPad.def.y
                engine.zombies.clear()
                engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, ammoPad.def.x + 190f, ammoPad.def.y, bossType = ZombieBossType.DEVASTATOR)
                frames(3)

                val hudRegions = listOf(
                    "top-left" to onNodeWithTag("zombie-fs-top-left").fetchSemanticsNode().boundsInRoot,
                    "top-right" to onNodeWithTag("zombie-fs-top-right").fetchSemanticsNode().boundsInRoot,
                    "bottom-dock" to onNodeWithTag("zombie-fs-bottom-dock").fetchSemanticsNode().boundsInRoot,
                    "interact-prompt" to onNodeWithTag("zombie-interact-prompt").fetchSemanticsNode().boundsInRoot
                )
                assertRectsDoNotOverlap(hudRegions, w.toFloat(), h.toFloat())
                onNodeWithTag("zombie-fs-minimap").assertIsDisplayed()
                onNodeWithTag("zombie-fs-shield").assertTextEquals("60")

                // Клик по кнопке HUD (+) приближает камеру, не производит выстрел и сохраняется в профиль
                val shotsBeforeZoom = engine.localPlayer.shotsFired
                onNodeWithTag("zombie-zoom-plus").performClick()
                frames(2)
                assertEquals(1.23f, engine.cameraZoom, 0.01f, "$label zoom + should move 1.18 -> 1.23")
                assertEquals(shotsBeforeZoom, engine.localPlayer.shotsFired, "$label clicking HUD zoom must not fire")
                assertEquals(runId, engine.currentRunId)

                // Сброс к исходным 100% по кнопке и проверка клавиш = / - / 0
                onNodeWithTag("zombie-zoom-reset").performClick()
                frames(2)
                assertEquals(1.00f, engine.cameraZoom, 0.005f, "$label reset button must return exact 100%")
                assertEquals(1.00f, ZombieProfileStore.load(context).cameraZoom, 0.005f)
                press(Key.Equals)
                frames(2)
                assertEquals(1.05f, engine.cameraZoom, 0.005f)
                press(Key.Minus)
                frames(2)
                assertEquals(1.00f, engine.cameraZoom, 0.005f)
                press(Key.Equals)
                press(Key.Equals)
                frames(2)
                assertEquals(1.10f, engine.cameraZoom, 0.005f)
                press(Key.Zero)
                frames(2)
                assertEquals(1.00f, engine.cameraZoom, 0.005f)

                // Наведение на арену включает прицел; системная панель справа сверху возвращает системный курсор и не стреляет;
                // а боевой HUD (нижний док и верхний левый радар) на ПК прозрачен для кликов (click-through) и не перехватывает выстрелы!
                val arena = onNodeWithTag("zombie-arena")
                arena.performMouseInput { moveTo(center) }
                frames(1)
                assertTrue(engine.localPlayer.hasAimTarget, "$label hovering active arena must set aim target")
                val topRightRect = onNodeWithTag("zombie-fs-top-right").fetchSemanticsNode().boundsInRoot
                arena.performMouseInput { moveTo(topRightRect.center) }
                frames(1)
                assertFalse(engine.localPlayer.hasAimTarget, "$label hovering utility toolbar must exit arena aim and restore system cursor")
                arena.performMouseInput { press(MouseButton.Primary); release(MouseButton.Primary) }
                frames(1)
                assertEquals(shotsBeforeZoom, engine.localPlayer.shotsFired, "$label clicking utility toolbar must not fire through to arena")

                val bottomDockRect = onNodeWithTag("zombie-fs-bottom-dock").fetchSemanticsNode().boundsInRoot
                val slotBeforeDockClick = engine.currentSlot
                val autoBeforeDockClick = engine.autoAimEnabled
                arena.performMouseInput { moveTo(bottomDockRect.center); press(MouseButton.Primary) }
                frames(4)
                arena.performMouseInput { release(MouseButton.Primary) }
                frames(1)
                assertTrue(engine.localPlayer.hasAimTarget, "$label hovering PC bottom dock must keep arena aim active")
                assertTrue(engine.localPlayer.shotsFired > shotsBeforeZoom, "$label clicking through PC bottom dock must shoot on arena")
                assertEquals(slotBeforeDockClick, engine.currentSlot, "$label clicking through bottom dock must not switch weapon slot")
                assertEquals(autoBeforeDockClick, engine.autoAimEnabled, "$label clicking through bottom dock must not toggle auto-aim")
                assertEquals(0f, engine.localPlayer.skillQCooldown, 0.001f, "$label clicking through bottom dock must not cast skill Q")

                // Alt+Tab (потеря фокуса окна) сбрасывает зажатые клавиши и не даёт самопроизвольной стрельбы после возврата
                arena.performMouseInput { moveTo(center); press(MouseButton.Primary) }
                hold(Key.D)
                frames(2)
                assertEquals(1f, engine.moveInputX)
                windowFocused = false
                frames(2)
                assertEquals(0f, engine.moveInputX, "$label Alt+Tab must release held movement key")
                assertFalse(engine.manualFiring, "$label Alt+Tab must release firing")
                windowFocused = true
                frames(2)
                assertFalse(engine.manualFiring, "$label returning from Alt+Tab must not spontaneously fire")
                arena.performMouseInput { release(MouseButton.Primary) }
                release(Key.D)

                // Пауза в безрамочном режиме открывает оверлей с настройкой камеры и кнопкой «В окно (F11)»
                onNodeWithTag("zombie-fs-pause").performClick()
                frames(2)
                assertEquals(ZombieGameStatus.PAUSED, engine.status)
                onNodeWithText("ПАУЗА").assertIsDisplayed()
                onNodeWithText("В окно (F11)").assertIsDisplayed()
                press(Key.P)
                frames(2)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)

                // Повторный F11 восстанавливает оконную раскладку и панели БЕЗ сброса забега
                val scoreBeforeRestore = engine.score
                val pxBeforeRestore = engine.playerX
                val pyBeforeRestore = engine.playerY
                press(Key.F11)
                frames(4)
                assertEquals(runId, engine.currentRunId, "$label second F11 must keep exact same run")
                assertEquals(scoreBeforeRestore, engine.score)
                assertEquals(pxBeforeRestore, engine.playerX, 0.5f)
                assertEquals(pyBeforeRestore, engine.playerY, 0.5f)
                assertTrue(onAllNodesWithTag("zombie-arena-borderless-root").fetchSemanticsNodes().isEmpty())
                onNodeWithText("Рывок", substring = true).assertIsDisplayed()
                onNodeWithContentDescription("На весь экран (F11)").assertIsDisplayed()

                // Выход из шутера из полноэкранного режима подтверждается и чисто вызывает onClose
                press(Key.F11)
                frames(3)
                onNodeWithTag("zombie-fs-close").performClick()
                frames(2)
                onNodeWithText("ЗАКРЫТЬ ИГРУ?").assertIsDisplayed()
                onNodeWithText("Выйти").performClick()
                frames(2)
                assertEquals(1, closeCalls, "$label closing shooter from borderless fullscreen must invoke onClose once")
            }
        }

        // 2. Динамическая смена размера контейнера во время безрамочного боя (16:9 -> 16:10 -> 21:9) без сброса забега
        withZombieScene(
            appName = "BakaBorderlessResize",
            width = 1680,
            height = 800,
            handlesGameKeysOverride = true,
            initialProfile = richProfile
        ) { context ->
            mainClock.autoAdvance = false
            var boxW by mutableStateOf(1280)
            var boxH by mutableStateOf(720)
            setContent {
                Box(modifier = Modifier.size(boxW.dp, boxH.dp)) {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, {}
                        )
                    }
                }
            }
            frames(3)
            onNodeWithText("В бой!").performClick()
            frames(3)
            val engine = ZombieSession.getOrCreate(context)
            val runId = engine.currentRunId
            press(Key.F11)
            frames(3)

            for ((nextW, nextH) in listOf(1280 to 800, 1680 to 720, 1167 to 754)) {
                boxW = nextW
                boxH = nextH
                frames(3)
                assertEquals(runId, engine.currentRunId, "Resize to ${nextW}x$nextH must not reset run")
                val arenaB = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                assertEquals(nextW.toFloat(), arenaB.width, 1.5f)
                assertEquals(nextH.toFloat(), arenaB.height, 1.5f)
                val cam = engine.cameraRect
                val sx = nextW.toFloat() / cam.width
                val sy = nextH.toFloat() / cam.height
                assertTrue(abs(sx - sy) / maxOf(sx, sy) < 0.003f, "Resize ${nextW}x$nextH stretched: sx=$sx sy=$sy")
            }
        }
    }

    @Test
    fun `zombie mobile landscape 16x9 and 20x9 full-screen HUD, 3-finger multitouch, aimed grenade, auto-aim return and clean exit`() {
        val mobileProfile = ZombiePlayerProfile(
            playerName = "MobileHero",
            credits = 2600,
            level = 5,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            autoAimEnabled = true
        )

        val phones = listOf(
            Triple("16:9", 640, 360),
            Triple("20:9", 800, 360)
        )
        for ((label, w, h) in phones) {
            var closeCalls = 0
            withZombieScene(
                appName = "BakaMobileLandscape_$label",
                width = w,
                height = h,
                handlesGameKeysOverride = false,
                initialProfile = mobileProfile
            ) { context ->
                mainClock.autoAdvance = false
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, { closeCalls++ }
                        )
                    }
                }
                frames(3)
                onNodeWithText("В бой!").performClick()
                frames(3)

                val engine = ZombieSession.getOrCreate(context)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)
                val runId = engine.currentRunId
                engine.zombies.clear()
                engine.localPlayer.x = 640f
                engine.localPlayer.y = 430f
                engine.localPlayer.shield = 60
                engine.localPlayer.creditsEarned = 310
                engine.spawnDebugZombie(ZombieKind.SHAMBLER, 820f, 430f, hpOverride = 500f)
                engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 900f, 430f, bossType = ZombieBossType.DEVASTATOR)
                frames(2)

                // 1. Арена на 100% экрана без растяжения
                val arenaBounds = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                assertEquals(w.toFloat(), arenaBounds.width, 1.5f, "$label arena width")
                assertEquals(h.toFloat(), arenaBounds.height, 1.5f, "$label arena height")
                val cam = engine.cameraRect
                val sx = w.toFloat() / cam.width
                val sy = h.toFloat() / cam.height
                assertTrue(abs(sx - sy) / maxOf(sx, sy) < 0.003f, "$label mobile camera stretched: sx=$sx sy=$sy")

                // 2. Все элементы HUD на местах, без пересечений, зоны нажатия >= 48 dp, центр свободен
                val touchTargets = listOf(
                    "dash" to onNodeWithTag("zombie-mobile-dash").fetchSemanticsNode().boundsInRoot,
                    "skill-q" to onNodeWithTag("zombie-mobile-skill-q").fetchSemanticsNode().boundsInRoot,
                    "skill-e" to onNodeWithTag("zombie-mobile-skill-e").fetchSemanticsNode().boundsInRoot,
                    "action" to onNodeWithTag("zombie-mobile-action").fetchSemanticsNode().boundsInRoot,
                    "reload" to onNodeWithTag("zombie-mobile-reload").fetchSemanticsNode().boundsInRoot,
                    "weapon-prev" to onNodeWithTag("zombie-mobile-weapon-prev").fetchSemanticsNode().boundsInRoot,
                    "weapon-next" to onNodeWithTag("zombie-mobile-weapon-next").fetchSemanticsNode().boundsInRoot,
                    "pause" to onNodeWithTag("zombie-mobile-pause").fetchSemanticsNode().boundsInRoot
                )
                for ((name, rect) in touchTargets) {
                    assertTrue(rect.width >= 47.5f && rect.height >= 47.5f, "$label $name touch target < 48dp: $rect")
                }

                val moveRect = onNodeWithTag("zombie-mobile-move-stick").fetchSemanticsNode().boundsInRoot
                val aimRect = onNodeWithTag("zombie-mobile-aim-stick").fetchSemanticsNode().boundsInRoot
                val topLeftRect = onNodeWithTag("zombie-mobile-top-left").fetchSemanticsNode().boundsInRoot
                val topCenterRect = onNodeWithTag("zombie-mobile-top-center").fetchSemanticsNode().boundsInRoot
                val topRightRect = onNodeWithTag("zombie-mobile-top-right").fetchSemanticsNode().boundsInRoot
                val weaponBarRect = onNodeWithTag("zombie-mobile-weapon-bar").fetchSemanticsNode().boundsInRoot
                val dashRect = onNodeWithTag("zombie-mobile-dash").fetchSemanticsNode().boundsInRoot
                val skillQRect = onNodeWithTag("zombie-mobile-skill-q").fetchSemanticsNode().boundsInRoot
                val skillERect = onNodeWithTag("zombie-mobile-skill-e").fetchSemanticsNode().boundsInRoot
                val actionRect = onNodeWithTag("zombie-mobile-action").fetchSemanticsNode().boundsInRoot
                val reloadRect = onNodeWithTag("zombie-mobile-reload").fetchSemanticsNode().boundsInRoot
                val nextWpnRect = onNodeWithTag("zombie-mobile-weapon-next").fetchSemanticsNode().boundsInRoot

                val nonOverlapping = listOf(
                    "top-left" to topLeftRect,
                    "top-center" to topCenterRect,
                    "top-right" to topRightRect,
                    "move-stick" to moveRect,
                    "dash" to dashRect,
                    "skill-q" to skillQRect,
                    "weapon-bar" to weaponBarRect,
                    "skill-e" to skillERect,
                    "action" to actionRect,
                    "reload" to reloadRect,
                    "aim-stick" to aimRect
                )
                assertRectsDoNotOverlap(nonOverlapping, w.toFloat(), h.toFloat())

                // Центр арены полностью свободен от HUD
                val centerSafeZone = Rect(w * 0.34f, h * 0.25f, w * 0.66f, h * 0.72f)
                for ((name, r) in nonOverlapping) {
                    val hitsCenter = r.left < centerSafeZone.right && centerSafeZone.left < r.right &&
                        r.top < centerSafeZone.bottom && centerSafeZone.top < r.bottom
                    assertFalse(hitsCenter, "$label HUD element $name ($r) overlaps center safe zone $centerSafeZone")
                }

                // 3. НАСТОЯЩИЙ 3-ПАЛЬЦЕВЫЙ МУЛЬТИТАЧ:
                //    Палец 0 удерживает левый стик (движение вправо),
                //    Палец 1 одновременно удерживает правый стик (прицел вверх-влево и огонь),
                //    Палец 2 одновременно жмёт рывок, навык Q и смену оружия — без перехвата и залипания!
                val shotsBefore = engine.localPlayer.shotsFired
                val slotBefore = engine.currentSlot
                onRoot().performTouchInput {
                    down(pointerId = 0, position = moveRect.center)
                    moveTo(pointerId = 0, position = moveRect.center + Offset(moveRect.width * 0.32f, 0f))
                    down(pointerId = 1, position = aimRect.center)
                    moveTo(pointerId = 1, position = aimRect.center + Offset(-aimRect.width * 0.28f, -aimRect.height * 0.22f))
                }
                frames(16)
                assertTrue(engine.moveInputX > 0.65f, "$label left stick must move right: ${engine.moveInputX}")
                assertTrue(engine.aimInputX < -0.5f && engine.aimInputY < -0.3f, "$label right stick must aim 360°: (${engine.aimInputX},${engine.aimInputY})")
                assertTrue(engine.manualFiring, "$label deflected right stick must fire")
                assertTrue(engine.localPlayer.shotsFired > shotsBefore, "$label right stick must fire shots")

                // Палец 2 одновременно с обоими стиками жмёт Рывок, Навык Q и стрелку смены оружия!
                onRoot().performTouchInput {
                    down(pointerId = 2, position = dashRect.center)
                    up(pointerId = 2)
                }
                frames(1)
                assertTrue(engine.dashCooldownTimer > 0f, "$label 3rd finger Dash must fire while both sticks held")
                assertTrue(engine.moveInputX > 0.65f && engine.manualFiring, "$label 3rd finger must not steal sticks")

                onRoot().performTouchInput {
                    down(pointerId = 2, position = skillQRect.center)
                    up(pointerId = 2)
                }
                frames(1)
                assertTrue(engine.skillQCooldown > 0f, "$label 3rd finger Skill Q must fire while both sticks held")

                onRoot().performTouchInput {
                    down(pointerId = 2, position = nextWpnRect.center)
                    up(pointerId = 2)
                }
                frames(1)
                assertTrue(engine.currentSlot != slotBefore, "$label 3rd finger weapon switch must cycle slot")

                // 4. Отпускаем правый стик при зажатом левом -> возвращается автоогонь, левый стик не залипает и не теряется!
                onRoot().performTouchInput {
                    up(pointerId = 1)
                }
                frames(2)
                assertFalse(engine.manualFiring, "$label releasing right stick stops manual firing")
                assertEquals(0f, engine.aimInputX, 0.001f)
                assertTrue(engine.moveInputX > 0.65f, "$label releasing right stick must keep left stick active")
                assertTrue(engine.autoAimEnabled, "$label auto-aim mode must remain preserved")

                // 5. Навык E Штурмовика (палец 2 нажимает E, пока палец 0 ведёт левый стик!) -> мгновенные ББ-пули 5.0с без броска гранаты
                onRoot().performTouchInput {
                    down(pointerId = 2, position = skillERect.center)
                    up(pointerId = 2)
                }
                frames(2)
                assertFalse(engine.throwPreviewActive, "$label Assault AP skill E must NOT enter grenade throw preview")
                assertTrue(engine.moveInputX > 0.65f, "$label tapping AP skill E must not steal left stick")
                assertTrue(engine.apAmmoTimer > 4.5f, "$label tapping Assault E must activate 5s AP rounds: ${engine.apAmmoTimer}")

                // 6. Пауза при удержанном левом стике -> мгновенный сброс всех вводов без залипания!
                val pauseRect = onNodeWithTag("zombie-mobile-pause").fetchSemanticsNode().boundsInRoot
                onRoot().performTouchInput {
                    down(pointerId = 2, position = pauseRect.center)
                    up(pointerId = 2)
                }
                frames(2)
                assertEquals(ZombieGameStatus.PAUSED, engine.status)
                assertEquals(0f, engine.moveInputX, 0.001f, "$label pause must clear held movement stick")
                assertEquals(0f, engine.aimInputX, 0.001f)
                assertFalse(engine.manualFiring)
                onRoot().performTouchInput { up(pointerId = 0) }
                frames(1)

                // Возобновляем, проверяем что забег не сбросился, затем выход через подтверждение
                onNodeWithText("Продолжить").performClick()
                frames(2)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)
                assertEquals(runId, engine.currentRunId)

                onRoot().performTouchInput {
                    down(pointerId = 0, position = pauseRect.center)
                    up(pointerId = 0)
                }
                frames(2)
                onNodeWithText("Выйти").performClick()
                frames(2)
                onNodeWithText("ЗАКРЫТЬ ИГРУ?").assertIsDisplayed()
                onAllNodesWithText("Выйти").onLast().performClick()
                frames(2)
                assertEquals(1, closeCalls, "$label exiting shooter must invoke onClose")
            }
        }
    }

    @Test
    fun `zombie mobile landscape dynamic size switch preserves active run and non-overlapping HUD`() {
        val mobileProfile = ZombiePlayerProfile(
            playerName = "RotateHero",
            credits = 1500,
            selectedClass = ZombieClass.MEDIC,
            unlockedWeapons = setOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN),
            equippedWeapons = listOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN, null),
            autoAimEnabled = true
        )
        withZombieScene(
            appName = "BakaMobileResize",
            width = 920,
            height = 420,
            handlesGameKeysOverride = false,
            initialProfile = mobileProfile
        ) { context ->
            mainClock.autoAdvance = false
            var boxW by mutableStateOf(640)
            var boxH by mutableStateOf(360)
            setContent {
                Box(modifier = Modifier.size(boxW.dp, boxH.dp)) {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, {}
                        )
                    }
                }
            }
            frames(3)
            onNodeWithText("В бой!").performClick()
            frames(3)
            val engine = ZombieSession.getOrCreate(context)
            val runId = engine.currentRunId
            assertEquals(ZombieGameStatus.RUNNING, engine.status)

            for ((nextW, nextH) in listOf(640 to 360, 800 to 360, 915 to 412, 640 to 360)) {
                boxW = nextW
                boxH = nextH
                frames(3)
                assertEquals(runId, engine.currentRunId, "Size switch to ${nextW}x$nextH must not reset run")
                val arenaB = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                assertEquals(nextW.toFloat(), arenaB.width, 1.5f)
                assertEquals(nextH.toFloat(), arenaB.height, 1.5f)
                val cam = engine.cameraRect
                val sx = nextW.toFloat() / cam.width
                val sy = nextH.toFloat() / cam.height
                assertTrue(abs(sx - sy) / maxOf(sx, sy) < 0.003f, "Mobile ${nextW}x$nextH stretched: sx=$sx sy=$sy")

                assertRectsDoNotOverlap(
                    listOf(
                        "top-left" to onNodeWithTag("zombie-mobile-top-left").fetchSemanticsNode().boundsInRoot,
                        "top-center" to onNodeWithTag("zombie-mobile-top-center").fetchSemanticsNode().boundsInRoot,
                        "top-right" to onNodeWithTag("zombie-mobile-top-right").fetchSemanticsNode().boundsInRoot,
                        "move-stick" to onNodeWithTag("zombie-mobile-move-stick").fetchSemanticsNode().boundsInRoot,
                        "dash" to onNodeWithTag("zombie-mobile-dash").fetchSemanticsNode().boundsInRoot,
                        "skill-q" to onNodeWithTag("zombie-mobile-skill-q").fetchSemanticsNode().boundsInRoot,
                        "weapon-bar" to onNodeWithTag("zombie-mobile-weapon-bar").fetchSemanticsNode().boundsInRoot,
                        "skill-e" to onNodeWithTag("zombie-mobile-skill-e").fetchSemanticsNode().boundsInRoot,
                        "action" to onNodeWithTag("zombie-mobile-action").fetchSemanticsNode().boundsInRoot,
                        "reload" to onNodeWithTag("zombie-mobile-reload").fetchSemanticsNode().boundsInRoot,
                        "aim-stick" to onNodeWithTag("zombie-mobile-aim-stick").fetchSemanticsNode().boundsInRoot
                    ),
                    nextW.toFloat(),
                    nextH.toFloat()
                )
            }
        }
    }

    @Test
    fun `zombie hud reactively updates boss hp rage squad mates and player vitals without unrelated input`() {
        val profile = ZombiePlayerProfile(
            playerName = "ReactiveHero",
            credits = 1500,
            selectedClass = ZombieClass.ASSAULT,
            unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
            equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HVM_001_PISTOL),
            autoAimEnabled = false
        )

        // Проверяем мобильный HUD (640×360 и 800×360) + ПК-окно без единого постороннего клика/ввода!
        for ((label, w, h, desktopKeys) in listOf(
            Quad("mobile_16x9", 640, 360, false),
            Quad("mobile_20x9", 800, 360, false),
            Quad("desktop_windowed", 1167, 754, true)
        )) {
            withZombieScene(
                appName = "BakaHudReactive_$label",
                width = w,
                height = h,
                handlesGameKeysOverride = desktopKeys,
                initialProfile = profile
            ) { context ->
                mainClock.autoAdvance = false
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, {}
                        )
                    }
                }
                frames(3)
                onNodeWithText("В бой!").performClick()
                frames(3)

                val eng = ZombieSession.getOrCreate(context)
                eng.configureMatch(
                    location = ZombieLocation.OUTPOST_7,
                    difficulty = ZombieDifficulty.NORMAL,
                    seed = 4040L,
                    localLoadout = profile.toLoadout(),
                    localName = "Me",
                    localPeerId = "peer-me",
                    remotePlayers = listOf(
                        ZombieShooterEngine.RemotePlayerInit("p2", "TankOne", ZombieLoadout(selectedClass = ZombieClass.HEAVY)),
                        ZombieShooterEngine.RemotePlayerInit("p3", "Doc", ZombieLoadout(selectedClass = ZombieClass.MEDIC)),
                        ZombieShooterEngine.RemotePlayerInit("p4", "TankTwo", ZombieLoadout(selectedClass = ZombieClass.HEAVY))
                    ),
                    isCoop = false,
                    authoritativeHost = true
                )
                eng.autoAimEnabled = false
                eng.zombies.clear()
                eng.localPlayer.hp = 120
                eng.localPlayer.shield = 40
                eng.players.first { it.peerId == "p2" }.apply { x = eng.playerX - 130f; y = eng.playerY - 40f }
                eng.players.first { it.peerId == "p3" }.apply { x = eng.playerX + 140f; y = eng.playerY - 80f }
                eng.players.first { it.peerId == "p4" }.apply { x = eng.playerX - 150f; y = eng.playerY + 60f }
                val mech = eng.spawnDebugZombie(
                    ZombieKind.RIOT_SHIELD,
                    eng.playerX + 260f,
                    eng.playerY,
                    bossType = ZombieBossType.DEVASTATOR,
                    hpOverride = 4000f
                )
                mech.stunTimer = 10f
                mech.attackCooldown = 99f
                mech.secondaryCooldown = 99f
                frames(2)

                // 1. Себя НЕТ в панели отряда; все 3 напарника присутствуют (включая 2 одинаковых HEAVY #2 и #4)
                assertEquals(
                    0,
                    onAllNodesWithTag("zombie-squad-mate-peer-me").fetchSemanticsNodes().size,
                    "$label local player must be strictly excluded from squad strip"
                )
                onNodeWithTag("zombie-squad-mate-p2").assertIsDisplayed()
                onNodeWithTag("zombie-squad-mate-p3").assertIsDisplayed()
                onNodeWithTag("zombie-squad-mate-p4").assertIsDisplayed()
                onNodeWithTag("zombie-boss-hp-text").assertTextEquals("4000/4000")

                if (!desktopKeys) {
                    onNodeWithTag("zombie-mobile-hp").assertTextEquals("+120")
                    onNodeWithTag("zombie-mobile-shield").assertTextEquals("40")
                    // Проверяем отсутствие наложений на 640×360 и 800×360 даже с 3 круговыми портретами отряда и боссом!
                    assertRectsDoNotOverlap(
                        listOf(
                            "top-left" to onNodeWithTag("zombie-mobile-top-left").fetchSemanticsNode().boundsInRoot,
                            "top-center" to onNodeWithTag("zombie-mobile-top-center").fetchSemanticsNode().boundsInRoot,
                            "top-right" to onNodeWithTag("zombie-mobile-top-right").fetchSemanticsNode().boundsInRoot,
                            "move-stick" to onNodeWithTag("zombie-mobile-move-stick").fetchSemanticsNode().boundsInRoot,
                            "dash" to onNodeWithTag("zombie-mobile-dash").fetchSemanticsNode().boundsInRoot,
                            "skill-q" to onNodeWithTag("zombie-mobile-skill-q").fetchSemanticsNode().boundsInRoot,
                            "weapon-bar" to onNodeWithTag("zombie-mobile-weapon-bar").fetchSemanticsNode().boundsInRoot,
                            "aim-stick" to onNodeWithTag("zombie-mobile-aim-stick").fetchSemanticsNode().boundsInRoot
                        ),
                        w.toFloat(),
                        h.toFloat()
                    )
                } else {
                    onNodeWithTag("zombie-top-hp").assertTextEquals("+120")
                    onNodeWithTag("zombie-top-shield").assertTextEquals("40")
                    onNodeWithTag("zombie-windowed-radar").assertIsDisplayed()
                }

                // 2. Мутируем поля тех же объектов БЕЗ каких-либо посторонних кликов, счёта или смены волны!
                eng.localPlayer.hp = 77
                eng.localPlayer.shield = 95
                eng.players.first { it.peerId == "p2" }.apply { hp = 84; shield = 70 }
                eng.players.first { it.peerId == "p3" }.apply { downed = true; bleedoutTimer = 12.1f; reviveProgress = 0f }
                eng.players.first { it.peerId == "p4" }.apply { alive = false; hp = 0 }
                mech.hp = 1800f
                mech.bossPhase2 = true
                frames(2)

                // Проверяем мгновенную реактивность всех 4 областей HUD
                onNodeWithTag("zombie-boss-hp-text").assertTextEquals("ЯРОСТЬ · 1800/4000")
                onNodeWithTag("zombie-squad-status-p2").assertTextEquals("84")
                onNodeWithTag("zombie-squad-shield-p2").assertTextEquals("70")
                onNodeWithTag("zombie-squad-status-p3").assertTextEquals("SOS 13с")
                onNodeWithTag("zombie-squad-status-p4").assertTextEquals("ПАЛ")
                if (!desktopKeys) {
                    onNodeWithTag("zombie-mobile-hp").assertTextEquals("+77")
                    onNodeWithTag("zombie-mobile-shield").assertTextEquals("95")
                } else {
                    onNodeWithTag("zombie-top-hp").assertTextEquals("+77")
                    onNodeWithTag("zombie-top-shield").assertTextEquals("95")
                }

                // 3. Оживление p3 (p2 подходит к p3), отключение p4, гибель босса — всё обновляется без единого клика!
                val p3Actor = eng.players.first { it.peerId == "p3" }
                p3Actor.reviveProgress = 0.60f
                eng.players.first { it.peerId == "p2" }.apply { x = p3Actor.x + 12f; y = p3Actor.y }
                eng.removePlayerByPeerId("p4")
                mech.hp = 0f
                mech.dead = true
                eng.zombies.remove(mech)
                frames(2)

                val reviveText = onNodeWithTag("zombie-squad-status-p3")
                    .fetchSemanticsNode().config[SemanticsProperties.Text]
                    .joinToString("") { it.text }
                assertTrue(reviveText.startsWith("РЕАН ") && reviveText.endsWith("%"), "$label expected revive progress label, got '$reviveText'")
                assertEquals(0, onAllNodesWithTag("zombie-squad-mate-p4").fetchSemanticsNodes().size, "$label disconnected mate must vanish")
                assertEquals(0, onAllNodesWithTag("zombie-boss-bar").fetchSemanticsNodes().size, "$label dead boss bar must vanish")
            }
        }
    }

    @Test
    fun `zombie pc hud click-through, unified circular radar hp with minimap toggle, and pause track switcher`() {
        val richProfile = ZombiePlayerProfile(
            playerName = "Teto",
            credits = 2000,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.ONSLAUGHT_HELIPAD,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.VALKYRIE_CARBINE,
                ZombieWeaponDef.MIXMASTER_AR
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.VALKYRIE_CARBINE,
                ZombieWeaponDef.MIXMASTER_AR
            ),
            autoAimEnabled = false
        )
        val playlist = listOf(
            AudioTrack(
                id = 1L,
                title = "Cyber Synth — Baka OST",
                artist = "Teto Unit",
                album = "Backer",
                durationMs = 180_000L,
                dateAdded = 1L,
                uri = Uri.parse("file:///track1.mp3"),
                albumArtUri = Uri.parse("file:///art1.png"),
                fileName = "track1.mp3",
                filePath = "/track1.mp3",
                folderName = "OST",
                folderPath = "/OST"
            ),
            AudioTrack(
                id = 2L,
                title = "Neon Bunker Breach",
                artist = "Adachi Rei",
                album = "Backer",
                durationMs = 205_000L,
                dateAdded = 2L,
                uri = Uri.parse("file:///track2.mp3"),
                albumArtUri = Uri.parse("file:///art2.png"),
                fileName = "track2.mp3",
                filePath = "/track2.mp3",
                folderName = "OST",
                folderPath = "/OST"
            )
        )

        // 1. ПК: единый круглый радар+HP, полная некликабельность боевого HUD, скрытие миникарты (M и пауза), треки в паузе и коопе
        withZombieScene(
            appName = "BakaPcHudUnified",
            width = 1280,
            height = 720,
            handlesGameKeysOverride = true,
            initialProfile = richProfile
        ) { context ->
            mainClock.autoAdvance = false
            var trackIdx by mutableStateOf(0)
            var isPlaying by mutableStateOf(true)
            var prevCalls = 0
            var toggleCalls = 0
            var nextCalls = 0

            setContent {
                ProvideAdaptiveLayout {
                    ZombieShooterScreen(
                        currentTrack = playlist[trackIdx],
                        isPlaying = isPlaying,
                        appTheme = AppTheme.DARK,
                        amoledBlack = false,
                        gameTheme = GameTheme.NEON,
                        gameSecondaryTheme = AppTheme.DARK,
                        onSelectGameTheme = {},
                        onSelectGameSecondaryTheme = {},
                        onTogglePlayPause = {
                            toggleCalls++
                            isPlaying = !isPlaying
                        },
                        onSkipNext = {
                            nextCalls++
                            trackIdx = (trackIdx + 1) % playlist.size
                        },
                        initialTab = ZombieScreenTab.LOBBY,
                        onSkipPrevious = {
                            prevCalls++
                            trackIdx = (trackIdx - 1 + playlist.size) % playlist.size
                        },
                        onClose = {}
                    )
                }
            }
            frames(3)
            onNodeWithText("В бой!").performClick()
            frames(3)
            val engine = ZombieSession.getOrCreate(context)
            engine.localPlayer.hp = 115
            engine.localPlayer.maxHp = 120
            engine.localPlayer.shield = 55
            engine.localPlayer.maxShield = 75
            engine.localPlayer.creditsEarned = 100
            val turretPad = engine.pads.first { it.def.kind == ZombiePadKind.TURRET_PAD }
            engine.localPlayer.x = turretPad.def.x
            engine.localPlayer.y = turretPad.def.y
            engine.zombies.clear()
            engine.spawnDebugZombie(ZombieKind.SHAMBLER, turretPad.def.x + 170f, turretPad.def.y - 30f)
            engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, turretPad.def.x + 230f, turretPad.def.y + 45f, bossType = ZombieBossType.DEVASTATOR)
            frames(3)

            // Оконный режим ПК: тот же круглый радар и +HP / shield, что и на мобиле
            onNodeWithTag("zombie-windowed-radar").assertIsDisplayed()
            onNodeWithTag("zombie-top-hp").assertTextEquals("+115")
            onNodeWithTag("zombie-top-shield").assertTextEquals("55")
            saveZombieSnapshotIfRequested("hud_audit_desktop_windowed_radar", 1280, 720)

            // Переключаемся в полноэкранный ПК (F11)
            press(Key.F11)
            frames(3)
            onNodeWithTag("zombie-fs-minimap").assertIsDisplayed()
            onNodeWithTag("zombie-fs-hp").assertTextEquals("+115")
            onNodeWithTag("zombie-fs-shield").assertTextEquals("55")
            onNodeWithTag("zombie-interact-prompt").assertIsDisplayed()
            saveZombieSnapshotIfRequested("hud_audit_desktop_fullscreen_radar", 1280, 720)

            // Клики по КАЖДОМУ элементу боевого HUD (слот 1, слот 3, Q, E, Рывок, Tab Авто, [F] турель, верхний-левый радар)
            // проходят сквозь HUD на арену (стрельба идёт!) и НИЧЕГО не нажимают в HUD!
            engine.selectSlot(1)
            frames(2)
            assertEquals(1, engine.currentSlot)
            val arena = onNodeWithTag("zombie-arena")
            val hudClickThroughTargets = listOf(
                onAllNodesWithText("1·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.center,
                onAllNodesWithText("3·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.center,
                onAllNodesWithText("Q ·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.center,
                onAllNodesWithText("E ·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.center,
                onAllNodesWithText("Рывок", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.center,
                onAllNodesWithText("Tab Авто", substring = true).onFirst().fetchSemanticsNode().boundsInRoot.center,
                onNodeWithTag("zombie-interact-prompt").fetchSemanticsNode().boundsInRoot.center,
                onNodeWithTag("zombie-fs-minimap").fetchSemanticsNode().boundsInRoot.center
            )
            for (pt in hudClickThroughTargets) {
                val shotsBefore = engine.localPlayer.shotsFired
                arena.performMouseInput { moveTo(pt); press(MouseButton.Primary) }
                frames(8)
                assertTrue(engine.manualFiring, "PC press at $pt must reach arena manualFiring")
                arena.performMouseInput { release(MouseButton.Primary) }
                frames(4)
                assertTrue(engine.localPlayer.shotsFired > shotsBefore, "PC click at $pt must shoot through HUD onto arena")
            }
            assertEquals(1, engine.currentSlot, "Clicking slot 1/3 on PC HUD must not switch weapons")
            assertEquals(0f, engine.localPlayer.skillQCooldown, 0.001f, "Clicking Q on PC HUD must not trigger Q")
            assertEquals(0f, engine.localPlayer.skillECooldown, 0.001f, "Clicking E on PC HUD must not trigger E")
            assertEquals(0f, engine.localPlayer.dashCooldownTimer, 0.001f, "Clicking Dash on PC HUD must not dash")
            assertFalse(engine.autoAimEnabled, "Clicking Tab Auto on PC HUD must not toggle auto-aim")
            assertEquals(0, engine.activeTurrets.size, "Clicking [F] Turret prompt on PC HUD must not build turret")
            assertEquals(100, engine.localPlayer.creditsEarned, "Clicking [F] Turret prompt on PC HUD must not spend credits")

            // Клавиша M скрывает миникарту на ПК, сохраняя +HP и щит; повторный M возвращает радар
            press(Key.M)
            frames(2)
            assertEquals(0, onAllNodesWithTag("zombie-fs-minimap").fetchSemanticsNodes().size)
            onNodeWithTag("zombie-minimap-hidden").assertIsDisplayed()
            onNodeWithTag("zombie-fs-hp").assertTextEquals("+115")
            onNodeWithTag("zombie-fs-shield").assertTextEquals("55")
            saveZombieSnapshotIfRequested("hud_audit_desktop_fullscreen_minimap_hidden", 1280, 720)
            press(Key.M)
            frames(2)
            onNodeWithTag("zombie-fs-minimap").assertIsDisplayed()

            // Пауза: переключение треков (Пред / Пауза / След) и скрытие миникарты прямо из меню паузы
            press(Key.P)
            frames(2)
            assertEquals(ZombieGameStatus.PAUSED, engine.status)
            val shotsInPause = engine.localPlayer.shotsFired
            onNodeWithTag("zombie-pause-music", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithTag("zombie-pause-track-title", useUnmergedTree = true).assertTextEquals("Cyber Synth — Baka OST")
            saveZombieSnapshotIfRequested("hud_audit_desktop_pause_music", 1280, 720)

            onNodeWithTag("zombie-pause-track-next").performClick()
            frames(2)
            assertEquals(1, nextCalls)
            onNodeWithTag("zombie-pause-track-title", useUnmergedTree = true).assertTextEquals("Neon Bunker Breach")
            onNodeWithTag("zombie-pause-track-prev").performClick()
            frames(2)
            assertEquals(1, prevCalls)
            onNodeWithTag("zombie-pause-track-title", useUnmergedTree = true).assertTextEquals("Cyber Synth — Baka OST")
            onNodeWithTag("zombie-pause-track-toggle").performClick()
            frames(2)
            assertEquals(1, toggleCalls)
            assertFalse(isPlaying)
            assertEquals(ZombieGameStatus.PAUSED, engine.status, "Track switching must keep game paused")
            assertEquals(shotsInPause, engine.localPlayer.shotsFired, "Track switching must not fire")

            onNodeWithTag("zombie-toggle-minimap").performClick()
            frames(2)
            onNodeWithText("Миникарта: ВЫКЛ").assertIsDisplayed()
            press(Key.P)
            frames(2)
            assertEquals(ZombieGameStatus.RUNNING, engine.status)
            onNodeWithTag("zombie-minimap-hidden").assertIsDisplayed()

            // Кооп-меню на ПК также содержит переключатель треков и миникарты
            engine.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 88L,
                localLoadout = richProfile.toLoadout(),
                localName = "Host",
                localPeerId = "host",
                remotePlayers = listOf(ZombieShooterEngine.RemotePlayerInit("g1", "Mate", ZombieLoadout(selectedClass = ZombieClass.MEDIC))),
                isCoop = true,
                authoritativeHost = true
            )
            engine.zombies.clear()
            frames(2)
            press(Key.P)
            frames(2)
            onNodeWithText("КООПЕРАТИВ").assertIsDisplayed()
            onNodeWithTag("zombie-pause-music", useUnmergedTree = true).assertIsDisplayed()
            onNodeWithTag("zombie-pause-track-next").performClick()
            frames(2)
            assertEquals(2, nextCalls)
            onNodeWithTag("zombie-toggle-minimap").performClick()
            frames(2)
            onNodeWithText("Миникарта: ВКЛ").assertIsDisplayed()
        }

        // 2. Android Landscape (800x360 и 640x360): одинаковый виджет HP/радара, скрытие миникарты тапом и из паузы + переключение треков
        for ((w, h, tag) in listOf(Triple(800, 360, "800x360"), Triple(640, 360, "640x360"))) {
            withZombieScene(
                appName = "BakaMobileHudUnified_$tag",
                width = w,
                height = h,
                handlesGameKeysOverride = false,
                initialProfile = richProfile
            ) { context ->
                mainClock.autoAdvance = false
                var trackIdx by mutableStateOf(0)
                var isPlaying by mutableStateOf(true)
                var prevCalls = 0
                var toggleCalls = 0
                var nextCalls = 0

                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            currentTrack = playlist[trackIdx],
                            isPlaying = isPlaying,
                            appTheme = AppTheme.DARK,
                            amoledBlack = false,
                            gameTheme = GameTheme.NEON,
                            gameSecondaryTheme = AppTheme.DARK,
                            onSelectGameTheme = {},
                            onSelectGameSecondaryTheme = {},
                            onTogglePlayPause = {
                                toggleCalls++
                                isPlaying = !isPlaying
                            },
                            onSkipNext = {
                                nextCalls++
                                trackIdx = (trackIdx + 1) % playlist.size
                            },
                            initialTab = ZombieScreenTab.LOBBY,
                            onSkipPrevious = {
                                prevCalls++
                                trackIdx = (trackIdx - 1 + playlist.size) % playlist.size
                            },
                            onClose = {}
                        )
                    }
                }
                frames(3)
                onNodeWithText("В бой!").performClick()
                frames(3)
                val engine = ZombieSession.getOrCreate(context)
                engine.localPlayer.hp = 115
                engine.localPlayer.maxHp = 120
                engine.localPlayer.shield = 55
                engine.localPlayer.maxShield = 75
                engine.zombies.clear()
                engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + 150f, engine.playerY - 25f)
                frames(3)

                onNodeWithTag("zombie-mobile-radar").assertIsDisplayed()
                onNodeWithTag("zombie-mobile-hp").assertTextEquals("+115")
                onNodeWithTag("zombie-mobile-shield").assertTextEquals("55")
                if (w == 800) saveZombieSnapshotIfRequested("hud_audit_mobile_800x360_radar", w, h)

                // Тап по круглому радару на мобильном скрывает миникарту, оставляя +HP и щит
                onNodeWithTag("zombie-mobile-radar").performTouchInput {
                    down(0, center)
                    up(0)
                }
                frames(2)
                assertEquals(0, onAllNodesWithTag("zombie-mobile-radar").fetchSemanticsNodes().size)
                onNodeWithTag("zombie-minimap-hidden").assertIsDisplayed()
                onNodeWithTag("zombie-mobile-hp").assertTextEquals("+115")
                onNodeWithTag("zombie-mobile-shield").assertTextEquals("55")
                if (w == 800) saveZombieSnapshotIfRequested("hud_audit_mobile_800x360_minimap_hidden", w, h)

                // Повторный тап возвращает радар
                onNodeWithTag("zombie-minimap-hidden").performTouchInput {
                    down(0, center)
                    up(0)
                }
                frames(2)
                onNodeWithTag("zombie-mobile-radar").assertIsDisplayed()

                // Пауза на телефоне: переключение треков и скрытие миникарты умещаются даже на 640x360
                onNodeWithTag("zombie-mobile-pause").performTouchInput {
                    down(0, center)
                    up(0)
                }
                frames(2)
                assertEquals(ZombieGameStatus.PAUSED, engine.status)
                onNodeWithTag("zombie-pause-music", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithTag("zombie-pause-track-title", useUnmergedTree = true).assertTextEquals("Cyber Synth — Baka OST")
                if (w == 640) saveZombieSnapshotIfRequested("hud_audit_mobile_640x360_pause_music", w, h)

                onNodeWithTag("zombie-pause-track-next").performClick()
                frames(2)
                assertEquals(1, nextCalls)
                onNodeWithTag("zombie-pause-track-title", useUnmergedTree = true).assertTextEquals("Neon Bunker Breach")
                onNodeWithTag("zombie-pause-track-prev").performClick()
                frames(2)
                assertEquals(1, prevCalls)
                onNodeWithTag("zombie-pause-track-toggle").performClick()
                frames(2)
                assertEquals(1, toggleCalls)
                onNodeWithTag("zombie-toggle-minimap").performClick()
                frames(2)
                onNodeWithText("Миникарта: ВЫКЛ").assertIsDisplayed()
                onNodeWithText("Продолжить").performClick()
                frames(2)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)
                onNodeWithTag("zombie-minimap-hidden").assertIsDisplayed()
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
