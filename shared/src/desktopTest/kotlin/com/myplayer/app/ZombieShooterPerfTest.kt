package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.ScriptedTransport
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Font as AwtFont
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Повторяемый бенчмарк производительности, памяти и жизненного цикла для Зомби-шутера (P2.10).
 * Замеряет время кадра (median/p95/p99, >33ms, >50ms), кучу после GC, потоки, паузу без скачка
 * симуляции и 10 циклов вход/выход на фиксированном seed 4242 и разрешении 1167×754.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
class ZombieShooterPerfTest {

    private object SilentSink : ZombieAudioSink {
        override var enabled: Boolean = true
        override fun play(event: ZombieSoundEvent) = Unit
    }

    private fun usedHeapMbAfterGc(): Double {
        repeat(2) {
            System.gc()
            Thread.sleep(30L)
        }
        val rt = Runtime.getRuntime()
        return (rt.totalMemory() - rt.freeMemory()) / (1024.0 * 1024.0)
    }

    @Test
    fun p2PerformanceMemoryPauseAndTenCycleLifecycleBenchmark() {
        val dataDir = Files.createTempDirectory("baka-zombie-perf").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        AndroidCompatEnv.init(appName = "BakaZombiePerf", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-perf")
        val transport = ScriptedTransport()
        AppPlatform.bridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink
        ZombieSession.reset()
        ZombieProfileStore.save(
            context,
            ZombiePlayerProfile(
                selectedClass = ZombieClass.ASSAULT,
                selectedLocation = ZombieLocation.OUTPOST_7,
                unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.SHOCKFIELD_PLASMA),
                equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.SHOCKFIELD_PLASMA),
                autoAimEnabled = true
            )
        )

        val frameMs = ArrayList<Double>(240)
        val simRecompMs = ArrayList<Double>(240)
        val renderMs = ArrayList<Double>(240)
        val threadsStart = Thread.activeCount()
        val heapStart = usedHeapMbAfterGc()
        var heapMid = heapStart
        var heapEnd = heapStart
        var threadsEnd = threadsStart

        try {
            runDesktopComposeUiTest(width = 1167, height = 754) {
                mainClock.autoAdvance = false
                val bitmap = ImageBitmap(1167, 754)
                val canvas = Canvas(bitmap)

                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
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
                repeat(4) { mainClock.advanceTimeBy(16); waitForIdle() }

                // 1. Вход в бой
                onNodeWithText("В бой!").performClick()
                repeat(4) { mainClock.advanceTimeBy(16); waitForIdle() }
                val engine = ZombieSession.getOrCreate(context)
                assertEquals(ZombieGameStatus.RUNNING, engine.status)

                // 2. Волна 1 + прогрев JIT (30 кадров)
                repeat(30) {
                    mainClock.advanceTimeBy(16)
                    waitForIdle()
                    checkNotNull(scene).render(canvas, mainClock.currentTime * 1_000_000L)
                }

                // 3. Тяжёлая сцена: толпа (25 зомби) + босс (Разрушитель фаза 2) + стрельба + навыки
                engine.zombies.clear()
                repeat(24) { k ->
                    val ang = k * (Math.PI * 2.0 / 24.0)
                    engine.spawnDebugZombie(
                        kind = ZombieKind.entries[k % ZombieKind.entries.size],
                        x = (engine.playerX + kotlin.math.cos(ang) * 190.0).toFloat(),
                        y = (engine.playerY + kotlin.math.sin(ang) * 145.0).toFloat(),
                        hpOverride = 260f
                    )
                }
                val boss = engine.spawnDebugZombie(
                    ZombieKind.RIOT_SHIELD,
                    engine.playerX + 210f,
                    engine.playerY - 40f,
                    bossType = ZombieBossType.DEVASTATOR,
                    hpOverride = 1800f
                )
                boss.bossPhase2 = true
                boss.bossTelegraphTimer = 0.65f
                boss.bossTelegraphMax = 0.70f
                boss.bossChargeDirX = -1f
                boss.bossChargeDirY = 0f
                engine.localPlayer.invulnTimer = 15f
                engine.triggerSkillQ()
                engine.triggerSkillE()

                // Замер 120 кадров рендера + симуляции в толпе и с боссом
                repeat(120) { idx ->
                    val t0 = System.nanoTime()
                    engine.moveInputX = if ((idx / 20) % 2 == 0) 0.7f else -0.7f
                    engine.moveInputY = if ((idx / 30) % 2 == 0) 0.5f else -0.5f
                    mainClock.advanceTimeBy(16)
                    waitForIdle()
                    val t1 = System.nanoTime()
                    checkNotNull(scene).render(canvas, mainClock.currentTime * 1_000_000L)
                    val t2 = System.nanoTime()
                    simRecompMs.add((t1 - t0) / 1_000_000.0)
                    renderMs.add((t2 - t1) / 1_000_000.0)
                    frameMs.add((t2 - t0) / 1_000_000.0)
                }
                engine.moveInputX = 0f
                engine.moveInputY = 0f
                heapMid = usedHeapMbAfterGc()

                // 4. Пауза: отсутствие скачка симуляции после длительного ожидания на паузе
                engine.pause()
                assertEquals(ZombieGameStatus.PAUSED, engine.status)
                val pausedElapsed = engine.elapsedSec
                val pausedX = engine.playerX
                Thread.sleep(250L)
                mainClock.advanceTimeBy(500)
                waitForIdle()
                assertEquals(pausedElapsed, engine.elapsedSec, 0.001f, "Pause must not advance elapsedSec")
                assertEquals(pausedX, engine.playerX, 0.001f, "Pause must not move player")
                engine.togglePause()
                mainClock.advanceTimeBy(16)
                waitForIdle()
                assertTrue(
                    engine.elapsedSec - pausedElapsed <= 0.06f,
                    "Resume after pause must not jump simulation: delta=${engine.elapsedSec - pausedElapsed}"
                )

                // 5. 10 быстрых циклов пауза -> рестарт/пересоздание без накопления сущностей
                repeat(10) {
                    engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 4242L + it)
                    repeat(5) {
                        mainClock.advanceTimeBy(16)
                        waitForIdle()
                        checkNotNull(scene).render(canvas, mainClock.currentTime * 1_000_000L)
                    }
                }
                // Выход в лобби
                engine.pause()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithContentDescription("Закрыть").performClick()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
            }

