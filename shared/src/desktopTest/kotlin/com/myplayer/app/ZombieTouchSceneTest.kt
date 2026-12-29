package com.myplayer.app

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.scene.ComposeScenePointer
import java.io.File
import kotlin.test.*

@OptIn(ExperimentalComposeUiApi::class)
class ZombieTouchSceneTest {
    private val palette = buildZombiePalette(GameTheme.CLASSIC, AppTheme.entries.first(), false, AppTheme.entries.first(), false)
    private fun capture(scene: ImageComposeScene, name: String) {
        val dir = File("build/reports/arena").apply { mkdirs() }
        scene.render().use { image ->
            image.encodeToData()!!.use { File(dir, name + ".png").writeBytes(it.bytes) }
        }
    }

    @Test fun diagonalMoveAndRightDash() {
        for (width in listOf(640,800)) for (cls in ZombieClass.entries) for (party in listOf(1,2)) {
            val engine = ZombieShooterEngine()
            engine.configureMatch(ZombieLocation.VACCINE_SUBWAY, ZombieDifficulty.NORMAL, 37,
                ZombieLoadout(selectedClass = cls), "Alpha", "host", List(party-1) {
                    ZombieShooterEngine.RemotePlayerInit("guest","Bravo",ZombieLoadout())
                })
            engine.setViewportSize(width.toFloat(),360f,true)
            engine.zombies.clear()
            engine.localPlayer.angle = 0f
            engine.spawnDebugZombie(ZombieKind.SHAMBLER,engine.playerX + 140f,engine.playerY)
            var dashes = 0
            var fires = 0
            val scene = ImageComposeScene(width,360)
            try {
                scene.setContent {
                    Box(Modifier.fillMaxSize()) {
                        ZombieArenaCanvas(engine, { 0 }, palette, Modifier.fillMaxSize())
                        ZombieMobileLandscapeHud(engine,100,100,0,0,1,1,0,0,0,0,0f,1f,1f,1f,0,0,
                            autoAimEnabled=false, controlsActive=true, bossHud=null, squadMates=emptyList(),
                            bannerText=null, coopStatusBanner=null, interactTarget=null, hudAlpha=1f,
                            weaponHudNonce=0, frameTickProvider={0}, palette=palette,
                            onMoveStick={x,y,_ -> engine.moveInputX=x; engine.moveInputY=y},
                            onAimStick={_,_,_,active -> if(active) fires++}, onCycleWeapon={}, onSelectSlot={},
                            onTriggerReload={},onTriggerDash={ if(engine.triggerDash()) dashes++ },
                            onTriggerSkillQ={},onTriggerSkillEQuick={},onTriggerSkillEAimed={_,_->},
                            onThrowPreviewChange={_,_,_->},onTriggerInteract={},onToggleAutoAim={},onTogglePauseOrMenu={})
                    }
                }
                if (party == 1) capture(scene, "mobile-" + width + "-" + cls.title)
                val stick = if (width == 640) 118f else 124f
                val move = ComposeScenePointer(PointerId(1),Offset(10+stick/2+24,352-stick/2-24),true,PointerType.Touch)
                val point = Offset(width-10-stick-72+stick*.32f+25,352-stick-72+41)
                fun dash(down: Boolean) = ComposeScenePointer(PointerId(2),point,down,PointerType.Touch)
                scene.sendPointerEvent(PointerEventType.Press,listOf(move))
                scene.sendPointerEvent(PointerEventType.Press,listOf(move,dash(true)))
                scene.sendPointerEvent(PointerEventType.Release,listOf(move,dash(false)))
                assertEquals(1,dashes)
                assertEquals(0,fires)
                assertTrue(engine.moveInputX > .1f && engine.moveInputY < -.1f)
                repeat(16) { engine.step(1f/60) }
                val prev = engine.playerX
                engine.step(1f/60)
                assertTrue(engine.playerX > prev)
            } finally { scene.close() }
        }
    }

    @Test fun renderLightWithOneAndFourPlayers() {
        for (party in listOf(1,4)) {
            val engine = ZombieShooterEngine()
            engine.configureMatch(ZombieLocation.VACCINE_SUBWAY, ZombieDifficulty.NORMAL, 37,
                ZombieLoadout(), "Alpha", "host", List(party-1) {
                    ZombieShooterEngine.RemotePlayerInit("guest"+it,"Bravo"+it,ZombieLoadout())
                })
            engine.setViewportSize(800f,450f)
            engine.zombies.clear()
            engine.spawnDebugZombie(ZombieKind.SHAMBLER,engine.playerX + 140f,engine.playerY)
            val scene = ImageComposeScene(800,450)
            try {
                var tick by mutableIntStateOf(0)
                scene.setContent { ZombieArenaCanvas(engine,{ tick },palette,Modifier.fillMaxSize()) }
                val samples = LongArray(30)
                repeat(40) { n ->
                    for (player in engine.players) player.angle = .13f*n + player.index*1.57f
                    val start = System.nanoTime()
                    tick++
                    scene.render(n*16_666_667L).close()
                    if (n >= 10) samples[n-10] = System.nanoTime() - start
                    if (n == 0 || n == 24) capture(scene, "beam-" + party + "-" + n)
                }
                samples.sort()
                println("Lights=" + party + " median ms=" + samples[15]/1e6 + " p95=" + samples[28]/1e6)
            } finally { scene.close() }
        }
    }

