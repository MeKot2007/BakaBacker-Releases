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
    fun sevenEndingsReachableFromTheDoor() {
        val nodes = loadBundledNodes()
        val reached = mutableSetOf<String>()
        for (route in listOf("miku", "teto", "rei", "uta", "none", "neru", "early")) {
            val name = if (route == "early") "neru" else route
            val game = VisualNovelEngine(nodes)
            game.startNew()
            var steps = 0
            while (game.currentNode()?.day != "ending" && steps++ < 1600) {
                val choices = game.visibleChoices()
                if (choices.isEmpty()) {
                    assertTrue(game.advanceLinear(), "Stuck at ${game.currentId}")
                    continue
                }
                val choice = choices.maxBy { c ->
                    when {
                        game.currentId == "d4_neru_offer_q" ->
                            if (c.target.startsWith("d4_early_") == (route == "early")) 100 else -100
                        c.target == "d3_lock_${name}_confirm" -> 100
                        c.target == "d3_route_lock_more" -> 70
                        name == "none" && c.target == "d4_none_anom_no" -> 90
                        name == "none" && "neru +=" in c.effects -> -60
                        c.effects.contains("locked_route =") -> 60
                        c.effects.contains("rei_evidence_complete") && name == "rei" -> 50
                        c.effects.contains("$name +=") -> 40
                        c.effects.contains("$name -=") -> -40
                        c.target.contains(name) || c.effects.contains(name) -> 20
                        name in listOf("miku", "teto") && "couch" in c.target -> 15
                        name == "none" && "neru" in c.target -> -10
                        else -> 0
                    }
                }
                game.choose(choice)
            }
            assertEquals("ending", game.currentNode()?.day, "Route $route at ${game.currentId}")
            println("$route → ${game.currentId} in $steps steps")
            reached.add(assertNotNull(game.currentId))
        }
        assertEquals(VnCatalog.ENDINGS.map { it.id }.toSet(), reached)
    }

    @Test
    fun routeCheckpointsSurviveReloadAndRollBackOnlyTheCurrentTimeline() {
        val nodes = loadBundledNodes()
        val game = VisualNovelEngine(nodes)
        game.startNew()
        game.vars["locked_route"] = "rei"
        game.vars["rei"] = 7
        game.flags.add("rei_evidence_complete")
        game.enter("d5_start")
        game.advanceLinear()
        assertEquals("d5_rei_01", game.currentId)
        game.vars["rei"] = 0
        game.flags.clear()
        val restored = VisualNovelEngine(nodes)
        val json = VnSaveStore.serializeSave(game.exportSave())
        restored.restoreSave(assertNotNull(VnSaveStore.deserializeSave(json)))
        restored.startDay("5")
        assertEquals(7, restored.vars["rei"])
        assertTrue(restored.advanceLinear())
        assertEquals("d5_rei_01", restored.currentId)
        assertTrue(restored.goBack())
        assertEquals("d5_start", restored.backlog.last().nodeId)
        restored.startDay("1")
        assertFalse(restored.canStartDay("d5_start"))
        restored.startDay("5")
        assertEquals("start", restored.currentId)
        val legacy = org.json.JSONObject(json).apply { remove("dayStarts") }
        val old = assertNotNull(VnSaveStore.deserializeSave(legacy.toString()))
        assertTrue(restored.restoreSave(old))
        assertEquals(game.currentId, restored.currentId)
        assertFalse(restored.canStartDay("d5_start"))
    }

    @Test
    fun signalDependsOnBothAnswersAndUndoRestoresTheChoice() {
        val nodes = loadBundledNodes()
        for (uta in listOf(false, true)) for (rei in listOf(false, true)) {
            val game = VisualNovelEngine(nodes)
            game.startNew("d5_nb_25")
            fun answer(yes: Boolean) {
                game.choose(game.visibleChoices().single { it.target.endsWith(if (yes) "_yes" else "_no") })
            }
            fun walk(id: String) {
                repeat(80) {
                    if (game.currentId == id) return
                    assertTrue(game.advanceLinear(), "Unexpected stop at ${game.currentId}")
                }
                error("Did not reach $id")
            }
            answer(uta)
            walk("d5_nb_32")
            answer(rei)
            walk("d5_nb_40")
            val signal = game.visibleChoices().singleOrNull { it.target == "d5_signal_1" }
            assertEquals(uta && rei, signal != null)
            if (signal == null) continue
            game.choose(signal)
            walk("end_default")
            assertTrue(game.previousChoice())
            assertEquals("d5_nb_40", game.currentId)
            assertFalse("signal_sent" in game.flags)
            assertTrue("end_default" in game.unlockedEndings)
            assertTrue(game.backlog.none { it.nodeId.startsWith("d5_signal") })
            answer(false)
            assertEquals("d5_nb_41_no", game.currentId)
        }
    }

    @Test
    fun allLinksAndSceneResourcesResolveWithEmptyLibrary() {
        val nodes = loadBundledNodes()
        val game = VisualNovelEngine(nodes, VnTelemetry.defaults().copy(tracksCount = 0, batteryText = "—"))
        for (node in nodes.values) {
            for (id in node.choices.map { it.target } + node.next) {
                assertTrue(id.isBlank() || id in nodes, "${node.id} → $id")
            }
            val text = game.formatText(node.text)
            assertFalse('{' in text || "«тишина»" in text || "заряд —" in text, node.id)
        }
        for (ending in VnCatalog.ENDINGS) {
            assertTrue(nodes.getValue(ending.id).text.contains(ending.title, ignoreCase = true), ending.id)
        }
        for (scene in VnScene.entries) {
            assertTrue(nodes.values.any { VnScene.forNode(it) == scene }, scene.name)
            Resources.instance.openRawResource(scene.image).use { assertTrue(it.read() >= 0) }
        }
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

    @Test
    fun auditFixesWorkForDay2CallbackDay5BranchDuetAndScenes() {
        val nodes = loadBundledNodes()

        // 1. d2_a1_eve_branch must honor Day 1 evening choice even if neru_drink was set during daytime
        val cb = VisualNovelEngine(nodes)
        cb.startNew()
        cb.flags.add("neru_drink")
        cb.flags.add("d1_eve_uta")
        cb.enter("d2_a1_eve_branch")
        assertEquals("d2_a1_cb_uta_early", cb.currentId)

        // 2. d5_branch[3] must not override reported Neru into end_neru_d5 when locked_route == "none"
        val def = VisualNovelEngine(nodes)
        def.startNew()
        def.vars["locked_route"] = "none"
        def.vars["neru"] = 3
        def.flags.add("d4_none_reported_neru")
        def.enter("d5_branch")
        assertEquals("d5_def_01", def.currentId)

        // 3. d5_nb_32.choices[0] must not add neru += 1
        val nb = VisualNovelEngine(nodes)
        nb.startNew("d5_nb_32")
        val neruBefore = nb.vars["neru"]
        nb.choose(nb.visibleChoices().first())
        assertEquals(neruBefore, nb.vars["neru"])

        // 4. Scene bindings for Phone, Sparks, Broken
        assertEquals(VnScene.Terminal, VnScene.forNode(nodes.getValue("d5_nb_41_yes")))
        assertEquals(VnScene.Sparks, VnScene.forNode(nodes.getValue("d5_rei_54")))
        assertEquals(VnScene.Broken, VnScene.forNode(nodes.getValue("d4_early_32")))
        assertEquals(VnScene.Broken, VnScene.forNode(nodes.getValue("d5_nb_60")))
        assertEquals(VnScene.Broken, VnScene.forNode(nodes.getValue("d5_nb_61")))
        assertEquals(VnScene.Broken, VnScene.forNode(nodes.getValue("d5_n0_50")))
        assertEquals(VnScene.Broken, VnScene.forNode(nodes.getValue("d5_n0_62")))

        // 5. Duet poses include d1_a1_15 and exclude solo evening scenes
        assertEquals(2, poses(nodes.getValue("d1_a1_15"), VnScene.Morning).size)
        assertEquals(1, poses(nodes.getValue("d3_eve_teto_13"), VnScene.Evening).size)
        assertEquals(1, poses(nodes.getValue("d2_a5_miku_close"), VnScene.Night).size)
    }
}
