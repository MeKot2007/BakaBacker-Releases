package com.myplayer.app

import android.content.res.Resources
import com.myplayer.app.shared.R
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class VisualNovelEngineTest {

    private fun loadBundledNodes(): Map<String, VnNode> {
        val jsonText = Resources.instance
            .openRawResource(R.raw.baka_backer_vn_alpha)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return VnScriptParser.parse(jsonText)
    }

    @Test
    fun conditionEvaluatorHandlesPrecedenceAndFlags() {
        val vars: Map<String, Any> = mapOf(
            "miku" to -2,
            "miku_talks" to 2,
            "locked_route" to "none",
            "free_left" to 1
        )
        val flags = setOf("d1_met_rei", "asked_teto")

        assertTrue(VnConditionEvaluator.evaluate("", vars, flags))
        assertTrue(VnConditionEvaluator.evaluate("miku <= -2 && miku_talks >= 2", vars, flags))
        assertTrue(VnConditionEvaluator.evaluate("locked_route == \"NONE\" and flag:d1_met_rei", vars, flags))
        assertFalse(VnConditionEvaluator.evaluate("locked_route != \"none\" || !flag:d1_met_rei", vars, flags))
        assertTrue(VnConditionEvaluator.evaluate("(miku > 5 or miku_talks == 2) and not flag:missing_flag", vars, flags))
        assertTrue(VnConditionEvaluator.evaluate("free_left > 0 && (flag:missing || flag:asked_teto)", vars, flags))
    }

    @Test
    fun effectEngineIsTypeSafeAndUpdatesFlags() {
        val vars: MutableMap<String, Any> = linkedMapOf(
            "miku" to -2,
            "locked_route" to "none",
            "free_left" to 2
        )
        val flags: MutableSet<String> = linkedSetOf("old_flag")

        VnEffectEngine.apply(
            "miku += 3, free_left -= 1; locked_route = \"miku\"; locked_route += 5; flag:new_flag; -flag:old_flag",
            vars,
            flags
        )

        assertEquals(1, vars["miku"])
        assertEquals(1, vars["free_left"])
        assertEquals("miku", vars["locked_route"])
        assertTrue("new_flag" in flags)
        assertFalse("old_flag" in flags)
    }

    @Test
    fun bundledScriptLoadsAllDaysEndingsAndSprites() {
        val nodes = loadBundledNodes()
        assertTrue(nodes.size >= 3000, "Expected full 5-day script (>=3000 nodes), got ${nodes.size}")
        for ((_, startId) in VnCatalog.DAY_START_NODES) {
            assertTrue(nodes.containsKey(startId), "Missing day start node: $startId")
        }
        for (ending in VnCatalog.ENDINGS) {
            assertTrue(nodes.containsKey(ending.id), "Missing ending node: ${ending.id}")
        }

        // Every referenced sprite in the script resolves to an existing drawable resource
        val referencedSprites = nodes.values.map { it.sprite }.filter { it.isNotBlank() }.toSet()
        assertTrue(referencedSprites.size >= 30, "Expected rich sprite coverage")
        for (sprite in referencedSprites) {
            val resId = VnSpriteMapper.resolveDrawableRes(sprite)
            assertNotNull(resId, "Unmapped sprite in script: $sprite")
            assertNotNull(
                Resources.instance.openRawResource(resId).use { it.read() },
                "Drawable resource $sprite failed to open"
            )
        }
    }

    @Test
    fun telemetrySubstitutionSaveRoundtripAndPlaythroughWork() {
        val nodes = loadBundledNodes()
        val telemetry = VnTelemetry(
            timeText = "23:15",
            batteryText = "64%",
            tracksCount = 412,
            currentTrackTitle = "Rolling Girl",
            themeTitle = "Hatsune Miku",
            gachaCoins = 950,
            gachaFiveStarCount = 4
        )
        val engine = VisualNovelEngine(nodes, telemetry)
        engine.startNew("start")

        assertEquals(
            "23:15 | 64% | 412 | Rolling Girl | Hatsune Miku | 950 | 4",
            engine.formatText("{time} | {battery} | {tracks} | {current_track} | {theme} | {gacha_coins} | {gacha_5star}")
        )

        // Advance several steps, test undo and save/restore roundtrip
        var steps = 0
        while (steps < 12) {
            val ch = engine.visibleChoices()
            if (ch.isNotEmpty()) {
                engine.choose(ch.first())
            } else if (!engine.advanceLinear()) {
                break
            }
            steps++
        }
        assertTrue(steps >= 5)
        assertTrue(engine.canGoBack())

        val snapshotBeforeBack = engine.currentId
        assertTrue(engine.goBack())
        assertTrue(engine.currentId != snapshotBeforeBack)

        val serialized = VnSaveStore.serializeSave(engine.exportSave())
        val restored = VnSaveStore.deserializeSave(serialized)
        assertNotNull(restored)

        val engine2 = VisualNovelEngine(nodes, telemetry)
        assertTrue(engine2.restoreSave(restored))
        assertEquals(engine.currentId, engine2.currentId)
        assertEquals(engine.flags, engine2.flags)

        // Play all the way to an ending
        var guard = 0
        while (guard < 2000) {
            val cur = engine2.currentNode()
            assertNotNull(cur, "Engine landed on missing node: ${engine2.currentId}")
            if (cur.day == "ending") break
            val visible = engine2.visibleChoices(cur)
            if (visible.isNotEmpty()) {
                engine2.choose(visible.first())
            } else {
                assertTrue(engine2.advanceLinear(), "Dead end at ${cur.id}")
            }
            guard++
        }
        val finalNode = engine2.currentNode()
        assertNotNull(finalNode)
        assertEquals("ending", finalNode.day, "Did not reach ending within 2000 steps (stuck at ${finalNode.id})")
        assertTrue(finalNode.id in engine2.unlockedEndings)
    }
}