    @Test fun arsenalAndAcidFrames() {
        val rifle = ZombieWeaponDef.VALKYRIE_CARBINE
        val profile = ZombiePlayerProfile(credits=2500, materials=80,
            unlockedWeapons=ZombieWeaponDef.entries.toSet(), weaponTiers=mapOf(rifle to ZombieItemTier.RED),
            equippedWeapons=listOf(rifle,ZombieWeaponDef.SPECTRE_DMR,null),
            unlockedArmors=ZombieArmorDef.entries.toSet(), equippedArmor=mapOf(ZombieArmorSlot.VEST to ZombieArmorDef.TITAN_PLATE),
            cases=listOf(ZombieLootCase("field", ZombieCaseTier.FIELD, null, 1)))
        for (tab in 0..2) for (width in listOf(640,1100)) {
            val scene = ImageComposeScene(width,if(width==640) 252 else 575)
            try {
                scene.setContent { ZombieArsenalTab(profile,palette,width>640,{},initialSubTab=tab) }
                scene.render(0).close()
                scene.render(500_000_000L).close()
                capture(scene, "arsenal-"+tab+"-"+width)
            } finally { scene.close() }
        }
        val e = ZombieShooterEngine()
        e.startNewRun(location=ZombieLocation.ONSLAUGHT_HELIPAD,seed=8)
        e.spawnAcidPool(e.playerX+110f,e.playerY,82f,4f,10f)
        val scene = ImageComposeScene(640,360)
        try {
            var tick by mutableIntStateOf(0)
            scene.setContent { ZombieArenaCanvas(e,{ tick },palette,Modifier.fillMaxSize()) }
            for (age in listOf(.08f,.18f,.38f,1f,3.55f,3.85f)) {
                e.hazardPools.single().life=4f-age
                tick++
                capture(scene,"acid-"+tick)
            }
        } finally { scene.close() }
    }

    @Test fun casePickupNotice() {
        val engine = ZombieShooterEngine()
        engine.startNewRun(seed = 2026)
        engine.recordBossCaseDrop("notice", ZombieCaseTier.FIELD, ZombieBossType.SCAVENGER_BRUTE,
            1, engine.playerX + 30f, engine.playerY, false)
        val scene = ImageComposeScene(640, 360)
        try {
            var tick by mutableIntStateOf(0)
            scene.setContent { ZombieArenaCanvas(engine, {tick}, palette, Modifier.fillMaxSize()) }
            repeat(10) { engine.step(.02f) }
            tick++
            capture(scene, "case-claimed")
        } finally { scene.close() }
    }

    @Test fun captureDeathSequence() {
        val engine = ZombieShooterEngine()
        engine.startNewRun(location=ZombieLocation.ONSLAUGHT_HELIPAD,seed=2026)
        engine.autoAimEnabled=false
        engine.zombies.clear()
        engine.localPlayer.apply {
            x=640f; y=430f; emergencyReviveAvailable=false; shield=0; hp=1; invulnTimer=0f
        }
        engine.spawnDebugZombie(ZombieKind.SHAMBLER,678f,430f,hpOverride=400f).meleeCooldown=0f
        engine.spawnDebugZombie(ZombieKind.RUNNER,610f,360f,hpOverride=400f)
        repeat(90) { if(engine.status != ZombieGameStatus.GAME_OVER) engine.step(1f/60) }
        val finale=ZombieDeathFinalePlayer(assertNotNull(engine.lastDeathFinaleSnapshot),engine.mapLayout.obstacles)
        val scene=ImageComposeScene(800,450)
        try {
            var tick by mutableIntStateOf(0)
            scene.setContent { ZombieArenaCanvas(engine,{tick},palette,Modifier.fillMaxSize(),finale) }
            for (time in listOf(0f,finale.firstTear,finale.firstTear+1f,finale.durationSec-1.6f,finale.durationSec-.55f)) {
                finale.seekTo(time)
                tick++
                capture(scene,"finale-"+tick)
            }
        } finally { scene.close() }
    }
}