            ZombieSession.reset()
            heapEnd = usedHeapMbAfterGc()
            threadsEnd = Thread.activeCount()
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }

        val sorted = frameMs.sorted()
        val median = sorted[sorted.size / 2]
        val p95 = sorted[((sorted.size - 1) * 0.95).roundToInt()]
        val p99 = sorted[((sorted.size - 1) * 0.99).roundToInt()]
        val simMed = simRecompMs.sorted()[simRecompMs.size / 2]
        val renMed = renderMs.sorted()[renderMs.size / 2]
        val over33 = sorted.count { it > 33.0 }
        val over50 = sorted.count { it > 50.0 }
        println(
            "PERF_BENCHMARK_1167x754_CROWD_BOSS: frames=${sorted.size} median=${"%.2f".format(median)}ms " +
                "(simRecomp=${"%.2f".format(simMed)}ms, swRender=${"%.2f".format(renMed)}ms) " +
                "p95=${"%.2f".format(p95)}ms p99=${"%.2f".format(p99)}ms >33ms=$over33 >50ms=$over50 " +
                "heapMb(start=${"%.1f".format(heapStart)}, mid=${"%.1f".format(heapMid)}, end=${"%.1f".format(heapEnd)}) " +
                "threads(start=$threadsStart, end=$threadsEnd)"
        )
        assertTrue(threadsEnd <= threadsStart + 6, "Leaked threads after exit: start=$threadsStart end=$threadsEnd")
    }

    @Test
    fun p2MultiResolutionAndDensityAcceptanceMatrix() {
        data class ViewportCase(
            val id: String,
            val widthPx: Int,
            val heightPx: Int,
            val scale: Float,
            val desktopKeys: Boolean,
            val saveSnap: Boolean = false
        )

        val cases = listOf(
            ViewportCase("win_1167x754_100", 1167, 754, 1.0f, true, saveSnap = true),
            ViewportCase("win_1167x754_125", 1167, 754, 1.25f, true),
            ViewportCase("win_1167x754_150", 1167, 754, 1.50f, true),
            ViewportCase("win_1280x720_100", 1280, 720, 1.0f, true),
            ViewportCase("win_1280x720_125", 1280, 720, 1.25f, true),
            ViewportCase("win_1280x720_150", 1280, 720, 1.50f, true),
            ViewportCase("win_1920x1080_100", 1920, 1080, 1.0f, true),
            ViewportCase("win_1920x1080_125", 1920, 1080, 1.25f, true),
            ViewportCase("win_1920x1080_150", 1920, 1080, 1.50f, true),
            ViewportCase("phone_360x800_sim", 360, 800, 1.0f, false, saveSnap = true),
            ViewportCase("phone_390x844_sim", 390, 844, 1.0f, false),
            ViewportCase("phone_640x360_16x9_sim", 640, 360, 1.0f, false),
            ViewportCase("phone_800x360_20x9_sim", 800, 360, 1.0f, false),
            ViewportCase("phone_844x390_land_sim", 844, 390, 1.0f, false, saveSnap = true)
        )

        val snapDir = System.getenv("BAKA_ZOMBIE_QA_SNAP_DIR")?.takeIf { it.isNotBlank() }?.let { File(it).apply { mkdirs() } }
        val dataDir = Files.createTempDirectory("baka-zombie-res").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        val summary = StringBuilder("MULTI_RES_ACCEPTANCE:\n")

        try {
            AndroidCompatEnv.init(appName = "BakaZombieMultiRes", dataDir = dataDir)
            val context = Context()
            val library = MusicLibrary(context, "baka-zombie-res")
            val transport = ScriptedTransport()
            val baseBridge = DesktopPlatformBridge(
                appContext = context,
                library = library,
                transport = { transport },
                previewTransport = { transport }
            )
            ZombieSession.audioSinkOverride = SilentSink
            val richProfile = ZombiePlayerProfile(
                playerName = "ОченьДлинныйПозывной99",
                level = 12,
                credits = 1850,
                skillPoints = 2,
                selectedClass = ZombieClass.HEAVY,
                selectedLocation = ZombieLocation.ONSLAUGHT_HELIPAD,
                unlockedWeapons = setOf(ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HEAVY_AUTOCANNON, ZombieWeaponDef.GIGAVOLT_LAUNCHER),
                equippedWeapons = listOf(ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HEAVY_AUTOCANNON, ZombieWeaponDef.GIGAVOLT_LAUNCHER)
            )
            try {
                for (vc in cases) {
                    ZombieSession.reset()
                    ZombieProfileStore.save(context, richProfile)
                    AppPlatform.bridge = object : PlatformBridge by baseBridge {
                        override val handlesGameKeys: Boolean get() = vc.desktopKeys
                    }

                    runDesktopComposeUiTest(width = vc.widthPx, height = vc.heightPx) {
                        mainClock.autoAdvance = false
                        setContent {
                            CompositionLocalProvider(LocalDensity provides Density(vc.scale)) {
                                ProvideAdaptiveLayout {
                                    ZombieShooterScreen(
                                        currentTrack = null, isPlaying = false,
                                        appTheme = AppTheme.DARK, amoledBlack = false,
                                        gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                                        onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                                        onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                                    )
                                }
                            }
                        }
                        repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                        onNodeWithText("В бой!").assertExists()

                        if (vc.saveSnap && snapDir != null) {
                            val bmp = ImageBitmap(vc.widthPx, vc.heightPx)
                            checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                            Image.makeFromBitmap(bmp.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes?.let {
                                File(snapDir, "${vc.id}_lobby.png").writeBytes(it)
                            }
                        }

                        onNodeWithText("В бой!").performClick()
                        repeat(4) { mainClock.advanceTimeBy(16); waitForIdle() }
                        val engine = ZombieSession.getOrCreate(context)
                        assertEquals(ZombieGameStatus.RUNNING, engine.status, vc.id)

                        // Крайнее состояние: счёт 50M, щит 75, HP 190, босс Разрушитель с телеграфом, толпа + зона терминала F
                        engine.applyClientSnapshot(5, 0f, ZombieGameStatus.RUNNING, 50_000_000) {}
                        engine.localPlayer.maxHp = 190
                        engine.localPlayer.hp = 190
                        engine.localPlayer.shield = 75
                        engine.localPlayer.creditsEarned = 9999
                        val ammoPad = engine.pads.first { it.def.kind == ZombiePadKind.AMMO_TERMINAL }
                        engine.localPlayer.x = ammoPad.def.x
                        engine.localPlayer.y = ammoPad.def.y
                        engine.zombies.clear()
                        repeat(12) { k ->
                            val a = k * 0.52f
                            engine.spawnDebugZombie(ZombieKind.SHAMBLER, engine.playerX + kotlin.math.cos(a) * 110f, engine.playerY + kotlin.math.sin(a) * 90f)
                        }
                        val boss = engine.spawnDebugZombie(
                            ZombieKind.RIOT_SHIELD,
                            engine.playerX + 180f,
                            engine.playerY + 25f,
                            bossType = ZombieBossType.DEVASTATOR
                        )
                        boss.bossTelegraphTimer = 0.6f
                        boss.bossTelegraphMax = 0.7f
                        boss.bossChargeDirX = -1f
                        boss.bossChargeDirY = 0f

                        repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                        val arenaRect = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                        val promptRect = if (vc.desktopKeys) {
                            onNodeWithTag("zombie-interact-prompt").fetchSemanticsNode().boundsInRoot
                        } else {
                            onNodeWithTag("zombie-mobile-action").fetchSemanticsNode().boundsInRoot
                        }
                        val slot1Rect = if (vc.desktopKeys) {
                            onAllNodesWithText("1·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot
                        } else {
                            onNodeWithTag("zombie-mobile-weapon-bar").fetchSemanticsNode().boundsInRoot
                        }
                        assertTrue(arenaRect.width > 120f && arenaRect.height > 100f, "${vc.id} arena too small: $arenaRect")
                        assertTrue(
                            promptRect.left >= arenaRect.left - 2f &&
                                promptRect.right <= arenaRect.right + 2f &&
                                promptRect.top >= arenaRect.top - 2f &&
                                promptRect.bottom <= arenaRect.bottom + 2f,
                            "${vc.id} interact prompt escaped arena: prompt=$promptRect arena=$arenaRect"
                        )
                        if (vc.desktopKeys || vc.widthPx >= vc.heightPx) {
                            assertTrue(
                                !promptRect.overlaps(slot1Rect),
                                "${vc.id} interact prompt overlaps controls: prompt=$promptRect controls=$slot1Rect"
                            )
                        }

                        // Потеря щита 75 -> 0 и уход с терминала: ни арена, ни кнопки не должны сдвинуться
                        engine.localPlayer.shield = 0
                        engine.localPlayer.x = 640f
                        engine.localPlayer.y = 430f
                        repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                        val arenaAfter = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                        val slot1After = if (vc.desktopKeys) {
                            onAllNodesWithText("1·", substring = true).onFirst().fetchSemanticsNode().boundsInRoot
                        } else {
                            onNodeWithTag("zombie-mobile-weapon-bar").fetchSemanticsNode().boundsInRoot
                        }
                        assertEquals(arenaRect, arenaAfter, "${vc.id} arena shifted when shield/F changed")
                        assertEquals(slot1Rect, slot1After, "${vc.id} controls shifted when shield/F changed")

                        if (vc.saveSnap && snapDir != null) {
                            engine.localPlayer.shield = 75
                            engine.localPlayer.x = ammoPad.def.x
                            engine.localPlayer.y = ammoPad.def.y
                            repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                            val bmp = ImageBitmap(vc.widthPx, vc.heightPx)
                            checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                            Image.makeFromBitmap(bmp.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes?.let {
                                File(snapDir, "${vc.id}_combat_extreme.png").writeBytes(it)
                            }
                        }
                        summary.appendLine("${vc.id}: PASS arena=${arenaRect.width.toInt()}x${arenaRect.height.toInt()} slot1=(${slot1Rect.left.toInt()},${slot1Rect.top.toInt()}) prompt=(${promptRect.left.toInt()},${promptRect.top.toInt()})")
                    }
                }
            } finally {
                library.close()
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            dataDir.deleteRecursively()
        }
        println(summary.toString())
    }

    @Test
    fun meleeAttackAnimationVisualFrameSequenceAudit() {
        val snapDir = System.getenv("BAKA_ZOMBIE_MELEE_SNAP_DIR")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it).apply { mkdirs() } }

        fun toBuffered(bmp: ImageBitmap): BufferedImage {
            val pngBytes = checkNotNull(Image.makeFromBitmap(bmp.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)).bytes
            return ImageIO.read(ByteArrayInputStream(pngBytes))
        }

        fun countDiffPixels(a: BufferedImage, b: BufferedImage, rx: Int, ry: Int, rw: Int, rh: Int): Int {
            var diff = 0
            val x0 = rx.coerceIn(0, a.width - 1)
            val y0 = ry.coerceIn(0, a.height - 1)
            val x1 = (rx + rw).coerceAtMost(a.width)
            val y1 = (ry + rh).coerceAtMost(a.height)
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    if (a.getRGB(x, y) != b.getRGB(x, y)) diff++
                }
            }
            return diff
        }

        fun buildStrip(panels: List<Pair<String, BufferedImage>>, cols: Int, outFile: File) {
            if (panels.isEmpty()) return
            val pw = panels[0].second.width
            val ph = panels[0].second.height
            val headerH = 28
            val gap = 6
            val rows = (panels.size + cols - 1) / cols
            val outW = cols * pw + (cols + 1) * gap
            val outH = rows * (ph + headerH) + (rows + 1) * gap
            val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB)
            val g = canvas.createGraphics()
            g.color = AwtColor(12, 16, 26)
            g.fillRect(0, 0, outW, outH)
            g.font = AwtFont("SansSerif", AwtFont.BOLD, 13)
            for ((idx, pair) in panels.withIndex()) {
                val col = idx % cols
                val row = idx / cols
                val ox = gap + col * (pw + gap)
                val oy = gap + row * (ph + headerH + gap)
                g.color = AwtColor(24, 32, 48)
                g.fillRect(ox, oy, pw, headerH)
                g.color = AwtColor(235, 244, 255)
                g.drawString(pair.first, ox + 8, oy + 19)
                g.drawImage(pair.second, ox, oy + headerH, null)
                g.color = AwtColor(72, 96, 130)
                g.stroke = BasicStroke(1.5f)
                g.drawRect(ox, oy, pw, ph + headerH)
            }
            g.dispose()
            ImageIO.write(canvas, "PNG", outFile)
        }

        val dataDir = Files.createTempDirectory("baka-zombie-melee-qa").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        AndroidCompatEnv.init(appName = "BakaZombieMeleeQa", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-melee-qa")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink
        val profile = ZombiePlayerProfile(
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            autoAimEnabled = false
        )

        try {
            // 1. Desktop 1167×754 — автоогонь ВЫКЛ: Бродяга (попадание + промах), архетипы, боссы и толпа
            ZombieSession.reset()
            ZombieProfileStore.save(context, profile)
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = true
            }

            runDesktopComposeUiTest(width = 1167, height = 754) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(1167, 754)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            currentTrack = null, isPlaying = false,
                            appTheme = AppTheme.DARK, amoledBlack = false,
                            gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                            onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                            onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                        )
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                val engine = ZombieSession.getOrCreate(context)
                engine.autoAimEnabled = false
                engine.pointerAiming = false
                val arenaRect = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot

                fun renderFrame(): BufferedImage {
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return toBuffered(bmp)
                }

                fun cropAroundWorld(full: BufferedImage, wx: Float, wy: Float, w: Int = 240, h: Int = 200): BufferedImage {
                    val cam = engine.cameraRect
                    val sx = arenaRect.left + ((wx - cam.left) / cam.width.coerceAtLeast(1f)) * arenaRect.width
                    val sy = arenaRect.top + ((wy - cam.top) / cam.height.coerceAtLeast(1f)) * arenaRect.height
                    val x0 = (sx.roundToInt() - w / 2).coerceIn(0, (full.width - w).coerceAtLeast(0))
                    val y0 = (sy.roundToInt() - h / 2).coerceIn(0, (full.height - h).coerceAtLeast(0))
                    val sub = full.getSubimage(x0, y0, w.coerceAtMost(full.width - x0), h.coerceAtMost(full.height - y0))
                    val copy = BufferedImage(sub.width, sub.height, BufferedImage.TYPE_INT_ARGB)
                    val g = copy.createGraphics()
                    g.drawImage(sub, 0, 0, null)
                    g.dispose()
                    return copy
                }

                // --- A. Эталонный удар Бродяги (IDLE -> WINDUP -> STRIKE (HIT) -> RECOVERY) ---
                engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 501L)
                engine.autoAimEnabled = false
                engine.zombies.clear()
                engine.localPlayer.x = 640f; engine.localPlayer.y = 430f
                val shambler = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 682f, 430f, hpOverride = 500f)
                shambler.angle = kotlin.math.PI.toFloat()
                shambler.attackPhase = ZombieAttackPhase.IDLE
                shambler.meleeCooldown = 0.05f
                mainClock.advanceTimeBy(16); waitForIdle()
                val fIdle = cropAroundWorld(renderFrame(), 660f, 430f)

                shambler.meleeCooldown = 0f
                repeat(16) { mainClock.advanceTimeBy(16); waitForIdle() } // ~256ms WINDUP
                assertEquals(ZombieAttackPhase.WINDUP, shambler.attackPhase)
                val hpWindup = engine.playerHp
                assertEquals(engine.playerMaxHp, hpWindup)
                val fWindup = cropAroundWorld(renderFrame(), 660f, 430f)

                repeat(6) { mainClock.advanceTimeBy(16); waitForIdle() } // ~352ms STRIKE peak
                val hpStrike = engine.playerHp
                assertTrue(hpStrike < hpWindup, "Shambler strike must deal damage at peak contact")
                val fStrike = cropAroundWorld(renderFrame(), 660f, 430f)

                repeat(12) { mainClock.advanceTimeBy(16); waitForIdle() } // RECOVERY
                val fRec = cropAroundWorld(renderFrame(), 660f, 430f)

                // Подтверждаем реальное визуальное изменение поз между фазами
                assertTrue(countDiffPixels(fIdle, fWindup, 0, 0, fIdle.width, fIdle.height) > 120, "WINDUP pose must differ visually from IDLE")
                assertTrue(countDiffPixels(fWindup, fStrike, 0, 0, fWindup.width, fWindup.height) > 150, "STRIKE pose must differ visually from WINDUP")
                assertTrue(countDiffPixels(fStrike, fRec, 0, 0, fStrike.width, fStrike.height) > 120, "RECOVERY pose must differ visually from STRIKE")

                if (snapDir != null) {
                    buildStrip(
                        listOf(
                            "1. IDLE (HP $hpWindup)" to fIdle,
                            "2. WINDUP (HP $hpWindup)" to fWindup,
                            "3. STRIKE HIT (HP $hpStrike)" to fStrike,
                            "4. RECOVERY (HP ${engine.playerHp})" to fRec
                        ),
                        cols = 4,
                        outFile = File(snapDir, "shambler_hit_strip.png")
                    )
                }

                // --- B. Промах Бродяги после отхода (0 урона, 0 вспышек контакта) ---
                engine.startNewRun(location = ZombieLocation.OUTPOST_7, seed = 502L)
                engine.autoAimEnabled = false
                engine.zombies.clear()
                engine.localPlayer.x = 640f; engine.localPlayer.y = 430f
                val sMiss = engine.spawnDebugZombie(ZombieKind.SHAMBLER, 680f, 430f, hpOverride = 500f)
                sMiss.angle = kotlin.math.PI.toFloat()
                sMiss.meleeCooldown = 0.05f
                mainClock.advanceTimeBy(16); waitForIdle()
                val mIdle = cropAroundWorld(renderFrame(), 655f, 430f)

                sMiss.meleeCooldown = 0f
                repeat(14) { mainClock.advanceTimeBy(16); waitForIdle() } // >55% windup, aim locked
                val mWindup = cropAroundWorld(renderFrame(), 655f, 430f)

                // Игрок отходит в сторону/назад до контакта -> промах
                engine.localPlayer.x = 592f; engine.localPlayer.y = 408f
                repeat(8) { mainClock.advanceTimeBy(16); waitForIdle() }
                assertEquals(engine.playerMaxHp, engine.playerHp, "Dodge miss must keep HP 100% intact")
                val mStrike = cropAroundWorld(renderFrame(), 655f, 430f)

                repeat(12) { mainClock.advanceTimeBy(16); waitForIdle() }
                val mRec = cropAroundWorld(renderFrame(), 655f, 430f)
                assertEquals(engine.playerMaxHp, engine.playerHp)

                if (snapDir != null) {
                    buildStrip(
                        listOf(
                            "1. IDLE (HP ${engine.playerHp})" to mIdle,
                            "2. WINDUP LOCKED" to mWindup,
                            "3. STRIKE MISS (HP ${engine.playerHp})" to mStrike,
                            "4. RECOVERY (HP ${engine.playerHp})" to mRec
                        ),
                        cols = 4,
                        outFile = File(snapDir, "shambler_miss_strip.png")
                    )

                    // --- C. Витрина всех архетипов, спецприёмов и боссов ---
                    val showcase = ArrayList<Pair<String, BufferedImage>>(8)
                    fun snapPose(
                        label: String,
                        kind: ZombieKind,
                        boss: ZombieBossType?,
                        atkKind: ZombieAttackKind,
                        phase: ZombieAttackPhase,
                        prog: Float
                    ) {
                        engine.zombies.clear()
                        engine.particles.clear()
                        engine.shockwaves.clear()
                        engine.localPlayer.x = 560f; engine.localPlayer.y = 430f
                        val z = engine.spawnDebugZombie(kind, 640f, 430f, bossType = boss, hpOverride = 1200f)
                        z.angle = kotlin.math.PI.toFloat()
                        z.attackDirX = -1f; z.attackDirY = 0f
                        z.attackKind = atkKind
                        z.attackPhase = phase
                        z.attackPhaseDuration = 1.0f
                        z.attackTimer = prog
                        z.attackSide = 0
                        mainClock.advanceTimeBy(1); waitForIdle()
                        showcase.add(label to cropAroundWorld(renderFrame(), 625f, 430f, w = 220, h = 190))
                    }
                    snapPose("Runner STRIKE", ZombieKind.RUNNER, null, ZombieAttackKind.RUNNER_LUNGE, ZombieAttackPhase.STRIKE, 0.55f)
                    snapPose("Bloater WINDUP", ZombieKind.BLOATER, null, ZombieAttackKind.BLOATER_SLAM, ZombieAttackPhase.WINDUP, 0.85f)
                    snapPose("Bloater SLAM", ZombieKind.BLOATER, null, ZombieAttackKind.BLOATER_SLAM, ZombieAttackPhase.STRIKE, 0.60f)
                    snapPose("Shield BASH", ZombieKind.RIOT_SHIELD, null, ZombieAttackKind.SHIELD_BASH, ZombieAttackPhase.STRIKE, 0.60f)
                    snapPose("Spitter SPIT", ZombieKind.SPITTER, null, ZombieAttackKind.SPITTER_SPIT, ZombieAttackPhase.WINDUP, 0.90f)
                    snapPose("Stalker X-SLASH", ZombieKind.STALKER, null, ZombieAttackKind.STALKER_SLASH, ZombieAttackPhase.STRIKE, 0.60f)
                    snapPose("Necro CAST", ZombieKind.NECRO_SPAWNER, null, ZombieAttackKind.NECRO_CAST, ZombieAttackPhase.WINDUP, 0.88f)
                    snapPose("Regurgitator BITE", ZombieKind.RIOT_SHIELD, ZombieBossType.REGURGITATOR, ZombieAttackKind.BOSS_JAW_BITE, ZombieAttackPhase.WINDUP, 0.88f)
                    snapPose("Devastator RAM", ZombieKind.RIOT_SHIELD, ZombieBossType.DEVASTATOR, ZombieAttackKind.BOSS_SHOULDER_RAM, ZombieAttackPhase.STRIKE, 0.60f)
                    snapPose("Wicker CLEAVE", ZombieKind.RIOT_SHIELD, ZombieBossType.WICKER_APEX, ZombieAttackKind.BOSS_REAPER_CLEAVE, ZombieAttackPhase.STRIKE, 0.60f)
                    buildStrip(showcase, cols = 5, outFile = File(snapDir, "archetypes_showcase_strip.png"))

                    // --- D. Полное окно 1167×754: толпа в разных фазах + Разрушитель ---
                    engine.zombies.clear()
                    engine.localPlayer.x = 640f; engine.localPlayer.y = 430f
                    val kinds = ZombieKind.entries
                    repeat(14) { k ->
                        val a = k * (Math.PI * 2.0 / 14.0)
                        val zx = 640f + (kotlin.math.cos(a) * (72.0 + (k % 3) * 32.0)).toFloat()
                        val zy = 430f + (kotlin.math.sin(a) * (66.0 + (k % 2) * 28.0)).toFloat()
                        val cz = engine.spawnDebugZombie(kinds[k % kinds.size], zx, zy, hpOverride = 300f)
                        cz.angle = kotlin.math.atan2(430f - zy, 640f - zx)
                        cz.attackDirX = kotlin.math.cos(cz.angle); cz.attackDirY = kotlin.math.sin(cz.angle)
                        cz.attackKind = ZombieShooterEngine.meleeKindFor(cz)
                        cz.attackPhase = when (k % 4) {
                            0 -> ZombieAttackPhase.WINDUP
                            1 -> ZombieAttackPhase.STRIKE
                            2 -> ZombieAttackPhase.RECOVERY
                            else -> ZombieAttackPhase.IDLE
                        }
                        cz.attackPhaseDuration = 1f
                        cz.attackTimer = 0.62f
                        cz.attackSide = k % 2
                    }
                    val boss = engine.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 725f, 430f, bossType = ZombieBossType.DEVASTATOR)
                    boss.angle = kotlin.math.PI.toFloat()
                    boss.attackKind = ZombieAttackKind.BOSS_SHOULDER_RAM
                    boss.attackPhase = ZombieAttackPhase.STRIKE
                    boss.attackPhaseDuration = 1f; boss.attackTimer = 0.60f
                    mainClock.advanceTimeBy(1); waitForIdle()
                    ImageIO.write(renderFrame(), "PNG", File(snapDir, "desktop_1167x754_crowd.png"))
                }
            }

            // 2. Имитация телефона 360×800 — читаемость поз в мобильном масштабе
            if (snapDir != null) {
                ZombieSession.reset()
                ZombieProfileStore.save(context, profile)
                AppPlatform.bridge = object : PlatformBridge by baseBridge {
                    override val handlesGameKeys: Boolean get() = false
                }
                runDesktopComposeUiTest(width = 360, height = 800) {
                    mainClock.autoAdvance = false
                    val bmp = ImageBitmap(360, 800)
                    setContent {
                        ProvideAdaptiveLayout {
                            ZombieShooterScreen(
                                currentTrack = null, isPlaying = false,
                                appTheme = AppTheme.DARK, amoledBlack = false,
                                gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                                onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                                onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                            )
                        }
                    }
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    onNodeWithText("В бой!").performClick()
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    val eng = ZombieSession.getOrCreate(context)
                    eng.autoAimEnabled = false
                    eng.zombies.clear()
                    eng.localPlayer.x = 640f; eng.localPlayer.y = 430f
                    val z1 = eng.spawnDebugZombie(ZombieKind.SHAMBLER, 684f, 430f, hpOverride = 300f)
                    z1.angle = kotlin.math.PI.toFloat(); z1.attackKind = ZombieAttackKind.SHAMBLER_SWIPE
                    z1.attackPhase = ZombieAttackPhase.STRIKE; z1.attackPhaseDuration = 1f; z1.attackTimer = 0.58f
                    val z2 = eng.spawnDebugZombie(ZombieKind.BLOATER, 588f, 412f, hpOverride = 300f)
                    z2.angle = 0.25f; z2.attackKind = ZombieAttackKind.BLOATER_SLAM
                    z2.attackPhase = ZombieAttackPhase.WINDUP; z2.attackPhaseDuration = 1f; z2.attackTimer = 0.85f
                    val z3 = eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 642f, 368f, hpOverride = 300f)
                    z3.angle = kotlin.math.PI.toFloat() * 0.5f; z3.attackKind = ZombieAttackKind.SHIELD_BASH
                    z3.attackPhase = ZombieAttackPhase.STRIKE; z3.attackPhaseDuration = 1f; z3.attackTimer = 0.62f
                    mainClock.advanceTimeBy(1); waitForIdle()
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    ImageIO.write(toBuffered(bmp), "PNG", File(snapDir, "mobile_360x800_sim_melee.png"))
                }
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun deathFinaleVisualFrameSequenceAudit() {
        val snapDir = System.getenv("BAKA_ZOMBIE_FINALE_SNAP_DIR")
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it).apply { mkdirs() } }

        fun toBuffered(bmp: ImageBitmap): BufferedImage {
            val pngBytes = checkNotNull(Image.makeFromBitmap(bmp.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)).bytes
            return ImageIO.read(ByteArrayInputStream(pngBytes))
        }

        fun countDiffPixels(a: BufferedImage, b: BufferedImage, rx: Int, ry: Int, rw: Int, rh: Int): Int {
            var diff = 0
            val x0 = rx.coerceIn(0, a.width - 1)
            val y0 = ry.coerceIn(0, a.height - 1)
            val x1 = (rx + rw).coerceAtMost(a.width)
            val y1 = (ry + rh).coerceAtMost(a.height)
            for (y in y0 until y1) {
                for (x in x0 until x1) {
                    if (a.getRGB(x, y) != b.getRGB(x, y)) diff++
                }
            }
            return diff
        }

        fun buildStrip(panels: List<Pair<String, BufferedImage>>, cols: Int, outFile: File) {
            if (panels.isEmpty()) return
            val pw = panels[0].second.width
            val ph = panels[0].second.height
            val headerH = 28
            val gap = 6
            val rows = (panels.size + cols - 1) / cols
            val outW = cols * pw + (cols + 1) * gap
            val outH = rows * (ph + headerH) + (rows + 1) * gap
            val canvas = BufferedImage(outW, outH, BufferedImage.TYPE_INT_ARGB)
            val g = canvas.createGraphics()
            g.color = AwtColor(10, 14, 22)
            g.fillRect(0, 0, outW, outH)
            g.font = AwtFont("SansSerif", AwtFont.BOLD, 13)
            for ((idx, pair) in panels.withIndex()) {
                val col = idx % cols
                val row = idx / cols
                val ox = gap + col * (pw + gap)
                val oy = gap + row * (ph + headerH + gap)
                g.color = AwtColor(24, 32, 48)
                g.fillRect(ox, oy, pw, headerH)
                g.color = AwtColor(238, 246, 255)
                g.drawString(pair.first, ox + 8, oy + 19)
                g.drawImage(pair.second, ox, oy + headerH, null)
                g.color = AwtColor(78, 102, 136)
                g.stroke = BasicStroke(1.5f)
                g.drawRect(ox, oy, pw, ph + headerH)
            }
            g.dispose()
            ImageIO.write(canvas, "PNG", outFile)
        }

        val dataDir = Files.createTempDirectory("baka-zombie-finale-qa").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride

        AndroidCompatEnv.init(appName = "BakaZombieFinaleQA", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-finale-qa")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink

        val profile = ZombiePlayerProfile(
            playerName = "Teto",
            level = 8,
            credits = 1200,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.ONSLAUGHT_HELIPAD,
            unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
            equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HVM_001_PISTOL),
            autoAimEnabled = false,
            deathAnimationEnabled = true
        )

        try {
            // 1. Окно ПК 1167×754 — 8-кадровая лента ключевых фаз (падение, захват, отрыв, оба хвата, встречный рывок, срыв, укус)
            ZombieSession.reset()
            ZombieProfileStore.save(context, profile)
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = true
            }
            runDesktopComposeUiTest(width = 1167, height = 754) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(1167, 754)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            currentTrack = null, isPlaying = false,
                            appTheme = AppTheme.DARK, amoledBlack = false,
                            gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                            onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                            onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                        )
                    }
                }
                fun renderFrame(): BufferedImage {
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return toBuffered(bmp)
                }
                fun cropArenaCenter(img: BufferedImage, cropW: Int = 460, cropH: Int = 340): BufferedImage {
                    val arenaB = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                    val centerX = ((arenaB.left + arenaB.right) * 0.5f).roundToInt()
                    val centerY = ((arenaB.top + arenaB.bottom) * 0.5f).roundToInt()
                    val cx = (centerX - cropW / 2).coerceIn(0, img.width - cropW)
                    val cy = (centerY - cropH / 2).coerceIn(0, img.height - cropH)
                    return img.getSubimage(cx, cy, cropW, cropH)
                }

                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                val eng = ZombieSession.getOrCreate(context)
                eng.selectSlot(1)
                eng.autoAimEnabled = false
                eng.zombies.clear()
                eng.localPlayer.x = 640f; eng.localPlayer.y = 430f
                eng.localPlayer.emergencyReviveAvailable = false
                eng.localPlayer.shield = 0
                eng.localPlayer.hp = 1
                eng.localPlayer.invulnTimer = 0f

                val killer = eng.spawnDebugZombie(ZombieKind.SHAMBLER, 676f, 430f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.RUNNER, 606f, 366f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.BLOATER, 578f, 474f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.SPITTER, 695f, 488f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.STALKER, 572f, 412f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.SHAMBLER, 648f, 504f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 692f, 366f, hpOverride = 400f)
                killer.attackPhase = ZombieAttackPhase.IDLE
                killer.meleeCooldown = 0f

                repeat(45) {
                    if (eng.status != ZombieGameStatus.GAME_OVER) {
                        mainClock.advanceTimeBy(16); waitForIdle()
                    }
                }
                assertEquals(ZombieGameStatus.GAME_OVER, eng.status)
                mainClock.advanceTimeBy(16); waitForIdle()

                // Проверяем видимую кнопку «Пропустить» внутри арены
                val arenaRect = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                val skipRect = onNodeWithTag("zombie-finale-skip").fetchSemanticsNode().boundsInRoot
                assertTrue(
                    skipRect.left >= arenaRect.left - 2f && skipRect.right <= arenaRect.right + 2f &&
                        skipRect.top >= arenaRect.top - 2f && skipRect.bottom <= arenaRect.bottom + 2f,
                    "Skip button must stay inside arena: skip=$skipRect arena=$arenaRect"
                )

                val targetsSec = listOf(
                    0.26f to "1. Падение + оружие (0.26с)",
                    0.70f to "2. Прижал и тянет (0.70с)",
                    0.96f to "3. Отрыв руки + перехват (0.96с)",
                    1.68f to "4. Оба хвата: рывок A (1.68с)",
                    2.46f to "5. Встречный рывок B (2.46с)",
                    2.98f to "6. Срыв хвата (2.98с)",
                    3.64f to "7. Прикрыл и кусает (3.64с)",
                    4.02f to "8. Финальная поза (4.02с)"
                )
                var curSec = 0.016f
                val panels = ArrayList<Pair<String, BufferedImage>>(targetsSec.size)
                var prevImg: BufferedImage? = null
                for ((targetSec, label) in targetsSec) {
                    while (curSec < targetSec) {
                        mainClock.advanceTimeBy(16); waitForIdle()
                        curSec += 0.016f
                    }
                    val full = renderFrame()
                    val crop = cropArenaCenter(full)
                    if (prevImg != null) {
                        val diff = countDiffPixels(prevImg, crop, 0, 0, crop.width, crop.height)
                        assertTrue(diff > 180, "Expected visible animation change at $label, diff=$diff")
                    }
                    prevImg = crop
                    panels.add(label to crop)
                }
                if (snapDir != null) {
                    buildStrip(panels, cols = 4, outFile = File(snapDir, "death_finale_desktop_strip.png"))
                    // Полный кадр окна 1167×754 в момент перетягивания с кнопкой «Пропустить»
                    // уже виден в 4-й панели, плюс сохраним полный кадр финала
                    ImageIO.write(renderFrame(), "PNG", File(snapDir, "death_finale_desktop_1167x754_full.png"))
                }

                // 2. Варианты: Щитоносец против Бегуна, Босс + толпа, У стены, Одиночный захват
                if (snapDir != null) {
                    val variants = ArrayList<Pair<String, BufferedImage>>(4)
                    fun captureVariant(title: String, setup: (ZombieShooterEngine) -> Unit, seekSec: Float) {
                        // Переходим через пропуск -> новый забег -> настройка -> смерть -> прокрутка до seekSec
                        if (onAllNodesWithTag("zombie-finale-skip").fetchSemanticsNodes().isNotEmpty()) {
                            onNodeWithTag("zombie-finale-skip").performClick()
                            repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                        }
                        onNodeWithText("Ещё раз").performClick()
                        repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                        val e = ZombieSession.getOrCreate(context)
                        e.selectSlot(1)
                        e.autoAimEnabled = false
                        e.zombies.clear()
                        e.localPlayer.emergencyReviveAvailable = false
                        e.localPlayer.shield = 0
                        e.localPlayer.hp = 1
                        e.localPlayer.invulnTimer = 0f
                        setup(e)
                        repeat(70) {
                            if (e.status != ZombieGameStatus.GAME_OVER) {
                                mainClock.advanceTimeBy(16); waitForIdle()
                            }
                        }
                        assertEquals(ZombieGameStatus.GAME_OVER, e.status, title)
                        val ticks = (seekSec / 0.016f).toInt().coerceAtLeast(1)
                        repeat(ticks) { mainClock.advanceTimeBy(16); waitForIdle() }
                        variants.add(title to cropArenaCenter(renderFrame()))
                    }

                    captureVariant("A. Щитоносец vs Бегун (1.75с)", { e ->
                        e.localPlayer.x = 640f; e.localPlayer.y = 430f
                        val sh = e.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 680f, 430f, hpOverride = 400f)
                        e.spawnDebugZombie(ZombieKind.RUNNER, 602f, 368f, hpOverride = 400f)
                        sh.attackPhase = ZombieAttackPhase.IDLE; sh.meleeCooldown = 0f
                    }, 1.75f)

                    captureVariant("B. Босс Разрушитель + толпа (2.40с)", { e ->
                        e.localPlayer.x = 640f; e.localPlayer.y = 430f
                        val boss = e.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 692f, 430f, bossType = ZombieBossType.DEVASTATOR)
                        boss.attackCooldown = 9f; boss.secondaryCooldown = 9f; boss.meleeCooldown = 0f
                        e.spawnDebugZombie(ZombieKind.BLOATER, 588f, 372f, hpOverride = 400f)
                        e.spawnDebugZombie(ZombieKind.SHAMBLER, 570f, 478f, hpOverride = 300f)
                        e.spawnDebugZombie(ZombieKind.RUNNER, 698f, 492f, hpOverride = 300f)
                        e.spawnDebugZombie(ZombieKind.SPITTER, 642f, 512f, hpOverride = 300f)
                    }, 2.40f)

                    captureVariant("C. У стены (зеркальная ось, 1.85с)", { e ->
                        val wall = e.mapLayout.obstacles.first { it.blocksBullets }
                        e.localPlayer.x = (wall.x - 20f).coerceAtLeast(45f)
                        e.localPlayer.y = wall.y + wall.h * 0.5f
                        val k = e.spawnDebugZombie(ZombieKind.SHAMBLER, e.playerX - 35f, e.playerY, hpOverride = 400f)
                        e.spawnDebugZombie(ZombieKind.STALKER, e.playerX - 24f, e.playerY + 56f, hpOverride = 400f)
                        k.attackPhase = ZombieAttackPhase.IDLE; k.meleeCooldown = 0f
                    }, 1.85f)

                    captureVariant("D. Один враг — поедание (1.75с)", { e ->
                        e.localPlayer.x = 640f; e.localPlayer.y = 430f
                        val b = e.spawnDebugZombie(ZombieKind.BLOATER, 678f, 430f, hpOverride = 400f)
                        b.attackPhase = ZombieAttackPhase.IDLE; b.meleeCooldown = 0f
                    }, 1.75f)

                    buildStrip(variants, cols = 2, outFile = File(snapDir, "death_finale_variants_strip.png"))
                }
            }

            // 3. Узкая мобильная раскладка 360×800 (имитация Compose Desktop, не физический Android)
            ZombieSession.reset()
            ZombieProfileStore.save(
                context,
                profile.copy(
                    selectedClass = ZombieClass.MEDIC,
                    unlockedWeapons = setOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN),
                    equippedWeapons = listOf(ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.STRIPPER_SHOTGUN, null)
                )
            )
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = false
            }
            runDesktopComposeUiTest(width = 360, height = 800) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(360, 800)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            currentTrack = null, isPlaying = false,
                            appTheme = AppTheme.DARK, amoledBlack = false,
                            gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                            onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                            onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                        )
                    }
                }
                fun renderMob(): BufferedImage {
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return toBuffered(bmp)
                }

                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                val eng = ZombieSession.getOrCreate(context)
                eng.selectSlot(1)
                eng.autoAimEnabled = false
                eng.zombies.clear()
                eng.localPlayer.x = 640f; eng.localPlayer.y = 430f
                eng.localPlayer.emergencyReviveAvailable = false
                eng.localPlayer.shield = 0
                eng.localPlayer.hp = 1
                eng.localPlayer.invulnTimer = 0f
                val k = eng.spawnDebugZombie(ZombieKind.SHAMBLER, 676f, 430f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.RUNNER, 604f, 366f, hpOverride = 400f)
                k.attackPhase = ZombieAttackPhase.IDLE; k.meleeCooldown = 0f

                repeat(45) {
                    if (eng.status != ZombieGameStatus.GAME_OVER) {
                        mainClock.advanceTimeBy(16); waitForIdle()
                    }
                }
                assertEquals(ZombieGameStatus.GAME_OVER, eng.status)
                mainClock.advanceTimeBy(16); waitForIdle()

                val arenaRect = onNodeWithTag("zombie-arena").fetchSemanticsNode().boundsInRoot
                val skipRect = onNodeWithTag("zombie-finale-skip").fetchSemanticsNode().boundsInRoot
                assertTrue(skipRect.left >= arenaRect.left - 2f && skipRect.right <= arenaRect.right + 2f)

                val mobMarks = listOf(
                    0.30f to "Мобиль: Падение",
                    0.96f to "Мобиль: Отрыв руки",
                    1.76f to "Мобиль: Перетягивание",
                    3.62f to "Мобиль: Победитель кусает"
                )
                var curSec = 0.016f
                val mobPanels = ArrayList<Pair<String, BufferedImage>>(4)
                val cropY = arenaRect.top.toInt().coerceIn(0, 800 - 10)
                val cropH = (arenaRect.bottom - arenaRect.top).toInt().coerceIn(200, 800 - cropY)
                for ((tSec, label) in mobMarks) {
                    while (curSec < tSec) {
                        mainClock.advanceTimeBy(16); waitForIdle()
                        curSec += 0.016f
                    }
                    // Вырезаем точную область арены (360×arenaH) включая кнопку «Пропустить» целиком
                    mobPanels.add(label to renderMob().getSubimage(0, cropY, 360, cropH))
                }
                if (snapDir != null) {
                    buildStrip(mobPanels, cols = 4, outFile = File(snapDir, "death_finale_mobile_360x800_strip.png"))
                }
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun operativeClassDesignVisualSheetAudit() {
        val snapDirPath = (System.getenv("ZOMBIE_OPER_SNAP_DIR") ?: System.getProperty("zombie.oper.snapDir"))
            ?.takeIf { it.isNotBlank() }
        val snapDir = snapDirPath?.let { File(it).apply { mkdirs() } }
        fun toBuffered(ib: ImageBitmap): BufferedImage {
            val encoded = Image.makeFromBitmap(ib.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
            return ImageIO.read(ByteArrayInputStream(encoded.bytes))
        }

        // 1. Сводный лист: 3 портрета 240×240, 3 аватара 76×76, 3 вида сверху (крупный 3x и боевой 1x)
        runDesktopComposeUiTest(width = 960, height = 740) {
            mainClock.autoAdvance = false
            val bmp = ImageBitmap(960, 740)
            val classes = listOf(
                Triple(ZombieClass.ASSAULT, ZombieWeaponDef.MIXMASTER_AR, ZombieItemTier.RED),
                Triple(ZombieClass.MEDIC, ZombieWeaponDef.MP5_KRAKEN, ZombieItemTier.STANDARD),
                Triple(ZombieClass.HEAVY, ZombieWeaponDef.HOTSPOT_LMG, ZombieItemTier.BLACK)
            )
            setContent {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ComposeColor(0xFF090D14))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Ряд 1: Большие портреты витрины
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        classes.forEach { (cls, wpn, tier) ->
                            Box(
                                modifier = Modifier
                                    .size(260.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(2.dp, cls.accentColor.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            ) {
                                ZombieOperativeShowcase(cls, wpn, tier, Modifier.fillMaxSize())
                            }
                        }
                    }
                    // Ряд 2: Компактные аватары (как в списке классов и коопе)
                    Row(horizontalArrangement = Arrangement.spacedBy(48.dp)) {
                        classes.forEach { (cls, wpn, tier) ->
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .border(1.5.dp, cls.accentColor.copy(alpha = 0.7f), RoundedCornerShape(10.dp))
                            ) {
                                ZombieOperativeAvatar(cls, wpn, tier, Modifier.fillMaxSize())
                            }
                        }
                    }
                    // Ряд 3: Вид сверху на арене (крупный зум + реальный масштаб арены)
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        classes.forEach { (cls, wpn, tier) ->
                            Box(
                                modifier = Modifier
                                    .size(260.dp, 260.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ComposeColor(0xFF141C26))
                                    .border(1.5.dp, cls.accentColor.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            ) {
                                ComposeCanvas(modifier = Modifier.fillMaxSize()) {
                                    // Крупный зум сверху (под углом -15°)
                                    drawSculptedOperativeRig(
                                        cx = size.width * 0.42f,
                                        cy = size.height * 0.44f,
                                        r = 46f,
                                        angleDeg = -15f,
                                        cls = cls,
                                        weapon = wpn,
                                        weaponTier = tier,
                                        isLocal = true
                                    )
                                    // Реальный масштаб на арене в правом нижнем углу (r = 16f)
                                    drawSculptedOperativeRig(
                                        cx = size.width * 0.76f,
                                        cy = size.height * 0.78f,
                                        r = 16f,
                                        angleDeg = 0f,
                                        cls = cls,
                                        weapon = wpn,
                                        weaponTier = tier,
                                        isLocal = true
                                    )
                                }
                            }
                        }
                    }
                }
            }
            repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
            checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
            val img = toBuffered(bmp)
            assertEquals(960, img.width)
            assertEquals(740, img.height)
            if (snapDir != null) {
                ImageIO.write(img, "png", File(snapDir, "operative_design_sheet.png"))
            }
        }

        // 2. Реальный рендер всех 7 видов зомби + 3 боссов + героев прямо на боевой арене (Outpost-7)
        runDesktopComposeUiTest(width = 1120, height = 700) {
            mainClock.autoAdvance = false
            val bmp = ImageBitmap(1120, 700)
            val eng = ZombieShooterEngine(kotlin.random.Random(777))
            eng.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 777L,
                localLoadout = ZombieLoadout(
                    selectedClass = ZombieClass.ASSAULT,
                    equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.STRIPPER_SHOTGUN)
                ),
                localName = "Assault",
                localPeerId = "host",
                remotePlayers = listOf(
                    ZombieShooterEngine.RemotePlayerInit("g1", "Medic", ZombieLoadout(selectedClass = ZombieClass.MEDIC, equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MP5_KRAKEN, ZombieWeaponDef.HVM_001_PISTOL))),
                    ZombieShooterEngine.RemotePlayerInit("g2", "Heavy", ZombieLoadout(selectedClass = ZombieClass.HEAVY, equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.HOTSPOT_LMG, ZombieWeaponDef.HVM_001_PISTOL)))
                ),
                isCoop = true,
                authoritativeHost = true
            )
            eng.setViewportSize(1120f, 700f, compactPhone = false)
            eng.zombies.clear()
            eng.players[0].x = 460f; eng.players[0].y = 320f; eng.players[0].angle = 0f; eng.players[0].currentSlot = 1
            eng.players[1].x = 460f; eng.players[1].y = 430f; eng.players[1].angle = 0f; eng.players[1].currentSlot = 1
            eng.players[2].x = 460f; eng.players[2].y = 540f; eng.players[2].angle = 0f; eng.players[2].currentSlot = 1

            // Ряд 7 обычных зомби (лицом к игрокам)
            val kinds = listOf(
                ZombieKind.SHAMBLER, ZombieKind.RUNNER, ZombieKind.BLOATER,
                ZombieKind.SPITTER, ZombieKind.RIOT_SHIELD, ZombieKind.STALKER, ZombieKind.NECRO_SPAWNER
            )
            kinds.forEachIndexed { idx, kind ->
                val z = eng.spawnDebugZombie(kind, 560f + idx * 54f, 340f + (idx % 2) * 34f, hpOverride = kind.baseHp)
                z.angle = Math.PI.toFloat() * 0.92f
                z.stalkerLungeTimer = 0.2f // показываем Сталкера целиком для аудита
            }
            // Ряд 3 боссов
            val bossTypes = listOf(ZombieBossType.REGURGITATOR, ZombieBossType.DEVASTATOR, ZombieBossType.WICKER_APEX)
            bossTypes.forEachIndexed { idx, bType ->
                val bz = eng.spawnDebugZombie(ZombieKind.BLOATER, 590f + idx * 120f, 520f, bossType = bType)
                bz.angle = Math.PI.toFloat()
            }

            val pal = buildZombiePalette(GameTheme.NEON, AppTheme.DARK, amoledBlack = false, secondaryTheme = AppTheme.DARK, vividTheme = true)
            setContent {
                Box(modifier = Modifier.fillMaxSize().background(ComposeColor(0xFF0A0D12))) {
                    ZombieArenaCanvas(
                        engine = eng,
                        frameTickProvider = { 1 },
                        palette = pal,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
            checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
            val fullImg = toBuffered(bmp)
            if (snapDir != null) {
                ImageIO.write(fullImg, "png", File(snapDir, "zombies_and_bosses_arena.png"))
                // Крупный кроп области с героями, 7 зомби и 3 боссами (чтобы разглядеть каждую деталь!)
                val crop = fullImg.getSubimage(180, 120, 780, 460)
                ImageIO.write(crop, "png", File(snapDir, "zombies_and_bosses_closeup.png"))
            }
        }

        // 3. Боевой аудит 2×2: кровь при попаданиях, отрыв конечностей/раны, вспышка гранаты и кратер/ошмётки
        if (snapDir != null) {
            runDesktopComposeUiTest(width = 960, height = 640) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(960, 640)
                val eng = ZombieShooterEngine(kotlin.random.Random(2026))
                val pal = buildZombiePalette(GameTheme.NEON, AppTheme.DARK, amoledBlack = false, secondaryTheme = AppTheme.DARK, vividTheme = true)
                val tickState = androidx.compose.runtime.mutableStateOf(0)
                eng.startNewRun(
                    loadout = ZombieLoadout(
                        selectedClass = ZombieClass.ASSAULT,
                        equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.STRIPPER_SHOTGUN)
                    ),
                    location = ZombieLocation.OUTPOST_7,
                    difficulty = ZombieDifficulty.NORMAL,
                    seed = 2026L
                )
                eng.setViewportSize(960f, 640f, compactPhone = false)
                eng.autoAimEnabled = false
                eng.pointerAiming = false
                eng.zombies.clear()
                eng.localPlayer.x = 500f; eng.localPlayer.y = 430f; eng.localPlayer.angle = 0f
                eng.selectSlot(1)

                setContent {
                    Box(modifier = Modifier.fillMaxSize().background(ComposeColor(0xFF0A0D12))) {
                        ZombieArenaCanvas(
                            engine = eng,
                            frameTickProvider = { tickState.value },
                            palette = pal,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                fun snapCrop(): BufferedImage {
                    tickState.value++
                    mainClock.advanceTimeBy(16); waitForIdle()
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return toBuffered(bmp).getSubimage(200, 120, 560, 380)
                }

                // Панель 1: Кровь при попаданиях + раны + отрыв рук у живых зомби
                val z1 = eng.spawnDebugZombie(ZombieKind.SHAMBLER, 620f, 390f, hpOverride = 210f)
                val z2 = eng.spawnDebugZombie(ZombieKind.RUNNER, 635f, 445f, hpOverride = 160f)
                val z3 = eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 650f, 490f, hpOverride = 260f)
                z1.angle = Math.PI.toFloat(); z2.angle = Math.PI.toFloat(); z3.angle = Math.PI.toFloat()
                eng.aimInputX = 1f; eng.aimInputY = -0.25f
                eng.manualFiring = true
                repeat(14) { eng.step(1f / 60f) }
                eng.aimInputX = 1f; eng.aimInputY = 0.08f
                repeat(10) { eng.step(1f / 60f) }
                val p1 = snapCrop()
                eng.manualFiring = false

                // Панель 2: Явный вид повреждённых зомби (без 1 руки / без 2 рук / треснутый щит + оторванные части на полу)
                z1.limbFlags = ZombieShooterEngine.LIMB_LEFT_ARM_LOST
                z1.hp = z1.maxHp * 0.42f
                z2.limbFlags = ZombieShooterEngine.LIMB_LEFT_ARM_LOST or ZombieShooterEngine.LIMB_RIGHT_ARM_LOST
                z2.hp = z2.maxHp * 0.25f
                z3.limbFlags = ZombieShooterEngine.LIMB_ARMOR_DAMAGED
                z3.hp = z3.maxHp * 0.45f
                eng.spawnSeveredGib(590f, 415f, -0.5f, 0.4f, ZombieShooterEngine.ZombieGibKind.ARM, ZombieKind.SHAMBLER, null, 17f)
                eng.spawnSeveredGib(612f, 468f, 0.4f, 0.7f, ZombieShooterEngine.ZombieGibKind.HEAD, ZombieKind.RUNNER, null, 15f)
                repeat(24) { eng.step(1f / 60f) }
                val p2 = snapCrop()

                // Панель 3: Детонация гранаты — самый момент вспышки, двойная волна, осколки и разрыв толпы!
                eng.spawnDebugZombie(ZombieKind.SHAMBLER, 665f, 410f, hpOverride = 75f)
                eng.spawnDebugZombie(ZombieKind.RUNNER, 685f, 445f, hpOverride = 65f)
                eng.spawnDebugZombie(ZombieKind.SPITTER, 650f, 455f, hpOverride = 70f)
                eng.localPlayer.skillECooldown = 0f
                eng.clearMouseAim()
                eng.aimInputX = 1f
                eng.aimInputY = 0f
                eng.triggerSkillE()
                var safety = 0
                while (eng.explosions.isEmpty() && safety++ < 70) {
                    eng.step(1f / 60f)
                }
                val p3 = snapCrop()

                // Панель 4: 0.28с после детонации — огненный шар/дым, обугленный кратер с углями и разлетевшиеся конечности!
                repeat(18) { eng.step(1f / 60f) }
                val p4 = snapCrop()

                val out = BufferedImage(560 * 2 + 12, 380 * 2 + 12, BufferedImage.TYPE_INT_ARGB)
                val g = out.createGraphics()
                g.color = java.awt.Color(9, 13, 20)
                g.fillRect(0, 0, out.width, out.height)
                g.drawImage(p1, 0, 0, null)
                g.drawImage(p2, 572, 0, null)
                g.drawImage(p3, 0, 392, null)
                g.drawImage(p4, 572, 392, null)
                g.dispose()
                ImageIO.write(out, "png", File(snapDir, "gore_dismember_grenade_audit.png"))
            }
        }
    }

    @Test
    fun borderlessFullscreenVisualAudit() {
        val snapDirPath = (System.getenv("BAKA_ZOMBIE_BORDERLESS_SNAP_DIR")
            ?: System.getProperty("zombie.borderless.snapDir"))
            ?.takeIf { it.isNotBlank() }
        val snapDir = snapDirPath?.let { File(it).apply { mkdirs() } }

        fun toBuffered(ib: ImageBitmap): BufferedImage {
            val encoded = Image.makeFromBitmap(ib.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
            return ImageIO.read(ByteArrayInputStream(encoded.bytes))
        }

        val dataDir = Files.createTempDirectory("baka-zombie-borderless-qa").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        AndroidCompatEnv.init(appName = "BakaZombieBorderlessQA", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-borderless-qa")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink
        val profile = ZombiePlayerProfile(
            playerName = "Teto",
            credits = 2450,
            xp = 380,
            level = 6,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            weaponTiers = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD,
                ZombieWeaponDef.MIXMASTER_AR to ZombieItemTier.RED,
                ZombieWeaponDef.SHOCKFIELD_PLASMA to ZombieItemTier.BLACK
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            autoAimEnabled = false
        )

        fun populateCombatScene(eng: ZombieShooterEngine, nearCorner: Boolean = false) {
            eng.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 777L,
                localLoadout = profile.toLoadout(),
                localName = "Teto",
                localPeerId = "host",
                remotePlayers = listOf(
                    ZombieShooterEngine.RemotePlayerInit("g1", "Medic", ZombieLoadout(selectedClass = ZombieClass.MEDIC)),
                    ZombieShooterEngine.RemotePlayerInit("g2", "Heavy", ZombieLoadout(selectedClass = ZombieClass.HEAVY))
                ),
                isCoop = false,
                authoritativeHost = true
            )
            eng.autoAimEnabled = false
            eng.selectSlot(1)
            eng.zombies.clear()
            if (nearCorner) {
                eng.localPlayer.x = 76f
                eng.localPlayer.y = 84f
                eng.players[1].x = 132f; eng.players[1].y = 148f
                eng.players[2].x = 185f; eng.players[2].y = 92f
            } else {
                val ammoPad = eng.pads.first { it.def.kind == ZombiePadKind.AMMO_TERMINAL }
                eng.localPlayer.x = ammoPad.def.x
                eng.localPlayer.y = ammoPad.def.y
                eng.players[1].x = ammoPad.def.x - 54f; eng.players[1].y = ammoPad.def.y + 42f
                eng.players[2].x = ammoPad.def.x - 62f; eng.players[2].y = ammoPad.def.y - 38f
            }
            eng.localPlayer.shield = 65
            eng.localPlayer.creditsEarned = 640
            eng.applyClientSnapshot(5, 0f, ZombieGameStatus.RUNNING, 14850) {}
            val px = eng.localPlayer.x
            val py = eng.localPlayer.y
            eng.spawnDebugZombie(ZombieKind.SHAMBLER, px + 135f, py - 38f)
            eng.spawnDebugZombie(ZombieKind.RUNNER, px + 170f, py + 45f)
            eng.spawnDebugZombie(ZombieKind.BLOATER, px + 215f, py + 12f)
            eng.spawnDebugZombie(ZombieKind.SPITTER, px + 250f, py - 58f)
            val boss = eng.spawnDebugZombie(
                ZombieKind.RIOT_SHIELD,
                px + 235f,
                py + 58f,
                bossType = ZombieBossType.DEVASTATOR
            )
            boss.bossTelegraphTimer = 0.45f
            boss.bossTelegraphMax = 0.85f
            boss.bossAimAngle = Math.PI.toFloat()
            eng.aimAtNormalizedScreen(0.68f, 0.46f)
            eng.localPlayer.pointerAiming = true
            eng.triggerSkillQ()
        }

        try {
            val cases = listOf(
                Triple("borderless_16x9_1280x720", 1280, 720),
                Triple("borderless_16x10_1280x800", 1280, 800),
                Triple("borderless_21x9_1680x720", 1680, 720)
            )
            for ((name, w, h) in cases) {
                ZombieSession.reset()
                ZombieProfileStore.save(context, profile)
                AppPlatform.bridge = object : PlatformBridge by baseBridge {
                    override val handlesGameKeys: Boolean get() = true
                }
                runDesktopComposeUiTest(width = w, height = h) {
                    mainClock.autoAdvance = false
                    val bmp = ImageBitmap(w, h)
                    setContent {
                        ProvideAdaptiveLayout {
                            ZombieShooterScreen(
                                currentTrack = null, isPlaying = false,
                                appTheme = AppTheme.DARK, amoledBlack = false,
                                gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                                onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                                onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                            )
                        }
                    }
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    onNodeWithText("В бой!").performClick()
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    // F11 -> полноценный безрамочный режим
                    scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyUp))
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                    val eng = ZombieSession.getOrCreate(context)
                    populateCombatScene(eng, nearCorner = (name == "borderless_16x10_1280x800"))
                    eng.setViewportSize(w.toFloat(), h.toFloat(), compactPhone = false)
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    val img = toBuffered(bmp)
                    assertEquals(w, img.width)
                    assertEquals(h, img.height)
                    if (snapDir != null) {
                        ImageIO.write(img, "png", File(snapDir, "$name.png"))
                    }

                    if (name == "borderless_16x9_1280x720" && snapDir != null) {
                        // Пауза поверх безрамочного экрана
                        onNodeWithTag("zombie-fs-pause").performClick()
                        repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                        checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                        ImageIO.write(toBuffered(bmp), "png", File(snapDir, "borderless_16x9_paused.png"))

                        // Выход из паузы и возврат в оконный режим по F11
                        onNodeWithText("Продолжить").performClick()
                        repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                        scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyDown))
                        scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyUp))
                        repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                        checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                        ImageIO.write(toBuffered(bmp), "png", File(snapDir, "windowed_restored_1280x720.png"))
                    }
                }
            }

            // Мобильная горизонтальная раскладка 20:9 (800×360) — проверяем визуал в общем аудите
            if (snapDir != null) {
                ZombieSession.reset()
                ZombieProfileStore.save(context, profile)
                AppPlatform.bridge = object : PlatformBridge by baseBridge {
                    override val handlesGameKeys: Boolean get() = false
                }
                runDesktopComposeUiTest(width = 800, height = 360) {
                    mainClock.autoAdvance = false
                    val bmp = ImageBitmap(800, 360)
                    setContent {
                        ProvideAdaptiveLayout {
                            ZombieShooterScreen(
                                currentTrack = null, isPlaying = false,
                                appTheme = AppTheme.DARK, amoledBlack = false,
                                gameTheme = GameTheme.NEON, gameSecondaryTheme = AppTheme.DARK,
                                onSelectGameTheme = {}, onSelectGameSecondaryTheme = {},
                                onTogglePlayPause = {}, onSkipNext = {}, onClose = {}
                            )
                        }
                    }
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    onNodeWithText("В бой!").performClick()
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    val eng = ZombieSession.getOrCreate(context)
                    populateCombatScene(eng, nearCorner = false)
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    ImageIO.write(toBuffered(bmp), "png", File(snapDir, "mobile_landscape_800x360.png"))
                }
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun mobileLandscapeTwinStickVisualAudit() {
        val snapDirPath = (System.getenv("BAKA_ZOMBIE_MOBILE_SNAP_DIR")
            ?: System.getProperty("zombie.mobile.snapDir"))
            ?.takeIf { it.isNotBlank() }
        val snapDir = snapDirPath?.let { File(it).apply { mkdirs() } }

        fun toBuffered(ib: ImageBitmap): BufferedImage {
            val encoded = Image.makeFromBitmap(ib.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
            return ImageIO.read(ByteArrayInputStream(encoded.bytes))
        }

        val dataDir = Files.createTempDirectory("baka-zombie-mobile-qa").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        AndroidCompatEnv.init(appName = "BakaZombieMobileQA", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-mobile-qa")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink
        val profile = ZombiePlayerProfile(
            playerName = "Teto",
            credits = 2450,
            xp = 380,
            level = 6,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            weaponTiers = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD,
                ZombieWeaponDef.MIXMASTER_AR to ZombieItemTier.RED,
                ZombieWeaponDef.SHOCKFIELD_PLASMA to ZombieItemTier.BLACK
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            autoAimEnabled = true
        )

        fun setupScene(eng: ZombieShooterEngine, showGrenadePreview: Boolean, nearAmmo: Boolean) {
            eng.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 808L,
                localLoadout = profile.toLoadout(),
                localName = "Teto",
                localPeerId = "host",
                remotePlayers = listOf(
                    ZombieShooterEngine.RemotePlayerInit("g1", "Medic", ZombieLoadout(selectedClass = ZombieClass.MEDIC)),
                    ZombieShooterEngine.RemotePlayerInit("g2", "Heavy", ZombieLoadout(selectedClass = ZombieClass.HEAVY))
                ),
                isCoop = false,
                authoritativeHost = true
            )
            eng.autoAimEnabled = true
            eng.selectSlot(1)
            eng.zombies.clear()
            if (nearAmmo) {
                val ammoPad = eng.pads.first { it.def.kind == ZombiePadKind.AMMO_TERMINAL }
                eng.localPlayer.x = ammoPad.def.x
                eng.localPlayer.y = ammoPad.def.y
            } else {
                eng.localPlayer.x = 640f
                eng.localPlayer.y = 430f
            }
            val px = eng.localPlayer.x
            val py = eng.localPlayer.y
            eng.players[1].x = px - 58f; eng.players[1].y = py + 38f
            eng.players[2].x = px - 64f; eng.players[2].y = py - 36f
            eng.localPlayer.shield = 72
            eng.localPlayer.hp = (eng.localPlayer.maxHp * 0.78f).toInt()
            eng.localPlayer.creditsEarned = 640
            eng.applyClientSnapshot(5, 0f, ZombieGameStatus.RUNNING, 14850) {}
            eng.spawnDebugZombie(ZombieKind.SHAMBLER, px + 145f, py - 35f)
            eng.spawnDebugZombie(ZombieKind.RUNNER, px + 185f, py + 42f)
            eng.spawnDebugZombie(ZombieKind.BLOATER, px + 230f, py + 8f)
            eng.spawnDebugZombie(ZombieKind.SPITTER, px + 265f, py - 52f)
            val boss = eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, px + 255f, py + 58f, bossType = ZombieBossType.DEVASTATOR)
            boss.bossTelegraphTimer = 0.45f
            boss.bossTelegraphMax = 0.85f
            boss.bossAimAngle = Math.PI.toFloat()
            eng.triggerSkillQ()
            if (showGrenadePreview) {
                eng.setThrowPreview(true, px + 215f, py - 12f)
            }
        }

        try {
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = false
            }

            // 1. 16:9 телефон (640×360 dp) — полный бой с боссом, отрядом, радаром и стиками
            ZombieSession.reset()
            ZombieProfileStore.save(context, profile)
            runDesktopComposeUiTest(width = 640, height = 360) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(640, 360)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, {}
                        )
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                val eng = ZombieSession.getOrCreate(context)
                setupScene(eng, showGrenadePreview = false, nearAmmo = false)
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                val img = toBuffered(bmp)
                assertEquals(640, img.width)
                assertEquals(360, img.height)
                if (snapDir != null) ImageIO.write(img, "png", File(snapDir, "mobile_16x9_640x360_combat.png"))
            }

            // 2. 20:9 телефон (800×360 dp) — Лобби + Бой с прицельным броском гранаты и АММО + Пауза + Результаты
            ZombieSession.reset()
            ZombieProfileStore.save(context, profile)
            runDesktopComposeUiTest(width = 800, height = 360) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(800, 360)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, {}
                        )
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                if (snapDir != null) {
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    ImageIO.write(toBuffered(bmp), "png", File(snapDir, "mobile_20x9_800x360_lobby.png"))
                }

                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                val eng = ZombieSession.getOrCreate(context)
                setupScene(eng, showGrenadePreview = true, nearAmmo = true)
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                val combatImg = toBuffered(bmp)
                assertEquals(800, combatImg.width)
                if (snapDir != null) ImageIO.write(combatImg, "png", File(snapDir, "mobile_20x9_800x360_combat_grenade.png"))

                // Пауза в горизонтальном режиме
                eng.pause()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                if (snapDir != null) {
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    ImageIO.write(toBuffered(bmp), "png", File(snapDir, "mobile_20x9_800x360_pause.png"))
                }

                // Итоги забега в горизонтальном режиме
                onNodeWithText("Продолжить").performClick()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                eng.localPlayer.alive = false
                eng.localPlayer.hp = 0
                eng.applyClientSnapshot(5, 0f, ZombieGameStatus.GAME_OVER, 14850) {}
                repeat(4) { mainClock.advanceTimeBy(16); waitForIdle() }
                if (onAllNodesWithTag("zombie-finale-skip").fetchSemanticsNodes().isNotEmpty()) {
                    onNodeWithTag("zombie-finale-skip").performClick()
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                }
                if (snapDir != null) {
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    ImageIO.write(toBuffered(bmp), "png", File(snapDir, "mobile_20x9_800x360_postmatch.png"))
                }
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun coopGuestUiFrameTimeAndCameraSmoothnessWith20HzSnapshotsAndBurst() {
        val dataDir = Files.createTempDirectory("baka-zombie-guest-ui-perf").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        val prevCoop = ZombieSession.coopSessionOverride

        AndroidCompatEnv.init(appName = "BakaGuestUiPerf", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-guest-ui-perf")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink

        val profile = ZombiePlayerProfile(
            playerName = "GuestUI",
            level = 5,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR),
            equippedWeapons = listOf(ZombieWeaponDef.HVM_001_PISTOL, ZombieWeaponDef.MIXMASTER_AR, ZombieWeaponDef.HVM_001_PISTOL)
        )

        val guestSession = ZombieCoopSession("127.0.0.1:1")
        try {
            AppPlatform.bridge = baseBridge
            ZombieSession.reset()
            ZombieProfileStore.save(context, profile)
            ZombieSession.coopSessionOverride = guestSession

            runDesktopComposeUiTest(width = 1280, height = 720) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(1280, 720)
                val eng = ZombieSession.getOrCreate(context)
                eng.configureMatch(
                    location = ZombieLocation.OUTPOST_7,
                    difficulty = ZombieDifficulty.NORMAL,
                    seed = 7777L,
                    localLoadout = profile.toLoadout(),
                    localName = "GuestUI",
                    localPeerId = "g1",
                    remotePlayers = listOf(
                        ZombieShooterEngine.RemotePlayerInit("host", "HostUI", ZombieLoadout(selectedClass = ZombieClass.HEAVY)),
                        ZombieShooterEngine.RemotePlayerInit("g2", "AllyUI", ZombieLoadout(selectedClass = ZombieClass.MEDIC))
                    ),
                    isCoop = true,
                    authoritativeHost = false
                )
                eng.localPlayer.x = 430f
                eng.localPlayer.y = 430f
                guestSession.bindEngine(eng)
                guestSession.setHostModeForTest(false, "g1")

                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, {}
                        )
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                eng.setCameraZoom(1.18f)
                eng.setViewportSize(800f, 450f, compactPhone = true)
                eng.autoAimEnabled = false
                eng.localPlayer.x = 430f
                eng.localPlayer.y = 430f
                eng.localPlayer.moveInputX = 1f

                fun makeSnap(t: Float, gx: Float): String {
                    val zs = ArrayList<ZombieNetZombieSnap>(24)
                    for (k in 0 until 24) {
                        val zx = (280f + (k % 6) * 110f + 90f * t).coerceAtMost(1200f)
                        val zy = 140f + (k / 6) * 145f
                        zs.add(ZombieNetZombieSnap(200 + k, ZombieKind.SHAMBLER, zx, zy, 0f, 70f, 70f))
                    }
                    return ZombieWireCodec.encodeHostSnapshot(
                        ZombieHostSnapshot(
                            t = t, wave = 4, waveBreak = 0f, status = ZombieGameStatus.RUNNING, score = 4200,
                            players = listOf(
                                ZombieNetPlayerSnap("host", (300f + 160f * t).coerceAtMost(1180f), 490f, 0f, 165, 165, 30, false, 0f, 0f, 1, false, true, 10, 200, ZombieClass.HEAVY),
                                ZombieNetPlayerSnap("g1", gx, 430f, 0f, 120, 120, 15, false, 0f, 0f, 1, false, true, 7, 150, ZombieClass.ASSAULT),
                                ZombieNetPlayerSnap("g2", (320f + 140f * t).coerceAtMost(1180f), 370f, 0f, 110, 110, 0, false, 0f, 0f, 0, false, true, 6, 140, ZombieClass.MEDIC)
                            ),
                            zombies = zs, pickups = emptyList(), turrets = emptyList(), fields = emptyList(),
                            barrels = emptyList(), hazards = emptyList(), events = emptyList()
                        )
                    )
                }

                // Первый снимок + прогрев JIT
                guestSession.dispatchWireForTest("host", makeSnap(0.05f, 430f))
                repeat(6) {
                    mainClock.advanceTimeBy(16)
                    waitForIdle()
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                }

                val totalFrameMs = ArrayList<Double>(90)
                val uiTickOnlyMs = ArrayList<Double>(90)
                val snapTickOnlyMs = ArrayList<Double>(30)
                val quietTickOnlyMs = ArrayList<Double>(60)
                var burstTickMs = 0.0
                val trail = ArrayList<Float>(90)
                var snapT = 0.10f
                var prevCamX = eng.cameraRect.left
                var camZero = 0
                var camBack = 0
                for (f in 0 until 90) {
                    trail.add(eng.localPlayer.x)
                    var hadSnap = false
                    var isBurst = false
                    if (f == 45) {
                        // Пачка из 3 снимков за один UI-кадр (имитация джиттер-всплеска)
                        isBurst = true
                        hadSnap = true
                        repeat(3) {
                            val lagIdx = (trail.size - 5).coerceAtLeast(0)
                            guestSession.dispatchWireForTest("host", makeSnap(snapT, trail[lagIdx]))
                            snapT += 0.05f
                        }
                    } else if (f % 3 == 0 && f !in 43..44) {
                        hadSnap = true
                        val lagIdx = (trail.size - 5).coerceAtLeast(0)
                        guestSession.dispatchWireForTest("host", makeSnap(snapT, trail[lagIdx]))
                        snapT += 0.05f
                    }
                    val t0 = System.nanoTime()
                    mainClock.advanceTimeBy(16)
                    waitForIdle()
                    val tAfterTick = System.nanoTime()
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    val tEnd = System.nanoTime()

                    val tickMs = (tAfterTick - t0) / 1_000_000.0
                    val fullMs = (tEnd - t0) / 1_000_000.0
                    uiTickOnlyMs.add(tickMs)
                    totalFrameMs.add(fullMs)
                    if (isBurst) burstTickMs = tickMs
                    else if (hadSnap) snapTickOnlyMs.add(tickMs)
                    else quietTickOnlyMs.add(tickMs)

                    val curCam = eng.cameraRect.left
                    if (f in 10..70) {
                        val d = curCam - prevCamX
                        if (kotlin.math.abs(d) < 0.05f) camZero++
                        if (d < -0.05f) camBack++
                    }
                    prevCamX = curCam
                }
                uiTickOnlyMs.sort()
                snapTickOnlyMs.sort()
                quietTickOnlyMs.sort()
                totalFrameMs.sort()
                val tickP50 = uiTickOnlyMs[uiTickOnlyMs.size / 2]
                val tickP95 = uiTickOnlyMs[(uiTickOnlyMs.size * 95) / 100]
                val snapP50 = snapTickOnlyMs[snapTickOnlyMs.size / 2]
                val quietP50 = quietTickOnlyMs[quietTickOnlyMs.size / 2]
                val fullP50 = totalFrameMs[totalFrameMs.size / 2]
                val fullP95 = totalFrameMs[(totalFrameMs.size * 95) / 100]
                val snapDeltaMs = (snapP50 - quietP50).coerceAtLeast(0.0)
                val burstDeltaMs = (burstTickMs - quietP50).coerceAtLeast(0.0)
                println(
                    "GUEST_UI_PERF_AUDIT: uiTickP50=${"%.2f".format(tickP50)}ms uiTickP95=${"%.2f".format(tickP95)}ms " +
                        "snapTickP50=${"%.2f".format(snapP50)}ms quietTickP50=${"%.2f".format(quietP50)}ms " +
                        "snapDelta=${"%.2f".format(snapDeltaMs)}ms burst3SnapTick=${"%.2f".format(burstTickMs)}ms " +
                        "burstDelta=${"%.2f".format(burstDeltaMs)}ms camZero=$camZero camBack=$camBack"
                )
                assertEquals(0, camZero, "Guest UI camera must move smoothly every rendered frame")
                assertEquals(0, camBack, "Guest UI camera must never jump backward during 20Hz + burst snapshots")
                assertTrue(snapDeltaMs < 3.0, "20Hz snapshot ingest must not spike UI frame time: delta=${snapDeltaMs}ms")
                assertTrue(burstDeltaMs < 6.0, "3-snapshot burst must not spike UI frame time: delta=${burstDeltaMs}ms")
            }
        } finally {
            guestSession.disconnect()
            ZombieSession.coopSessionOverride = prevCoop
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun coopFourFixesVisualAudit16x9And20x9() {
        val snapDirPath = (System.getenv("BAKA_ZOMBIE_COOP_FIX_SNAP_DIR")
            ?: System.getProperty("zombie.coopFix.snapDir"))
            ?.takeIf { it.isNotBlank() }
        val snapDir = snapDirPath?.let { File(it).apply { mkdirs() } }

        fun toBuffered(ib: ImageBitmap): BufferedImage {
            val encoded = Image.makeFromBitmap(ib.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
            return ImageIO.read(ByteArrayInputStream(encoded.bytes))
        }

        val dataDir = Files.createTempDirectory("baka-zombie-coop-fixes-qa").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        AndroidCompatEnv.init(appName = "BakaCoopFixesQA", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-coop-fixes-qa")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink

        val profile = ZombiePlayerProfile(
            playerName = "Teto",
            credits = 3200,
            xp = 410,
            level = 9,
            selectedClass = ZombieClass.ASSAULT,
            selectedLocation = ZombieLocation.OUTPOST_7,
            unlockedWeapons = setOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            weaponTiers = mapOf(
                ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD,
                ZombieWeaponDef.MIXMASTER_AR to ZombieItemTier.RED,
                ZombieWeaponDef.SHOCKFIELD_PLASMA to ZombieItemTier.BLACK
            ),
            equippedWeapons = listOf(
                ZombieWeaponDef.HVM_001_PISTOL,
                ZombieWeaponDef.MIXMASTER_AR,
                ZombieWeaponDef.SHOCKFIELD_PLASMA
            ),
            autoAimEnabled = false
        )

        fun populateWave10CoopScene(eng: ZombieShooterEngine) {
            eng.configureMatch(
                location = ZombieLocation.OUTPOST_7,
                difficulty = ZombieDifficulty.NORMAL,
                seed = 1010L,
                localLoadout = profile.toLoadout(),
                localName = "Teto",
                localPeerId = "peer-local",
                remotePlayers = listOf(
                    ZombieShooterEngine.RemotePlayerInit("peer-h1", "Grom", ZombieLoadout(selectedClass = ZombieClass.HEAVY)),
                    ZombieShooterEngine.RemotePlayerInit("peer-m1", "Lina", ZombieLoadout(selectedClass = ZombieClass.MEDIC)),
                    ZombieShooterEngine.RemotePlayerInit("peer-h2", "Kors", ZombieLoadout(selectedClass = ZombieClass.HEAVY))
                ),
                isCoop = false,
                authoritativeHost = true
            )
            eng.autoAimEnabled = false
            eng.selectSlot(1)
            eng.zombies.clear()
            eng.popups.clear()
            val px = 560f
            val py = 430f
            eng.localPlayer.x = px; eng.localPlayer.y = py
            eng.localPlayer.hp = 98; eng.localPlayer.shield = 64; eng.localPlayer.creditsEarned = 1240
            // 3 напарника (2 одинаковых HEAVY #2 и #4 + раненый MEDIC #3 с SOS/реанимацией)
            eng.players[1].apply { x = px - 52f; y = py - 46f; hp = 148; shield = 90 }
            eng.players[2].apply { x = px - 44f; y = py + 54f; hp = 0; shield = 0; downed = true; bleedoutTimer = 13.4f; reviveProgress = 0.48f }
            eng.players[3].apply { x = px - 92f; y = py + 12f; hp = 72; shield = 35 }

            eng.applyClientSnapshot(10, 0f, ZombieGameStatus.RUNNING, 38420) {}
            eng.setClientWaveBanner("ВОЛНА 10 · БОСС", 2.0f)

            // Волна 10: Мех-босс Разрушитель в фазе ЯРОСТИ (единая пара HP/maxHp на верхней и мировой шкалах)
            val scaledHp = ZombieBossType.DEVASTATOR.baseHp * (1f + 9 * 0.16f) * (1f + 0.35f * 3)
            val mech = eng.spawnDebugZombie(
                ZombieKind.RIOT_SHIELD,
                px + 215f,
                py + 12f,
                bossType = ZombieBossType.DEVASTATOR,
                hpOverride = scaledHp
            )
            mech.hp = scaledHp * 0.42f
            mech.bossPhase2 = true
            mech.stunTimer = 6f
            mech.attackCooldown = 99f
            mech.secondaryCooldown = 99f

            // Обычные враги + свежие брызги крови от убийства зомби гостем + лужа + оторванная рука на полу
            eng.spawnDebugZombie(ZombieKind.SHAMBLER, px + 118f, py - 52f, hpOverride = 90f)
            eng.spawnDebugZombie(ZombieKind.RUNNER, px + 146f, py + 64f, hpOverride = 75f)
            eng.spawnClientZombieDeathSplash(px + 96f, py + 16f, ZombieKind.SHAMBLER, null, 15f)
            eng.spawnSeveredGib(px + 96f, py + 16f, 0.7f, 0.3f, ZombieShooterEngine.ZombieGibKind.ARM, ZombieKind.SHAMBLER, null, 15f)
            eng.spawnClientZombieDeathSplash(px + 132f, py - 18f, ZombieKind.SPITTER, null, 14f)
            eng.snapCameraToLocalPlayer()
        }

        try {
            val mobileCases = listOf(
                Triple("coop_16x9_640x360_wave10_mech_squad", 640, 360),
                Triple("coop_20x9_800x360_wave10_mech_squad", 800, 360)
            )
            for ((name, w, h) in mobileCases) {
                ZombieSession.reset()
                ZombieProfileStore.save(context, profile)
                AppPlatform.bridge = object : PlatformBridge by baseBridge {
                    override val handlesGameKeys: Boolean get() = false
                }
                runDesktopComposeUiTest(width = w, height = h) {
                    mainClock.autoAdvance = false
                    val bmp = ImageBitmap(w, h)
                    setContent {
                        ProvideAdaptiveLayout {
                            ZombieShooterScreen(
                                null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                                {}, {}, {}, {}, {}
                            )
                        }
                    }
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    onNodeWithText("В бой!").performClick()
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    val eng = ZombieSession.getOrCreate(context)
                    populateWave10CoopScene(eng)
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }

                    assertEquals(0, onAllNodesWithTag("zombie-squad-mate-peer-local").fetchSemanticsNodes().size)
                    onNodeWithTag("zombie-squad-mate-peer-h1").assertIsDisplayed()
                    onNodeWithTag("zombie-squad-mate-peer-m1").assertIsDisplayed()
                    onNodeWithTag("zombie-squad-mate-peer-h2").assertIsDisplayed()
                    onNodeWithTag("zombie-boss-bar").assertIsDisplayed()
                    assertTrue(eng.popups.none { it.text.matches(Regex("^[+-]?\\d+!?$")) })

                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    val img = toBuffered(bmp)
                    assertEquals(w, img.width)
                    assertEquals(h, img.height)
                    if (snapDir != null) ImageIO.write(img, "png", File(snapDir, "$name.png"))
                }
            }

            // Дополнительно снимаем ПК безрамочный 16:9 (1280×720) с новым отрядом и Мехом волны 10
            if (snapDir != null) {
                ZombieSession.reset()
                ZombieProfileStore.save(context, profile)
                AppPlatform.bridge = object : PlatformBridge by baseBridge {
                    override val handlesGameKeys: Boolean get() = true
                }
                runDesktopComposeUiTest(width = 1280, height = 720) {
                    mainClock.autoAdvance = false
                    val bmp = ImageBitmap(1280, 720)
                    setContent {
                        ProvideAdaptiveLayout {
                            ZombieShooterScreen(
                                null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                                {}, {}, {}, {}, {}
                            )
                        }
                    }
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    onNodeWithText("В бой!").performClick()
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyDown))
                    scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyUp))
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    val eng = ZombieSession.getOrCreate(context)
                    populateWave10CoopScene(eng)
                    eng.setViewportSize(1280f, 720f, compactPhone = false)
                    repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    ImageIO.write(toBuffered(bmp), "png", File(snapDir, "coop_desktop_1280x720_wave10_mech_squad.png"))
                }
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }

    @Test
    fun classesLootCasesAndOrganicAcidVisualAudit() {
        val snapDirPath = (System.getenv("BAKA_ZOMBIE_LOOT_SNAP_DIR")
            ?: System.getProperty("zombie.loot.snapDir"))
            ?.takeIf { it.isNotBlank() }
        val snapDir = snapDirPath?.let { File(it).apply { mkdirs() } }

        fun toBuffered(ib: ImageBitmap): BufferedImage {
            val encoded = Image.makeFromBitmap(ib.asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)!!
            return ImageIO.read(ByteArrayInputStream(encoded.bytes))
        }

        val dataDir = Files.createTempDirectory("baka-zombie-loot-audit").toFile()
        val realBridge = AppPlatform.bridge
        val realContext = AndroidCompatEnv.appContext
        val prevSink = ZombieSession.audioSinkOverride
        AndroidCompatEnv.init(appName = "BakaZombieLootAudit", dataDir = dataDir)
        val context = Context()
        val library = MusicLibrary(context, "baka-zombie-loot-audit")
        val transport = ScriptedTransport()
        val baseBridge = DesktopPlatformBridge(
            appContext = context,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        ZombieSession.audioSinkOverride = SilentSink

        try {
            // 1. 16:9 (640×360) мобильный старт с нуля: голый Штурмовик с кулаками против Громилы-падальщика волны 1
            ZombieSession.reset()
            ZombieProfileStore.save(context, ZombiePlayerProfile(selectedClass = ZombieClass.ASSAULT, selectedLocation = ZombieLocation.OUTPOST_7, autoAimEnabled = false))
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = false
            }
            runDesktopComposeUiTest(width = 640, height = 360) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(640, 360)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                val eng = ZombieSession.getOrCreate(context)
                eng.autoAimEnabled = false
                eng.zombies.clear()
                eng.localPlayer.x = 580f; eng.localPlayer.y = 430f
                eng.localPlayer.angle = 0f
                eng.localPlayer.punchTimer = 0.16f
                eng.localPlayer.punchSide = 1
                val brute = eng.spawnDebugZombie(ZombieKind.SHAMBLER, 650f, 430f, bossType = ZombieBossType.SCAVENGER_BRUTE)
                brute.angle = kotlin.math.PI.toFloat()
                brute.attackDirX = -1f; brute.attackDirY = 0f
                brute.attackKind = ZombieAttackKind.BOSS_BRUTE_SLAM
                brute.attackPhase = ZombieAttackPhase.WINDUP
                brute.attackPhaseDuration = 0.65f
                brute.attackTimer = 0.42f
                eng.spawnDebugZombie(ZombieKind.SHAMBLER, 715f, 385f)
                eng.snapCameraToLocalPlayer()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("КУЛАКИ").assertIsDisplayed()
                onNodeWithTag("zombie-mobile-class", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Sniper", useUnmergedTree = true).assertIsDisplayed()
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "01_combat_16x9_naked_fists_miniboss.png"))
            }

            // 2. 20:9 (800×360) мобильный: Штурмовик с активными 5с ББ-пулями + органические кислотные лужи + выпавший кейс босса!
            val assaultGeared = ZombiePlayerProfile(
                playerName = "TetoAP",
                credits = 1480,
                materials = 65,
                level = 8,
                selectedClass = ZombieClass.ASSAULT,
                selectedLocation = ZombieLocation.MELTDOWN_LAB,
                unlockedWeapons = setOf(ZombieWeaponDef.VALKYRIE_CARBINE, ZombieWeaponDef.FROSTLINE_AMR, ZombieWeaponDef.SHOCKFIELD_PLASMA),
                weaponTiers = mapOf(
                    ZombieWeaponDef.VALKYRIE_CARBINE to ZombieItemTier.RED,
                    ZombieWeaponDef.FROSTLINE_AMR to ZombieItemTier.BLACK,
                    ZombieWeaponDef.SHOCKFIELD_PLASMA to ZombieItemTier.STANDARD
                ),
                equippedWeapons = listOf(ZombieWeaponDef.VALKYRIE_CARBINE, ZombieWeaponDef.FROSTLINE_AMR, ZombieWeaponDef.SHOCKFIELD_PLASMA),
                unlockedArmors = setOf(ZombieArmorDef.GRAPHENE_VISOR, ZombieArmorDef.RUBICON_RIG),
                equippedArmor = mapOf(ZombieArmorSlot.HELMET to ZombieArmorDef.GRAPHENE_VISOR, ZombieArmorSlot.VEST to ZombieArmorDef.RUBICON_RIG),
                autoAimEnabled = false
            )
            ZombieSession.reset()
            ZombieProfileStore.save(context, assaultGeared)
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = false
            }
            runDesktopComposeUiTest(width = 800, height = 360) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(800, 360)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                val eng = ZombieSession.getOrCreate(context)
                eng.autoAimEnabled = false
                eng.zombies.clear()
                eng.hazardPools.clear()
                eng.localPlayer.x = 500f; eng.localPlayer.y = 430f
                eng.localPlayer.angle = 0f
                eng.triggerSkillE() // 5.0s AP rounds active!
                // 3 врага в ряд включая Щитоносца + 2 органические лужи кислоты (свежая со всплеском и зрелая с пузырьками) + кейс босса!
                val riot = eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 620f, 430f, hpOverride = 500f)
                riot.angle = kotlin.math.PI.toFloat()
                eng.spawnDebugZombie(ZombieKind.BLOATER, 680f, 430f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.SPITTER, 740f, 430f, hpOverride = 300f)
                eng.spawnAcidPool(585f, 365f, 54f, 6.0f, 16f)
                eng.hazardPools.last().life = 4.6f // зрелая лужа с пузырьками
                eng.spawnAcidPool(640f, 498f, 48f, 5.5f, 16f)
                eng.hazardPools.last().life = 5.35f // свежая лужа со всплеском!
                eng.bossCaseDrops.add(
                    ZombieShooterEngine.BossCaseDropEntity(
                        id = "audit_drop_1",
                        x = 548f,
                        y = 492f,
                        tier = ZombieCaseTier.ASSAULT_VAULT,
                        bossType = ZombieBossType.DEVASTATOR,
                        wave = 10,
                        age = 1.2f
                    )
                )
                eng.aimInputX = 1f; eng.aimInputY = 0f; eng.manualFiring = true
                repeat(5) { mainClock.advanceTimeBy(16); waitForIdle() }
                eng.manualFiring = false
                eng.snapCameraToLocalPlayer()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "02_combat_20x9_assault_ap_acid_pool.png"))
            }

            // 3. Desktop 1280×720 безрамочный бой с ББ-пулями, органической кислотой и маяком кейса
            ZombieSession.reset()
            ZombieProfileStore.save(context, assaultGeared)
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = true
            }
            runDesktopComposeUiTest(width = 1280, height = 720) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(1280, 720)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK, {}, {}, {}, {}, {})
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("В бой!").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyDown))
                scene.sendKeyEvent(KeyEvent(Key.F11, KeyEventType.KeyUp))
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                val eng = ZombieSession.getOrCreate(context)
                eng.setViewportSize(1280f, 720f, compactPhone = false)
                eng.autoAimEnabled = false
                eng.zombies.clear()
                eng.hazardPools.clear()
                eng.localPlayer.x = 520f; eng.localPlayer.y = 430f
                eng.localPlayer.angle = 0f
                eng.triggerSkillE()
                val riot = eng.spawnDebugZombie(ZombieKind.RIOT_SHIELD, 650f, 430f, hpOverride = 500f)
                riot.angle = kotlin.math.PI.toFloat()
                eng.spawnDebugZombie(ZombieKind.BLOATER, 720f, 430f, hpOverride = 400f)
                eng.spawnDebugZombie(ZombieKind.SPITTER, 790f, 430f, hpOverride = 300f)
                eng.spawnAcidPool(605f, 355f, 58f, 6.0f, 16f)
                eng.hazardPools.last().life = 4.5f
                eng.spawnAcidPool(665f, 505f, 50f, 5.5f, 16f)
                eng.hazardPools.last().life = 5.35f
                eng.bossCaseDrops.add(
                    ZombieShooterEngine.BossCaseDropEntity(
                        id = "audit_drop_2",
                        x = 570f,
                        y = 505f,
                        tier = ZombieCaseTier.OMEGA_CACHE,
                        bossType = ZombieBossType.WICKER_APEX,
                        wave = 15,
                        age = 1.4f
                    )
                )
                eng.aimInputX = 1f; eng.aimInputY = 0f; eng.manualFiring = true
                repeat(5) { mainClock.advanceTimeBy(16); waitForIdle() }
                eng.manualFiring = false
                eng.snapCameraToLocalPlayer()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithTag("zombie-fs-class", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Sniper", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("LV.8", useUnmergedTree = true).assertIsDisplayed()
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "03_desktop_1280x720_combat_ap_acid.png"))
            }

            // 4 & 5. Desktop 1280×720 Арсенал: Хранилище кейсов + Открытие кейса со сравнением + Силуэты оружия и брони!
            val richArsenalProfile = ZombiePlayerProfile(
                playerName = "TetoLoot",
                credits = 2400,
                materials = 120,
                level = 11,
                selectedClass = ZombieClass.ASSAULT,
                unlockedWeapons = setOf(
                    ZombieWeaponDef.HVM_001_PISTOL,
                    ZombieWeaponDef.MAGNUM_REVOLVER,
                    ZombieWeaponDef.VALKYRIE_CARBINE,
                    ZombieWeaponDef.MIXMASTER_AR,
                    ZombieWeaponDef.SPECTRE_DMR,
                    ZombieWeaponDef.FROSTLINE_AMR,
                    ZombieWeaponDef.SHOCKFIELD_PLASMA,
                    ZombieWeaponDef.HOTSPOT_LMG // несовместимый ствол другого класса в инвентаре!
                ),
                weaponTiers = mapOf(
                    ZombieWeaponDef.VALKYRIE_CARBINE to ZombieItemTier.RED,
                    ZombieWeaponDef.FROSTLINE_AMR to ZombieItemTier.BLACK,
                    ZombieWeaponDef.SHOCKFIELD_PLASMA to ZombieItemTier.RED
                ),
                weaponLevels = mapOf(
                    ZombieWeaponDef.VALKYRIE_CARBINE to 4,
                    ZombieWeaponDef.FROSTLINE_AMR to 6
                ),
                equippedWeapons = listOf(ZombieWeaponDef.VALKYRIE_CARBINE, ZombieWeaponDef.FROSTLINE_AMR, ZombieWeaponDef.SHOCKFIELD_PLASMA),
                unlockedArmors = setOf(
                    ZombieArmorDef.HVM_HELMET,
                    ZombieArmorDef.GRAPHENE_VISOR,
                    ZombieArmorDef.DRAGONFLY_HELM,
                    ZombieArmorDef.RUBICON_RIG,
                    ZombieArmorDef.TITAN_PLATE,
                    ZombieArmorDef.CERBERUS_GAUNTLETS,
                    ZombieArmorDef.SHADOW_BOOTS
                ),
                equippedArmor = mapOf(
                    ZombieArmorSlot.HELMET to ZombieArmorDef.GRAPHENE_VISOR,
                    ZombieArmorSlot.VEST to ZombieArmorDef.RUBICON_RIG,
                    ZombieArmorSlot.GLOVES to ZombieArmorDef.CERBERUS_GAUNTLETS,
                    ZombieArmorSlot.BOOTS to ZombieArmorDef.SHADOW_BOOTS
                ),
                cases = listOf(
                    ZombieLootCase("c_field_1", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE, 1),
                    ZombieLootCase("c_tac_2", ZombieCaseTier.TACTICAL, ZombieBossType.REGURGITATOR, 5),
                    ZombieLootCase("c_vault_3", ZombieCaseTier.ASSAULT_VAULT, ZombieBossType.DEVASTATOR, 10),
                    ZombieLootCase("c_omega_4", ZombieCaseTier.OMEGA_CACHE, ZombieBossType.WICKER_APEX, 15)
                )
            )
            ZombieSession.reset()
            ZombieProfileStore.save(context, richArsenalProfile)
            AppPlatform.bridge = object : PlatformBridge by baseBridge {
                override val handlesGameKeys: Boolean get() = true
            }
            runDesktopComposeUiTest(width = 1280, height = 720) {
                mainClock.autoAdvance = false
                val bmp = ImageBitmap(1280, 720)
                setContent {
                    ProvideAdaptiveLayout {
                        ZombieShooterScreen(
                            null, false, AppTheme.DARK, false, GameTheme.NEON, AppTheme.DARK,
                            {}, {}, {}, {}, initialTab = ZombieScreenTab.ARSENAL, onClose = {}
                        )
                    }
                }
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                // Открываем контейнер «Омега» и снимаем экран открытия со сравнением
                onNodeWithTag("zombie-open-case-c_omega_4", useUnmergedTree = true).performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithTag("zombie-case-reveal-modal", useUnmergedTree = true).assertIsDisplayed()
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "04_desktop_1280x720_cases_reveal.png"))

                // Закрываем модалку и переходим во вкладку Оружие — снимаем витрину силуэтов + редкостей + несовместимого пулемёта
                onNodeWithTag("zombie-case-close", useUnmergedTree = true).performClick()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithTag("zombie-arsenal-tab-weapons", useUnmergedTree = true).performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("ИНВЕНТАРЬ", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("ЭКИПИРОВКА", useUnmergedTree = true).assertIsDisplayed()
                val equippedGun = ZombieWeaponDef.VALKYRIE_CARBINE
                val beforeScrap = ZombieProfileStore.load(context)
                onNodeWithTag("gun-scrap").performScrollTo().performClick()
                repeat(6) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("Отмена").performClick()
                repeat(6) { mainClock.advanceTimeBy(16); waitForIdle() }
                assertEquals(beforeScrap, ZombieProfileStore.load(context))
                onAllNodesWithText("Штурмовик", substring = true, ignoreCase = true).assertCountEquals(0)
                onAllNodesWithText("Тяжеловес", substring = true, ignoreCase = true).assertCountEquals(0)
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "05_desktop_1280x720_arsenal_weapons.png"))

                onNodeWithTag("gun-scrap").performClick()
                repeat(6) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithTag("gun-scrap-confirm").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                assertEquals(beforeScrap.dismantleWeapon(equippedGun), ZombieProfileStore.load(context))
                // Переходим во вкладку Броня — снимаем силуэты шлемов, жилетов, перчаток и ботинок
                onNodeWithTag("zombie-arsenal-tab-armor", useUnmergedTree = true).performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "06_desktop_1280x720_arsenal_armor.png"))

                // 7. Проверка всех трёх точных названий классов (Sniper / Medic / Tank) в выборе класса, навыках и лобби!
                onNodeWithText("Класс", substring = true).performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("Sniper", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Medic", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Tank", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("НАВЫКИ · Sniper", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Итог Sniper:", substring = true, useUnmergedTree = true).assertIsDisplayed()
                onAllNodesWithText("Штурмовик", substring = true, ignoreCase = true).assertCountEquals(0)
                onAllNodesWithText("Медик", substring = true, ignoreCase = true).assertCountEquals(0)
                onAllNodesWithText("Тяжеловес", substring = true, ignoreCase = true).assertCountEquals(0)
                onAllNodesWithText("SNIPER", substring = false).assertCountEquals(0)
                onAllNodesWithText("TANK", substring = false).assertCountEquals(0)
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "07_desktop_1280x720_classes_selection.png"))

                // Переключаемся на Medic -> проверяем НАВЫКИ · Medic, затем на Tank -> НАВЫКИ · Tank, затем обратно на Sniper
                onNodeWithText("Medic", useUnmergedTree = true).performClick()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("НАВЫКИ · Medic", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Итог Medic:", substring = true, useUnmergedTree = true).assertIsDisplayed()

                onNodeWithText("Tank", useUnmergedTree = true).performClick()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("НАВЫКИ · Tank", useUnmergedTree = true).assertIsDisplayed()
                onNodeWithText("Итог Tank:", substring = true, useUnmergedTree = true).assertIsDisplayed()

                // Переходим в Лобби и проверяем отображение Tank и раскрытую подсказку класса
                onNodeWithText("Лобби").performClick()
                repeat(3) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("Tank", useUnmergedTree = true).assertIsDisplayed()
                onAllNodesWithText("HP ", substring = true, useUnmergedTree = true).onFirst().performClick()
                repeat(2) { mainClock.advanceTimeBy(16); waitForIdle() }
                onNodeWithText("Оружие Tank:", substring = true, useUnmergedTree = true).assertIsDisplayed()
                checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                if (snapDir != null) ImageIO.write(toBuffered(bmp), "png", File(snapDir, "08_desktop_1280x720_lobby_tank.png"))
            }
        } finally {
            ZombieSession.reset()
            ZombieSession.audioSinkOverride = prevSink
            AppPlatform.bridge = realBridge
            AndroidCompatEnv.appContext = realContext
            library.close()
            dataDir.deleteRecursively()
        }
    }
}
