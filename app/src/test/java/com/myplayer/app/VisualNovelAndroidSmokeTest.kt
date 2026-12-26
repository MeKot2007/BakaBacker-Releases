package com.myplayer.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Android JVM smoke-тест визуальной новеллы (запускается в :app:testDebugUnitTest без эмулятора):
 * проверяет парсинг реального baka_backer_vn_alpha.json, все 7 концовок, сохранения/откат,
 * маппинг спрайтов и наличие всех 58 PNG-ресурсов новеллы на диске.
 */
class VisualNovelAndroidSmokeTest {

    private fun findSharedResDir(): File {
        val candidates = listOf(
            File("shared/src/androidMain/res"),
            File("../shared/src/androidMain/res"),
            File("../../shared/src/androidMain/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate shared/src/androidMain/res from ${File(".").absolutePath}")
    }

    private fun loadBundledNodes(): Map<String, VnNode> {
        val json = File(findSharedResDir(), "raw/baka_backer_vn_alpha.json")
        assertTrue("Missing bundled script: ${json.absolutePath}", json.isFile)
        return VnScriptParser.parse(json.readText(Charsets.UTF_8))
    }

    private fun walkToEnding(nodes: Map<String, VnNode>, route: String): String {
        val engine = VisualNovelEngine(nodes)
        engine.startNew("start")
        var guard = 0
        while (guard++ < 4000) {
            val node = engine.currentNode() ?: error("Broken node ${engine.currentId}")
            if (node.day == "ending") return node.id
            val choices = engine.visibleChoices(node)
            if (choices.isEmpty()) {
                assertTrue("Dead end at ${node.id} on route $route", engine.advanceLinear())
            } else {
                val picked = pickChoiceForRoute(choices, route)
                engine.choose(picked)
            }
        }
        error("Route $route did not finish within 4000 steps (at ${engine.currentId})")
    }

    private fun pickChoiceForRoute(choices: List<VnChoice>, route: String): VnChoice {
        val targetKeywords = when (route) {
            "miku" -> listOf("miku", "мику")
            "teto" -> listOf("teto", "тето")
            "rei" -> listOf("rei", "рей")
            "uta" -> listOf("uta", "ута", "уте")
            "neru" -> listOf("neru", "неру")
            else -> listOf("default", "common", "общ")
        }
        choices.firstOrNull { c ->
            targetKeywords.any { kw ->
                c.target.contains(kw, ignoreCase = true) ||
                    c.effects.contains(kw, ignoreCase = true) ||
                    c.text.contains(kw, ignoreCase = true)
            }
        }?.let { return it }
        return choices.first()
    }

    @Test
    fun bundledScriptAllSpriteMappingsAndPngDrawablesExistOnDisk() {
        val resDir = findSharedResDir()
        val drawableDir = File(resDir, "drawable-nodpi")
        assertTrue("Missing drawable-nodpi dir: ${drawableDir.absolutePath}", drawableDir.isDirectory)

        val nodes = loadBundledNodes()
        assertTrue("Expected >= 3000 VN nodes, got ${nodes.size}", nodes.size >= 3000)

        val referencedSprites = nodes.values.map { it.sprite.trim() }.filter { it.isNotEmpty() }.toSet()
        assertTrue("Expected >= 30 unique sprites, got ${referencedSprites.size}", referencedSprites.size >= 30)

        for (sprite in referencedSprites) {
            val resId = VnSpriteMapper.resolveDrawableRes(sprite)
            assertNotNull("VnSpriteMapper failed for sprite '$sprite'", resId)
        }

        val expectedSceneFiles = listOf(
            "vn_scene_morning.png", "vn_scene_day.png", "vn_scene_evening.png", "vn_scene_night.png",
            "vn_scene_window.png", "vn_scene_corner.png", "vn_scene_terminal.png", "vn_scene_gacha.png",
            "vn_scene_phone.png", "vn_scene_mixer.png", "vn_scene_sparks.png", "vn_scene_broken.png",
            "vn_scene_fire.png"
        )
        for (name in expectedSceneFiles) {
            val f = File(drawableDir, name)
            assertTrue("Missing scene backdrop PNG on disk: $name", f.isFile && f.length() > 1024)
        }

        val vnDrawables = drawableDir.listFiles { f -> f.isFile && f.name.startsWith("vn_") && f.name.endsWith(".png") }.orEmpty()
        assertEquals("Expected 58 vn_*.png drawables (45 sprites + 13 scenes)", 58, vnDrawables.size)
        for (f in vnDrawables) {
            assertTrue("Empty VN drawable ${f.name}", f.length() > 128)
        }
    }

    @Test
    fun androidJvmEngineSaveLoadRollbackAndEndingsWork() {
        val nodes = loadBundledNodes()
        val engine = VisualNovelEngine(nodes)
        engine.startNew("start")
        assertEquals("start", engine.currentId)

        assertTrue(engine.advanceLinear())
        assertEquals("d1_a1_01", engine.currentId)
        assertTrue(engine.advanceLinear())
        assertEquals("d1_a1_02", engine.currentId)

        val save = engine.exportSave()
        val restored = VisualNovelEngine(nodes)
        assertTrue(restored.restoreSave(save))
        assertEquals("d1_a1_02", restored.currentId)
        assertTrue(restored.canGoBack())
        assertTrue(restored.goBack())
        assertEquals("d1_a1_01", restored.currentId)

        // All 7 endings exist in script and match catalog
        assertEquals(7, VnCatalog.ENDINGS.size)
        for (ending in VnCatalog.ENDINGS) {
            val endNode = nodes[ending.id]
            assertNotNull("Missing ending node ${ending.id}", endNode)
            assertEquals("ending", endNode?.day)
        }

        // Verify a full playthrough reaches a valid ending on Android JVM
        val endId = walkToEnding(nodes, "miku")
        assertTrue("Unexpected ending '$endId'", VnCatalog.ENDINGS.any { it.id == endId })
    }
}
