package com.myplayer.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runDesktopComposeUiTest
import androidx.compose.ui.unit.Density
import com.myplayer.app.compat.AndroidCompatEnv
import com.myplayer.app.library.MusicLibrary
import com.myplayer.app.system.ScriptedTransport
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import java.awt.Color as AwtColor
import java.awt.Font as AwtFont
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Аудит визуальной новеллы на узком экране (имитация телефона 360×800 в Compose Desktop):
 * появление персонажей, смена эмоций с включёнными эффектами и отсутствие мигания при быстрой
 * смене реплик. Использует только временный изолированный профиль и не трогает сохранения пользователя.
 */
@OptIn(ExperimentalTestApi::class, InternalComposeUiApi::class, ExperimentalComposeUiApi::class)
class VisualNovelUiAuditTest {

    private companion object {
        const val PHONE_W = 360
        const val PHONE_H = 800
    }

    private data class IsolatedAuditEnv(
        val dir: File,
        val ctx: Context,
        val prevCtx: Context?,
        val prevBridge: PlatformBridge?
    ) {
        fun close() {
            AppPlatform.bridge = prevBridge
            AndroidCompatEnv.appContext = prevCtx
            dir.deleteRecursively()
        }
    }

    private fun isolatedEnv(prefix: String): IsolatedAuditEnv {
        val prevCtx = AndroidCompatEnv.appContext
        val prevBridge = AppPlatform.bridge
        val dir = Files.createTempDirectory(prefix).toFile()
        AndroidCompatEnv.init(appName = "BakaVnAudit", dataDir = dir)
        val ctx = Context()
        AndroidCompatEnv.appContext = ctx
        val library = MusicLibrary(ctx, prefix)
        val transport = ScriptedTransport()
        AppPlatform.bridge = DesktopPlatformBridge(
            appContext = ctx,
            library = library,
            transport = { transport },
            previewTransport = { transport }
        )
        return IsolatedAuditEnv(dir, ctx, prevCtx, prevBridge)
    }

    private fun loadBundledScript(ctx: Context): Map<String, VnNode> =
        ctx.resources.openRawResource(com.myplayer.app.shared.R.raw.baka_backer_vn_alpha)
            .bufferedReader(Charsets.UTF_8)
            .use { VnScriptParser.parse(it.readText()) }

    private fun ImageBitmap.toBufferedImage(): BufferedImage {
        val bytes = checkNotNull(Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)).bytes
        return ImageIO.read(ByteArrayInputStream(bytes))
    }

    private fun saveStrip(frames: List<Pair<String, ImageBitmap>>, outputFile: File) {
        if (frames.isEmpty()) return
        val cols = frames.size
        val w = frames.first().second.width
        val h = frames.first().second.height
        val pad = 8
        val headerH = 26
        val sheet = BufferedImage(cols * (w + pad) + pad, h + headerH + pad * 2, BufferedImage.TYPE_INT_ARGB)
        val g = sheet.createGraphics()
        g.color = AwtColor(14, 15, 23)
        g.fillRect(0, 0, sheet.width, sheet.height)
        g.font = AwtFont("SansSerif", AwtFont.BOLD, 13)
        for ((idx, pair) in frames.withIndex()) {
            val (label, bmp) = pair
            val x = pad + idx * (w + pad)
            g.color = AwtColor(228, 232, 245)
            g.drawString(label, x + 4, pad + 17)
            g.drawImage(bmp.toBufferedImage(), x, pad + headerH, null)
            g.color = AwtColor(66, 74, 104)
            g.drawRect(x - 1, pad + headerH - 1, w + 1, h + 1)
        }
        g.dispose()
        outputFile.parentFile?.mkdirs()
        ImageIO.write(sheet, "png", outputFile)
    }

    private fun sampleAlphaCoverage(bmp: ImageBitmap, xStart: Int = 0, xEnd: Int = bmp.width, step: Int = 4): Float {
        val pixels = bmp.toPixelMap()
        var sum = 0f
        for (x in xStart until xEnd step step) {
            for (y in 0 until bmp.height step step) {
                sum += pixels[x, y].alpha
            }
        }
        return sum
    }

    private fun sampleDiffRatio(a: ImageBitmap, b: ImageBitmap, yStart: Int, yEnd: Int, step: Int = 4): Float {
        val pa = a.toPixelMap()
        val pb = b.toPixelMap()
        var diff = 0
        var total = 0
        for (x in 0 until a.width step step) {
            for (y in yStart until yEnd step step) {
                total++
                val ca = pa[x, y]
                val cb = pb[x, y]
                val delta = abs(ca.red - cb.red) + abs(ca.green - cb.green) + abs(ca.blue - cb.blue) + abs(ca.alpha - cb.alpha)
                if (delta > 0.08f) diff++
            }
        }
        return if (total == 0) 0f else diff.toFloat() / total
    }

    private fun sampleRegionLuma(bmp: ImageBitmap, yStart: Int, yEnd: Int, step: Int = 6): Float {
        val p = bmp.toPixelMap()
        var sum = 0f
        var count = 0
        for (x in 0 until bmp.width step step) {
            for (y in yStart until yEnd step step) {
                val c = p[x, y]
                sum += 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
                count++
            }
        }
        return if (count == 0) 0f else sum / count
    }

    @Test
    fun narrowScreenCharacterAppearanceAndEmotionSwitchesWithEffectsStayContinuous() {
        val env = isolatedEnv("baka-vn-audit-char")
        val ctx = env.ctx
        try {
            val script = loadBundledScript(ctx)
            var node by mutableStateOf(script.getValue("start"))
            runDesktopComposeUiTest(width = PHONE_W, height = PHONE_H) {
                setContent {
                    CompositionLocalProvider(LocalContext provides ctx, LocalDensity provides Density(1f, 1f)) {
                        Box(Modifier.fillMaxSize()) {
                            NovelCharacters(node, VnScene.forNode(node), compact = true, effects = true)
                        }
                    }
                }
                fun capture(): ImageBitmap {
                    val bmp = ImageBitmap(PHONE_W, PHONE_H)
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return bmp
                }

                // 1. Start node: empty stage on narrow screen
                waitForIdle()
                assertEquals(0f, sampleAlphaCoverage(capture()), "На стартовой реплике портретов быть не должно")

                // 2. Duet appearance on narrow screen (360×800, effects=true)
                mainClock.autoAdvance = false
                try {
                    node = script.getValue("d1_a1_01")
                    waitUntil(timeoutMillis = 15_000) {
                        mainClock.advanceTimeByFrame()
                        onAllNodesWithContentDescription("Касане Тето").fetchSemanticsNodes().isNotEmpty() &&
                            onAllNodesWithContentDescription("Хацунэ Мику").fetchSemanticsNodes().isEmpty() &&
                            onAllNodesWithContentDescription("Мику").fetchSemanticsNodes().isNotEmpty()
                    }
                    mainClock.advanceTimeBy(112)
                    val entering = capture()
                    val enterLeft = sampleAlphaCoverage(entering, 0, PHONE_W / 2)
                    val enterRight = sampleAlphaCoverage(entering, PHONE_W / 2, PHONE_W)
                    mainClock.advanceTimeBy(400)
                    val duetFull = capture()
                    val fullLeft = sampleAlphaCoverage(duetFull, 0, PHONE_W / 2)
                    val fullRight = sampleAlphaCoverage(duetFull, PHONE_W / 2, PHONE_W)
                    assertTrue(fullLeft > 300f && fullRight > 300f, "Обе героини должны быть видны на узком экране: L=$fullLeft R=$fullRight")
                    assertTrue(enterLeft > 0f && enterLeft < fullLeft, "Мику должна плавно появляться: $enterLeft / $fullLeft")
                    assertTrue(enterRight > 0f && enterRight < fullRight, "Тето должна плавно появляться: $enterRight / $fullRight")

                    // 3. Normal & rapid same-character emotion switches (Teto 4 emotions)
                    val tetoSeq = listOf("d1_a2_t_teto", "d1_a2_t_teto_2", "d1_a2_t_teto_3", "d1_a2_t_teto_4")
                    node = script.getValue(tetoSeq[0])
                    waitUntil(timeoutMillis = 15_000) {
                        mainClock.advanceTimeByFrame()
                        sampleAlphaCoverage(capture()) > 600f
                    }
                    mainClock.advanceTimeBy(450)
                    val settledEmotions = mutableListOf<ImageBitmap>()
                    val baseCoverage = sampleAlphaCoverage(capture())
                    settledEmotions += capture()

                    var minRatioNormal = 1f
                    for (nextId in tetoSeq.drop(1)) {
                        node = script.getValue(nextId)
                        // Wait for Coil decode (still preserving previous sprite!) then advance frame-by-frame across Crossfade
                        var frames = 0
                        while (frames < 26) { // ~416ms
                            mainClock.advanceTimeBy(16)
                            val cov = sampleAlphaCoverage(capture())
                            val ratio = cov / baseCoverage
                            if (ratio < minRatioNormal) minRatioNormal = ratio
                            frames++
                        }
                        settledEmotions += capture()
                    }
                    val expressionDiff01 = sampleDiffRatio(settledEmotions[0], settledEmotions[1], 0, PHONE_H)
                    val expressionDiff12 = sampleDiffRatio(settledEmotions[1], settledEmotions[2], 0, PHONE_H)
                    val expressionDiff23 = sampleDiffRatio(settledEmotions[2], settledEmotions[3], 0, PHONE_H)
                    println("VN_CHAR_AUDIT normal_teto_minAlphaRatio=$minRatioNormal diffs=$expressionDiff01,$expressionDiff12,$expressionDiff23 baseCov=$baseCoverage")
                    assertTrue(expressionDiff01 > 0.003f, "Эмоция Тето 0->1 должна визуально меняться: diff=$expressionDiff01")
                    assertTrue(expressionDiff12 > 0.003f, "Эмоция Тето 1->2 должна визуально меняться: diff=$expressionDiff12")
                    assertTrue(expressionDiff23 > 0.003f, "Эмоция Тето 2->3 должна визуально меняться: diff=$expressionDiff23")
                    assertTrue(minRatioNormal >= 0.85f, "Плавная смена эмоции не должна проседать/мигать: minRatio=$minRatioNormal")

                    // 4. Rapid emotion switching (every 48ms — faster than 230ms Crossfade!) across Teto + Rei + Miku
                    val rapidSeq = listOf(
                        "d1_a2_t_teto", "d1_a2_t_teto_2", "d1_a2_t_teto_3", "d1_a2_t_teto_4",
                        "d1_a2_t_teto_2", "d1_a2_t_teto_3", "d1_a2_t_teto", "d1_a2_t_teto_4"
                    )
                    var minRatioRapid = 1f
                    var maxSingleFrameDrop = 0f
                    var prevCov = sampleAlphaCoverage(capture())
                    for (id in rapidSeq) {
                        node = script.getValue(id)
                        repeat(3) { // 3 * 16ms = 48ms per rapid click
                            mainClock.advanceTimeBy(16)
                            val cov = sampleAlphaCoverage(capture())
                            val ratio = cov / baseCoverage
                            if (ratio < minRatioRapid) minRatioRapid = ratio
                            val drop = (prevCov - cov) / baseCoverage
                            if (drop > maxSingleFrameDrop) maxSingleFrameDrop = drop
                            prevCov = cov
                        }
                    }
                    // Let final expression settle and inspect all trailing frames
                    repeat(20) {
                        mainClock.advanceTimeBy(16)
                        val cov = sampleAlphaCoverage(capture())
                        val ratio = cov / baseCoverage
                        if (ratio < minRatioRapid) minRatioRapid = ratio
                        val drop = (prevCov - cov) / baseCoverage
                        if (drop > maxSingleFrameDrop) maxSingleFrameDrop = drop
                        prevCov = cov
                    }
                    println("VN_CHAR_AUDIT rapid_teto_minAlphaRatio=$minRatioRapid maxSingleFrameDrop=$maxSingleFrameDrop")
                    assertTrue(minRatioRapid >= 0.85f, "Быстрая смена эмоций мигает/проседает по прозрачности: minRatioRapid=$minRatioRapid")
                    assertTrue(maxSingleFrameDrop < 0.15f, "Резкий скачок альфы за один кадр при быстрой смене: drop=$maxSingleFrameDrop")

                    // 5. Also verify Rei rapid emotions on narrow screen
                    val reiSeq = listOf("d1_a2_t_rei", "d1_a2_t_rei_2", "d1_a2_t_rei_3", "d1_a2_t_rei_4")
                    node = script.getValue(reiSeq[0])
                    waitUntil(timeoutMillis = 15_000) {
                        mainClock.advanceTimeByFrame()
                        onAllNodesWithContentDescription("Адачи Рей").fetchSemanticsNodes().isNotEmpty()
                    }
                    mainClock.advanceTimeBy(450)
                    val reiBase = sampleAlphaCoverage(capture())
                    assertTrue(reiBase > 500f, "Рей должна отображаться на узком экране: $reiBase")
                    var minReiRapid = 1f
                    for (id in reiSeq.drop(1) + reiSeq) {
                        node = script.getValue(id)
                        repeat(3) {
                            mainClock.advanceTimeBy(16)
                            val r = sampleAlphaCoverage(capture()) / reiBase
                            if (r < minReiRapid) minReiRapid = r
                        }
                    }
                    repeat(20) {
                        mainClock.advanceTimeBy(16)
                        val r = sampleAlphaCoverage(capture()) / reiBase
                        if (r < minReiRapid) minReiRapid = r
                    }
                    println("VN_CHAR_AUDIT rapid_rei_minAlphaRatio=$minReiRapid reiBase=$reiBase")
                    assertTrue(minReiRapid >= 0.85f, "Быстрая смена эмоций Рей мигает/проседает: minReiRapid=$minReiRapid")
                } finally {
                    mainClock.autoAdvance = true
                }
            }
        } finally {
            env.close()
        }
    }

    @Test
    fun narrowScreenFullVisualNovelRapidAdvanceHasNoBlankFramesAndCapturesStrip() {
        val env = isolatedEnv("baka-vn-audit-screen")
        val ctx = env.ctx
        val qaDirPath = System.getenv("BAKA_VN_QA_DIR")?.takeIf { it.isNotBlank() }
        try {
            ctx.getSharedPreferences("baka_vn_state_v1", Context.MODE_PRIVATE).edit().clear().commit()
            ctx.getSharedPreferences("baka_vn_prefs", Context.MODE_PRIVATE).edit()
                .putBoolean("effects", true)
                .putBoolean("large", false)
                .commit()
            VnSaveStore.setFastText(ctx, false)

            val stripFrames = mutableListOf<Pair<String, ImageBitmap>>()
            val rapidFrames = mutableListOf<Pair<String, ImageBitmap>>()

            runDesktopComposeUiTest(width = PHONE_W, height = PHONE_H) {
                setContent {
                    CompositionLocalProvider(LocalContext provides ctx, LocalDensity provides Density(1f, 1f)) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF0E0F17))) {
                            VisualNovelScreen(
                                telemetry = VnTelemetry(
                                    timeText = "12:00",
                                    batteryText = "85%",
                                    tracksCount = 42,
                                    currentTrackTitle = "Test Track",
                                    themeTitle = "Тёмная",
                                    gachaCoins = 120,
                                    gachaFiveStarCount = 1
                                ),
                                currentTrackTitle = "Test Track",
                                isPlaying = false,
                                onTogglePlayPause = {},
                                onSkipNext = {},
                                onClose = {}
                            )
                        }
                    }
                }
                fun capture(): ImageBitmap {
                    val bmp = ImageBitmap(PHONE_W, PHONE_H)
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return bmp
                }
                fun pressKey(key: Key) {
                    val s = checkNotNull(scene)
                    s.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
                    s.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
                }

                // Wait for VN script to load on `start`
                waitUntil(timeoutMillis = 15_000) {
                    onAllNodesWithText("убрать руку с экрана.", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                waitForIdle()
                stripFrames += "1.start(empty)" to capture()

                // Advance to d1_a1_01 (Teto + Miku duet appear!)
                pressKey(Key.Spacebar)
                waitUntil(timeoutMillis = 15_000) {
                    onAllNodesWithText("вопрос к твоей подборке", substring = true).fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithContentDescription("Касане Тето").fetchSemanticsNodes().isNotEmpty() &&
                        onAllNodesWithContentDescription("Мику").fetchSemanticsNodes().isNotEmpty()
                }
                waitForIdle()
                stripFrames += "2.duet_teto" to capture()

                // Advance to d1_a1_02 (Miku speaks + emotion change)
                pressKey(Key.Spacebar)
                waitUntil(timeoutMillis = 15_000) {
                    onAllNodesWithText("убрала ноги с моей толстовки", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                waitForIdle()
                stripFrames += "3.duet_miku" to capture()

                // Advance rapidly through d1_a1_03 -> d1_a1_04 -> d1_a1_05 (Uta solo)
                mainClock.autoAdvance = false
                try {
                    val baselineLuma = sampleRegionLuma(capture(), 80, 520)
                    var minSceneLuma = baselineLuma
                    var maxLumaSwing = 0f
                    var prevLuma = baselineLuma
                    var rapidShotIndex = 0

                    // Spam Spacebar every 32ms (finishes typewriter + advances rapidly across 14 lines up to d1_a1_q_teto!)
                    repeat(28) { step ->
                        pressKey(Key.Spacebar)
                        repeat(2) { sub ->
                            mainClock.advanceTimeBy(16)
                            val frame = capture()
                            val luma = sampleRegionLuma(frame, 80, 520)
                            if (luma < minSceneLuma) minSceneLuma = luma
                            maxLumaSwing = max(maxLumaSwing, abs(luma - prevLuma))
                            prevLuma = luma
                            if (step in 0..5 && sub == 1) {
                                rapidFrames += "rapid_${++rapidShotIndex}_${step * 32 + 32}ms" to frame
                            }
                        }
                    }
                    // Let settle and capture choices
                    repeat(30) { mainClock.advanceTimeBy(16) }
                    val choicesReady = onAllNodesWithText("Кивнуть", substring = true).fetchSemanticsNodes().isNotEmpty()
                    if (choicesReady) {
                        stripFrames += "4.choices_d1" to capture()
                    }
                    println("VN_SCREEN_AUDIT opening_rapid baselineLuma=$baselineLuma minSceneLuma=$minSceneLuma maxLumaSwing=$maxLumaSwing choicesReady=$choicesReady")
                    assertTrue(minSceneLuma > baselineLuma * 0.55f, "Обнаружена тёмная вспышка/мигание при быстрой перемотке: min=$minSceneLuma base=$baselineLuma")
                    assertTrue(choicesReady, "Быстрая прокрутка должна дойти до первого выбора без зависаний")
                } finally {
                    mainClock.autoAdvance = true
                }
            }

            // Now test direct rapid-advance on Teto's 4 consecutive emotion lines with fastText=false AND effects=true
            val script = loadBundledScript(ctx)
            val eng = VisualNovelEngine(script).apply {
                startNew("d1_a2_t_teto")
            }
            VnSaveStore.save(ctx, eng.exportSave())
            VnSaveStore.setFastText(ctx, false)

            runDesktopComposeUiTest(width = PHONE_W, height = PHONE_H) {
                setContent {
                    CompositionLocalProvider(LocalContext provides ctx, LocalDensity provides Density(1f, 1f)) {
                        Box(Modifier.fillMaxSize().background(Color(0xFF0E0F17))) {
                            VisualNovelScreen(
                                telemetry = VnTelemetry(
                                    timeText = "12:05",
                                    batteryText = "84%",
                                    tracksCount = 42,
                                    currentTrackTitle = "Test Track",
                                    themeTitle = "Тёмная",
                                    gachaCoins = 120,
                                    gachaFiveStarCount = 1
                                ),
                                currentTrackTitle = "Test Track",
                                isPlaying = false,
                                onTogglePlayPause = {},
                                onSkipNext = {},
                                onClose = {}
                            )
                        }
                    }
                }
                fun capture(): ImageBitmap {
                    val bmp = ImageBitmap(PHONE_W, PHONE_H)
                    checkNotNull(scene).render(Canvas(bmp), mainClock.currentTime * 1_000_000L)
                    return bmp
                }
                fun pressKey(key: Key) {
                    val s = checkNotNull(scene)
                    s.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
                    s.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
                }

                // Restoring save opens menu first; click Continue
                waitUntil(timeoutMillis = 15_000) {
                    onAllNodesWithText("Продолжить", substring = true).fetchSemanticsNodes().isNotEmpty()
                }
                onAllNodesWithText("Продолжить", substring = true).onFirst().performClick()
                waitUntil(timeoutMillis = 15_000) {
                    onAllNodesWithContentDescription("Касане Тето").fetchSemanticsNodes().isNotEmpty()
                }
                waitForIdle()
                val frameTeto1 = capture()
                stripFrames += "5.teto_neutral" to frameTeto1

                // Measure dialogue-box height stability & character vertical stability during rapid advance across 4 Teto emotions!
                mainClock.autoAdvance = false
                try {
                    val baseLuma = sampleRegionLuma(frameTeto1, 80, 520)
                    var minLuma = baseLuma
                    var maxAdjDiff = 0f
                    var prevFrame = frameTeto1
                    repeat(8) { tapIdx ->
                        pressKey(Key.Spacebar)
                        repeat(3) { sub ->
                            mainClock.advanceTimeBy(16)
                            val cur = capture()
                            val luma = sampleRegionLuma(cur, 80, 520)
                            if (luma < minLuma) minLuma = luma
                            val adjDiff = sampleDiffRatio(prevFrame, cur, 80, 520)
                            if (adjDiff > maxAdjDiff) maxAdjDiff = adjDiff
                            if (tapIdx in 0..5 && sub == 0) {
                                rapidFrames += "teto_tap${tapIdx + 1}" to cur
                            }
                            prevFrame = cur
                        }
                    }
                    repeat(25) { mainClock.advanceTimeBy(16) }
                    stripFrames += "6.teto_after_rapid" to capture()
                    println("VN_SCREEN_AUDIT teto_rapid baseLuma=$baseLuma minLuma=$minLuma maxAdjDiff=$maxAdjDiff")
                    assertTrue(minLuma > baseLuma * 0.65f, "Сцена потемнела/мигнула при быстрой смене эмоций Тето: min=$minLuma base=$baseLuma")
                } finally {
                    mainClock.autoAdvance = true
                }
            }

            if (qaDirPath != null) {
                val outDir = File(qaDirPath)
                saveStrip(stripFrames, File(outDir, "vn_narrow_360x800_emotions_strip.png"))
                saveStrip(rapidFrames, File(outDir, "vn_narrow_360x800_rapid_advance_strip.png"))
                println("VN_QA_STRIPS_SAVED=$outDir")
            }
        } finally {
            env.close()
        }
    }
}
