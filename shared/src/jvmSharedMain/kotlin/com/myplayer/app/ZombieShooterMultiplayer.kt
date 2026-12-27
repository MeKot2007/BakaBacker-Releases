package com.myplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

// ==================== Сетевые модели лобби и снимков ====================

data class ZombieLobbyHello(
    val peerId: String,
    val name: String,
    val cls: ZombieClass,
    val level: Int,
    val weaponId: String = "",
    val ready: Boolean = false,
    val weapon2Id: String = "",
    val weapon3Id: String = "",
    val needsStarter: Boolean = weaponId.isBlank() && weapon2Id.isBlank() && weapon3Id.isBlank(),
    val armorIds: List<String> = emptyList()
)

data class ZombieLobbyPeer(
    val peerId: String,
    val name: String,
    val cls: ZombieClass,
    val level: Int,
    val weapon: ZombieWeaponDef? = null,
    val ready: Boolean = false,
    val isHost: Boolean = false,
    val weapon2: ZombieWeaponDef? = null,
    val weapon3: ZombieWeaponDef? = null,
    val needsStarter: Boolean = weapon == null && weapon2 == null && weapon3 == null,
    val armors: List<ZombieArmorDef> = emptyList()
)

data class ZombieLobbyState(
    val location: ZombieLocation,
    val difficulty: ZombieDifficulty,
    val started: Boolean,
    val players: List<ZombieLobbyPeer>
)

data class ZombieMatchStart(
    val seed: Long,
    val location: ZombieLocation,
    val difficulty: ZombieDifficulty
)

data class ZombieClientInput(
    val seq: Int,
    val x: Float,
    val y: Float,
    val angle: Float,
    val moveMag: Float,
    val slot: Int,
    val fire: Boolean,
    val reload: Boolean,
    val dash: Boolean,
    val skillQ: Boolean,
    val skillE: Boolean,
    val interact: Boolean,
    val aimDist: Float = 0f,
    val skillAngle: Float? = null
)

data class ZombieNetPlayerSnap(
    val peerId: String,
    val x: Float,
    val y: Float,
    val angle: Float,
    val hp: Int,
    val maxHp: Int,
    val shield: Int,
    val downed: Boolean,
    val bleedoutTimer: Float,
    val reviveProgress: Float,
    val slot: Int,
    val reloading: Boolean,
    val alive: Boolean,
    val kills: Int,
    val creditsEarned: Int,
    val cls: ZombieClass,
    val magAmmo: Int = 0,
    val reserveAmmo: Int = 0,
    val xpEarned: Int = 0,
    val skillQCd: Float = 0f,
    val skillECd: Float = 0f,
    val dashCd: Float = 0f,
    val apTimer: Float = 0f,
    val punchTimer: Float = 0f
)

data class ZombieNetZombieSnap(
    val id: Int,
    val kind: ZombieKind,
    val x: Float,
    val y: Float,
    val angle: Float,
    val hp: Float,
    val maxHp: Float,
    val bossType: ZombieBossType? = null,
    val eliteMod: ZombieEliteMod = ZombieEliteMod.NONE,
    val attackPhase: ZombieAttackPhase = ZombieAttackPhase.IDLE,
    val attackKind: ZombieAttackKind = ZombieAttackKind.NONE,
    val attackCycleId: Int = 0,
    val attackSide: Int = 0,
    val attackTimer: Float = 0f,
    val limbFlags: Int = 0
)

data class ZombieNetPickupSnap(
    val id: Int,
    val kind: ZombiePickupKind,
    val x: Float,
    val y: Float
)

data class ZombieNetTurretSnap(
    val x: Float,
    val y: Float,
    val angle: Float,
    val life: Float,
    val maxLife: Float
)

data class ZombieNetFieldSnap(
    val kind: ZombieShooterEngine.ActiveFieldKind,
    val x: Float,
    val y: Float,
    val radius: Float,
    val life: Float,
    val maxLife: Float
)

data class ZombieNetBarrelSnap(
    val id: Int,
    val intact: Boolean,
    val hp: Float
)

data class ZombieNetHazardSnap(
    val kind: ZombieShooterEngine.HazardPoolKind,
    val x: Float,
    val y: Float,
    val radius: Float,
    val life: Float,
    val maxLife: Float
)

data class ZombieNetEvent(
    val kind: String,
    val x: Float = 0f,
    val y: Float = 0f,
    val arg: Int = 0,
    val text: String = ""
)

data class ZombieNetBulletSnap(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val radius: Float,
    val colorArgb: Int,
    val isArmorPiercing: Boolean = false
)

data class ZombieNetEnemyProjSnap(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val radius: Float,
    val leavesAcid: Boolean,
    val colorArgb: Int
)

data class ZombieHostSnapshot(
    val t: Float,
    val wave: Int,
    val waveBreak: Float,
    val status: ZombieGameStatus,
    val score: Int,
    val players: List<ZombieNetPlayerSnap>,
    val zombies: List<ZombieNetZombieSnap>,
    val pickups: List<ZombieNetPickupSnap>,
    val turrets: List<ZombieNetTurretSnap>,
    val fields: List<ZombieNetFieldSnap>,
    val barrels: List<ZombieNetBarrelSnap>,
    val hazards: List<ZombieNetHazardSnap>,
    val events: List<ZombieNetEvent>,
    val grenades: List<ZombieShooterEngine.FragGrenade> = emptyList(),
    val bullets: List<ZombieNetBulletSnap> = emptyList(),
    val enemyProjectiles: List<ZombieNetEnemyProjSnap> = emptyList()
)

data class ZombiePlayerMatchStat(
    val peerId: String,
    val name: String,
    val cls: ZombieClass,
    val kills: Int,
    val crits: Int,
    val creditsEarned: Int,
    val xpEarned: Int
)

data class ZombieMatchEnd(
    val win: Boolean,
    val wave: Int,
    val score: Int,
    val stats: List<ZombiePlayerMatchStat>
)

enum class ZombieCoopPhase {
    DISCONNECTED,
    CONNECTING,
    BROWSING,
    IN_LOBBY,
    IN_MATCH,
    HOST_LEFT,
    CONNECTION_LOST
}

// ==================== Компактный JSON-кодек протокола ====================

object ZombieWireCodec {
    private const val MAX_ZOMBIES_PER_SNAP = 60
    private const val MAX_EVENTS_PER_SNAP = 64
    private const val MAX_BULLETS_PER_SNAP = 24
    private const val MAX_ENEMY_PROJ_PER_SNAP = 16

    private fun sanitizeFinite(v: Float, fallback: Float = 0f): Float = if (v.isFinite()) v else fallback
    private fun r2(v: Float): Double = ((sanitizeFinite(v) * 100f).roundToInt() / 100.0)
    private fun r1(v: Float): Double = ((sanitizeFinite(v) * 10f).roundToInt() / 10.0)

    private fun optFiniteFloat(obj: JSONObject, key: String, default: Float = 0f): Float {
        val d = obj.optDouble(key, default.toDouble())
        return if (d.isFinite()) d.toFloat() else default
    }

    private fun optFiniteFloat(arr: JSONArray, index: Int, default: Float = 0f): Float {
        val d = arr.optDouble(index, default.toDouble())
        return if (d.isFinite()) d.toFloat() else default
    }

    fun decodePacketKind(raw: String): String? =
        runCatching { JSONObject(raw).optString("k").takeIf { it.isNotEmpty() } }.getOrNull()

    fun encodeHello(msg: ZombieLobbyHello): String = JSONObject()
        .put("k", "L_HELLO")
        .put("p", msg.peerId)
        .put("name", msg.name.take(20))
        .put("cls", msg.cls.name)
        .put("lvl", msg.level.coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL))
        .put("wpn", msg.weaponId)
        .put("ready", msg.ready)
        .apply {
            if (msg.weapon2Id.isNotBlank()) put("wpn2", msg.weapon2Id)
            put("starter", msg.needsStarter)
            if (msg.weapon3Id.isNotBlank()) put("wpn3", msg.weapon3Id)
            if (msg.armorIds.isNotEmpty()) put("arm", msg.armorIds.joinToString(","))
        }
        .toString()

    fun decodeHello(raw: String): ZombieLobbyHello? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "L_HELLO") return null
        val armStr = obj.optString("arm", "")
        val armIds = if (armStr.isBlank()) emptyList() else armStr.split(",").mapNotNull { s -> s.trim().takeIf { it.isNotEmpty() } }
        ZombieLobbyHello(
            peerId = obj.optString("p"),
            name = obj.optString("name", "Игрок").take(20).ifEmpty { "Игрок" },
            cls = ZombieClass.fromName(obj.optString("cls")),
            level = obj.optInt("lvl", 1).coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL),
            weaponId = obj.optString("wpn", ""),
            ready = obj.optBoolean("ready", false),
            weapon2Id = obj.optString("wpn2", ""),
            needsStarter = obj.optBoolean("starter", !obj.has("wpn") && !obj.has("wpn2") && !obj.has("wpn3")),
            weapon3Id = obj.optString("wpn3", ""),
            armorIds = armIds
        )
    }.getOrNull()

    fun encodeLobbyState(msg: ZombieLobbyState): String = JSONObject().apply {
        put("k", "L_STATE")
        put("map", msg.location.name)
        put("diff", msg.difficulty.name)
        put("started", msg.started)
        put("players", JSONArray().apply {
            msg.players.forEach { p ->
                put(
                    JSONObject()
                        .put("p", p.peerId)
                        .put("name", p.name.take(20))
                        .put("cls", p.cls.name)
                        .put("lvl", p.level.coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL))
                        .put("wpn", p.weapon?.name ?: "")
                        .put("wpn2", p.weapon2?.name ?: "")
                        .apply {
                            put("starter", p.needsStarter)
                            if (p.weapon3 != null) put("wpn3", p.weapon3.name)
                            if (p.armors.isNotEmpty()) put("arm", p.armors.joinToString(",") { it.name })
                        }
                        .put("ready", p.ready)
                        .put("host", p.isHost)
                )
            }
        })
    }.toString()

    fun decodeLobbyState(raw: String): ZombieLobbyState? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "L_STATE") return null
        val arr = obj.optJSONArray("players") ?: JSONArray()
        val list = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val pid = item.optString("p")
                if (pid.isEmpty()) continue
                val cls = ZombieClass.fromName(item.optString("cls"))
                val wpn1 = ZombieWeaponDef.fromNameOrNull(item.optString("wpn", ""))?.takeIf { it.isCompatibleWith(cls) }
                val wpn2 = ZombieWeaponDef.fromNameOrNull(item.optString("wpn2", ""))?.takeIf { it.isCompatibleWith(cls) }
                val wpn3 = ZombieWeaponDef.fromNameOrNull(item.optString("wpn3", ""))?.takeIf { it.isCompatibleWith(cls) }
                val armRaw = item.optString("arm", "")
                val armors = if (armRaw.isBlank()) emptyList() else armRaw.split(",").mapNotNull { ZombieArmorDef.fromName(it.trim()) }
                add(
                    ZombieLobbyPeer(
                        peerId = pid,
                        name = item.optString("name", "Игрок").take(20).ifEmpty { "Игрок" },
                        cls = cls,
                        level = item.optInt("lvl", 1).coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL),
                        weapon = wpn1,
                        ready = item.optBoolean("ready", false),
                        isHost = item.optBoolean("host", pid == "host"),
                        weapon2 = wpn2,
                        needsStarter = item.optBoolean("starter", wpn1 == null && wpn2 == null && wpn3 == null),
                        weapon3 = wpn3,
                        armors = armors
                    )
                )
            }
        }
        ZombieLobbyState(
            location = ZombieLocation.fromName(obj.optString("map")),
            difficulty = ZombieDifficulty.fromName(obj.optString("diff")),
            started = obj.optBoolean("started", false),
            players = list
        )
    }.getOrNull()

    fun encodeMatchStart(msg: ZombieMatchStart): String = JSONObject()
        .put("k", "L_START")
        .put("seed", msg.seed)
        .put("map", msg.location.name)
        .put("diff", msg.difficulty.name)
        .toString()

    fun decodeMatchStart(raw: String): ZombieMatchStart? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "L_START") return null
        ZombieMatchStart(
            seed = obj.optLong("seed", 1L),
            location = ZombieLocation.fromName(obj.optString("map")),
            difficulty = ZombieDifficulty.fromName(obj.optString("diff"))
        )
    }.getOrNull()

    fun encodeClientInput(msg: ZombieClientInput): String = JSONObject()
        .put("k", "C_IN")
        .put("seq", msg.seq)
        .put("x", r1(msg.x))
        .put("y", r1(msg.y))
        .put("ang", r2(msg.angle))
        .put("mv", r2(msg.moveMag))
        .put("wpn", msg.slot)
        .put("fire", msg.fire)
        .put("reload", msg.reload)
        .put("dash", msg.dash)
        .put("skQ", msg.skillQ)
        .put("skE", msg.skillE)
        .put("rev", msg.interact)
        .apply { if (msg.aimDist.isFinite() && msg.aimDist > 0f) put("ad", r1(msg.aimDist.coerceAtMost(280f))) }
        .apply { msg.skillAngle?.takeIf { it.isFinite() }?.let { put("ea", r2(it)) } }
        .toString()

    fun decodeClientInput(raw: String): ZombieClientInput? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "C_IN") return null
        ZombieClientInput(
            seq = obj.optInt("seq", 0),
            x = optFiniteFloat(obj, "x", 0f),
            y = optFiniteFloat(obj, "y", 0f),
            angle = optFiniteFloat(obj, "ang", 0f),
            moveMag = optFiniteFloat(obj, "mv", 0f).coerceIn(0f, 1f),
            slot = obj.optInt("wpn", 0).coerceIn(0, 2),
            fire = obj.optBoolean("fire", false),
            reload = obj.optBoolean("reload", false),
            dash = obj.optBoolean("dash", false),
            skillQ = obj.optBoolean("skQ", false),
            skillE = obj.optBoolean("skE", false),
            interact = obj.optBoolean("rev", false),
            aimDist = optFiniteFloat(obj, "ad", 0f).coerceIn(0f, 280f),
            skillAngle = if (obj.has("ea")) optFiniteFloat(obj, "ea", 0f) else null
        )
    }.getOrNull()

    fun encodeHostSnapshot(snap: ZombieHostSnapshot): String = JSONObject().apply {
        put("k", "H_SNAP")
        put("t", r2(snap.t))
        put("w", snap.wave)
        put("wb", r2(snap.waveBreak))
        put("st", snap.status.name)
        put("sc", snap.score)
        put("ps", JSONArray().apply {
            snap.players.forEach { p ->
                put(JSONArray().apply {
                    put(p.peerId)
                    put(r1(p.x))
                    put(r1(p.y))
                    put(r2(p.angle))
                    put(p.hp)
                    put(p.maxHp)
                    put(p.shield)
                    put(if (p.downed) 1 else 0)
                    put(r1(p.bleedoutTimer))
                    put(r2(p.reviveProgress))
                    put(p.slot)
                    put(if (p.reloading) 1 else 0)
                    put(if (p.alive) 1 else 0)
                    put(p.kills)
                    put(p.creditsEarned)
                    put(p.cls.ordinal)
                    put(p.magAmmo)
                    put(p.reserveAmmo)
                    put(p.xpEarned)
                    put(r1(p.skillQCd))
                    put(r1(p.skillECd))
                    put(r1(p.dashCd))
                    if (p.apTimer > 0f || p.punchTimer > 0f) {
                        put(r2(p.apTimer))
                        if (p.punchTimer > 0f) put(r2(p.punchTimer))
                    }
                })
            }
        })
        put("zs", JSONArray().apply {
            snap.zombies.take(MAX_ZOMBIES_PER_SNAP).forEach { z ->
                put(JSONArray().apply {
                    put(z.id)
                    put(z.kind.ordinal)
                    put(r1(z.x))
                    put(r1(z.y))
                    put(r2(z.angle))
                    put(r1(z.hp))
                    put(r1(z.maxHp))
                    put(z.bossType?.ordinal ?: -1)
                    put(z.eliteMod.ordinal)
                    val hasAttack = z.attackPhase != ZombieAttackPhase.IDLE && z.attackKind != ZombieAttackKind.NONE
                    if (hasAttack || z.limbFlags != 0) {
                        put(z.attackPhase.ordinal)
                        put(z.attackKind.ordinal)
                        put(z.attackCycleId)
                        put(z.attackSide)
                        put(r2(z.attackTimer))
                        if (z.limbFlags != 0) put(z.limbFlags)
                    }
                })
            }
        })
        put("pk", JSONArray().apply {
            snap.pickups.forEach { pk ->
                put(JSONArray().apply {
                    put(pk.id)
                    put(pk.kind.ordinal)
                    put(r1(pk.x))
                    put(r1(pk.y))
                })
            }
        })
        put("tr", JSONArray().apply {
            snap.turrets.forEach { t ->
                put(JSONArray().apply {
                    put(r1(t.x))
                    put(r1(t.y))
                    put(r2(t.angle))
                    put(r1(t.life))
                    put(r1(t.maxLife))
                })
            }
        })
        put("fl", JSONArray().apply {
            snap.fields.forEach { f ->
                put(JSONArray().apply {
                    put(f.kind.ordinal)
                    put(r1(f.x))
                    put(r1(f.y))
                    put(r1(f.radius))
                    put(r1(f.life))
                    put(r1(f.maxLife))
                })
            }
        })
        put("br", JSONArray().apply {
            snap.barrels.forEach { b ->
                put(JSONArray().apply {
                    put(b.id)
                    put(if (b.intact) 1 else 0)
                    put(r1(b.hp))
                })
            }
        })
        put("hz", JSONArray().apply {
            snap.hazards.forEach { h ->
                put(JSONArray().apply {
                    put(h.kind.ordinal)
                    put(r1(h.x))
                    put(r1(h.y))
                    put(r1(h.radius))
                    put(r1(h.life))
                    put(r1(h.maxLife))
                })
            }
        })
        if (snap.grenades.isNotEmpty()) put("gr", JSONArray().apply {
            snap.grenades.take(4).forEach { g ->
                put(JSONArray().put(r1(g.x)).put(r1(g.y)).put(r1(g.vx)).put(r1(g.vy)).put(r2(g.age)))
            }
        })
        if (snap.bullets.isNotEmpty()) put("bs", JSONArray().apply {
            snap.bullets.take(MAX_BULLETS_PER_SNAP).forEach { b ->
                put(JSONArray().put(r1(b.x)).put(r1(b.y)).put(r1(b.vx)).put(r1(b.vy)).put(r1(b.radius)).put(b.colorArgb).apply {
                    if (b.isArmorPiercing) put(1)
                })
            }
        })
        if (snap.enemyProjectiles.isNotEmpty()) put("ep", JSONArray().apply {
            snap.enemyProjectiles.take(MAX_ENEMY_PROJ_PER_SNAP).forEach { ep ->
                put(
                    JSONArray()
                        .put(r1(ep.x))
                        .put(r1(ep.y))
                        .put(r1(ep.vx))
                        .put(r1(ep.vy))
                        .put(r1(ep.radius))
                        .put(if (ep.leavesAcid) 1 else 0)
                        .put(ep.colorArgb)
                )
            }
        })
        put("ev", JSONArray().apply {
            val evList = if (snap.events.size <= MAX_EVENTS_PER_SNAP) {
                snap.events
            } else {
                val prioritized = ArrayList<ZombieNetEvent>(MAX_EVENTS_PER_SNAP)
                for (e in snap.events) {
                    if (e.kind == "CASE_DROP" || e.kind == "KILL" || e.kind == "EXPLOSION" || e.kind == "DISMEMBER" ||
                        e.kind == "REVIVE" || e.kind == "BOSS_ROAR" || e.kind == "SHOT_ROCKET" || e.kind == "WAVE_CLEAR"
                    ) {
                        prioritized.add(e)
                        if (prioritized.size >= MAX_EVENTS_PER_SNAP) break
                    }
                }
                if (prioritized.size < MAX_EVENTS_PER_SNAP) {
                    for (e in snap.events) {
                        if (e.kind != "CASE_DROP" && e.kind != "KILL" && e.kind != "EXPLOSION" && e.kind != "DISMEMBER" &&
                            e.kind != "REVIVE" && e.kind != "BOSS_ROAR" && e.kind != "SHOT_ROCKET" && e.kind != "WAVE_CLEAR"
                        ) {
                            prioritized.add(e)
                            if (prioritized.size >= MAX_EVENTS_PER_SNAP) break
                        }
                    }
                }
                prioritized
            }
            evList.forEach { e ->
                put(JSONArray().apply {
                    put(e.kind)
                    put(r1(e.x))
                    put(r1(e.y))
                    put(e.arg)
                    put(e.text)
                })
            }
        })
    }.toString()

    fun decodeHostSnapshot(raw: String): ZombieHostSnapshot? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "H_SNAP") return null

        val statusName = obj.optString("st", ZombieGameStatus.RUNNING.name)
        val status = ZombieGameStatus.entries.firstOrNull { it.name == statusName } ?: ZombieGameStatus.RUNNING

        val playersArr = obj.optJSONArray("ps") ?: JSONArray()
        val players = buildList {
            for (i in 0 until playersArr.length()) {
                val a = playersArr.optJSONArray(i) ?: continue
                val pid = a.optString(0)
                if (pid.isEmpty()) continue
                val clsOrd = a.optInt(15, 0).coerceIn(0, ZombieClass.entries.lastIndex)
                add(
                    ZombieNetPlayerSnap(
                        peerId = pid,
                        x = optFiniteFloat(a, 1, 0f),
                        y = optFiniteFloat(a, 2, 0f),
                        angle = optFiniteFloat(a, 3, 0f),
                        hp = a.optInt(4, 0),
                        maxHp = a.optInt(5, 100),
                        shield = a.optInt(6, 0),
                        downed = a.optInt(7, 0) != 0,
                        bleedoutTimer = optFiniteFloat(a, 8, 0f),
                        reviveProgress = optFiniteFloat(a, 9, 0f),
                        slot = a.optInt(10, 0).coerceIn(0, 2),
                        reloading = a.optInt(11, 0) != 0,
                        alive = a.optInt(12, 1) != 0,
                        kills = a.optInt(13, 0),
                        creditsEarned = a.optInt(14, 0),
                        cls = ZombieClass.entries[clsOrd],
                        magAmmo = a.optInt(16, 0),
                        reserveAmmo = a.optInt(17, -1),
                        xpEarned = a.optInt(18, 0),
                        skillQCd = optFiniteFloat(a, 19, 0f),
                        skillECd = optFiniteFloat(a, 20, 0f),
                        dashCd = optFiniteFloat(a, 21, 0f),
                        apTimer = if (a.length() > 22) optFiniteFloat(a, 22, 0f).coerceAtLeast(0f) else 0f,
                        punchTimer = if (a.length() > 23) optFiniteFloat(a, 23, 0f).coerceAtLeast(0f) else 0f
                    )
                )
            }
        }

        val zombiesArr = obj.optJSONArray("zs") ?: JSONArray()
        val zombies = buildList {
            for (i in 0 until zombiesArr.length()) {
                val a = zombiesArr.optJSONArray(i) ?: continue
                val kindOrd = a.optInt(1, 0).coerceIn(0, ZombieKind.entries.lastIndex)
                val bossOrd = a.optInt(7, -1)
                val modOrd = a.optInt(8, 0).coerceIn(0, ZombieEliteMod.entries.lastIndex)
                val hasAttackFields = a.length() >= 14
                val atkPhase = if (hasAttackFields) {
                    ZombieAttackPhase.entries[a.optInt(9, 0).coerceIn(0, ZombieAttackPhase.entries.lastIndex)]
                } else ZombieAttackPhase.IDLE
                val atkKind = if (hasAttackFields) {
                    ZombieAttackKind.entries[a.optInt(10, 0).coerceIn(0, ZombieAttackKind.entries.lastIndex)]
                } else ZombieAttackKind.NONE
                val atkCycle = if (hasAttackFields) a.optInt(11, 0).coerceAtLeast(0) else 0
                val atkSide = if (hasAttackFields) a.optInt(12, 0).coerceIn(0, 1) else 0
                val atkTimer = if (hasAttackFields) optFiniteFloat(a, 13, 0f).coerceAtLeast(0f) else 0f
                val limbFlags = if (a.length() >= 15) a.optInt(14, 0) else 0
                add(
                    ZombieNetZombieSnap(
                        id = a.optInt(0, 0),
                        kind = ZombieKind.entries[kindOrd],
                        x = optFiniteFloat(a, 2, 0f),
                        y = optFiniteFloat(a, 3, 0f),
                        angle = optFiniteFloat(a, 4, 0f),
                        hp = optFiniteFloat(a, 5, 1f),
                        maxHp = optFiniteFloat(a, 6, 1f).coerceAtLeast(1f),
                        bossType = ZombieBossType.entries.getOrNull(bossOrd),
                        eliteMod = ZombieEliteMod.entries[modOrd],
                        attackPhase = atkPhase,
                        attackKind = atkKind,
                        attackCycleId = atkCycle,
                        attackSide = atkSide,
                        attackTimer = atkTimer,
                        limbFlags = limbFlags
                    )
                )
            }
        }

        val pkArr = obj.optJSONArray("pk") ?: JSONArray()
        val pickups = buildList {
            for (i in 0 until pkArr.length()) {
                val a = pkArr.optJSONArray(i) ?: continue
                val kindOrd = a.optInt(1, 0).coerceIn(0, ZombiePickupKind.entries.lastIndex)
                add(
                    ZombieNetPickupSnap(
                        id = a.optInt(0, 0),
                        kind = ZombiePickupKind.entries[kindOrd],
                        x = optFiniteFloat(a, 2, 0f),
                        y = optFiniteFloat(a, 3, 0f)
                    )
                )
            }
        }

        val trArr = obj.optJSONArray("tr") ?: JSONArray()
        val turrets = buildList {
            for (i in 0 until trArr.length()) {
                val a = trArr.optJSONArray(i) ?: continue
                add(
                    ZombieNetTurretSnap(
                        x = optFiniteFloat(a, 0, 0f),
                        y = optFiniteFloat(a, 1, 0f),
                        angle = optFiniteFloat(a, 2, 0f),
                        life = optFiniteFloat(a, 3, 1f),
                        maxLife = optFiniteFloat(a, 4, 1f).coerceAtLeast(0.1f)
                    )
                )
            }
        }

        val flArr = obj.optJSONArray("fl") ?: JSONArray()
        val fields = buildList {
            for (i in 0 until flArr.length()) {
                val a = flArr.optJSONArray(i) ?: continue
                val kindOrd = a.optInt(0, 0).coerceIn(0, ZombieShooterEngine.ActiveFieldKind.entries.lastIndex)
                add(
                    ZombieNetFieldSnap(
                        kind = ZombieShooterEngine.ActiveFieldKind.entries[kindOrd],
                        x = optFiniteFloat(a, 1, 0f),
                        y = optFiniteFloat(a, 2, 0f),
                        radius = optFiniteFloat(a, 3, 90f),
                        life = optFiniteFloat(a, 4, 1f),
                        maxLife = optFiniteFloat(a, 5, 1f).coerceAtLeast(0.1f)
                    )
                )
            }
        }

        val brArr = obj.optJSONArray("br") ?: JSONArray()
        val barrels = buildList {
            for (i in 0 until brArr.length()) {
                val a = brArr.optJSONArray(i) ?: continue
                add(
                    ZombieNetBarrelSnap(
                        id = a.optInt(0, 0),
                        intact = a.optInt(1, 1) != 0,
                        hp = optFiniteFloat(a, 2, 0f)
                    )
                )
            }
        }

        val hzArr = obj.optJSONArray("hz") ?: JSONArray()
        val hazards = buildList {
            for (i in 0 until hzArr.length()) {
                val a = hzArr.optJSONArray(i) ?: continue
                val kindOrd = a.optInt(0, 0).coerceIn(0, ZombieShooterEngine.HazardPoolKind.entries.lastIndex)
                add(
                    ZombieNetHazardSnap(
                        kind = ZombieShooterEngine.HazardPoolKind.entries[kindOrd],
                        x = optFiniteFloat(a, 1, 0f),
                        y = optFiniteFloat(a, 2, 0f),
                        radius = optFiniteFloat(a, 3, 44f),
                        life = optFiniteFloat(a, 4, 1f),
                        maxLife = optFiniteFloat(a, 5, 1f).coerceAtLeast(0.1f)
                    )
                )
            }
        }

        val grenades = buildList {
            val arr = obj.optJSONArray("gr") ?: return@buildList
            for (i in 0 until min(4, arr.length())) {
                val a = arr.optJSONArray(i) ?: continue
                if (a.length() < 5) continue
                add(ZombieShooterEngine.FragGrenade(
                    optFiniteFloat(a, 0, 0f).coerceIn(0f, ZombieShooterEngine.WORLD_W),
                    optFiniteFloat(a, 1, 0f).coerceIn(0f, ZombieShooterEngine.WORLD_H),
                    optFiniteFloat(a, 2, 0f).coerceIn(-500f, 500f),
                    optFiniteFloat(a, 3, 0f).coerceIn(-500f, 500f),
                    optFiniteFloat(a, 4, 0f).coerceIn(0f, ZombieShooterEngine.FragGrenade.FUSE),
                    ownerIndex = -1, damage = 0f
                ))
            }
        }
        val bullets = buildList {
            val arr = obj.optJSONArray("bs") ?: return@buildList
            for (i in 0 until min(MAX_BULLETS_PER_SNAP, arr.length())) {
                val a = arr.optJSONArray(i) ?: continue
                if (a.length() < 6) continue
                add(
                    ZombieNetBulletSnap(
                        x = optFiniteFloat(a, 0, 0f).coerceIn(0f, ZombieShooterEngine.WORLD_W),
                        y = optFiniteFloat(a, 1, 0f).coerceIn(0f, ZombieShooterEngine.WORLD_H),
                        vx = optFiniteFloat(a, 2, 0f).coerceIn(-2400f, 2400f),
                        vy = optFiniteFloat(a, 3, 0f).coerceIn(-2400f, 2400f),
                        radius = optFiniteFloat(a, 4, 3f).coerceIn(1.5f, 16f),
                        colorArgb = a.optInt(5, 0xFFFFE066.toInt()),
                        isArmorPiercing = a.length() > 6 && a.optInt(6, 0) != 0
                    )
                )
            }
        }
        val enemyProjectiles = buildList {
            val arr = obj.optJSONArray("ep") ?: return@buildList
            for (i in 0 until min(MAX_ENEMY_PROJ_PER_SNAP, arr.length())) {
                val a = arr.optJSONArray(i) ?: continue
                if (a.length() < 7) continue
                add(
                    ZombieNetEnemyProjSnap(
                        x = optFiniteFloat(a, 0, 0f).coerceIn(0f, ZombieShooterEngine.WORLD_W),
                        y = optFiniteFloat(a, 1, 0f).coerceIn(0f, ZombieShooterEngine.WORLD_H),
                        vx = optFiniteFloat(a, 2, 0f).coerceIn(-1200f, 1200f),
                        vy = optFiniteFloat(a, 3, 0f).coerceIn(-1200f, 1200f),
                        radius = optFiniteFloat(a, 4, 7f).coerceIn(3f, 24f),
                        leavesAcid = a.optInt(5, 0) != 0,
                        colorArgb = a.optInt(6, 0xFF84CC16.toInt())
                    )
                )
            }
        }
        val evArr = obj.optJSONArray("ev") ?: JSONArray()
        val events = buildList {
            for (i in 0 until evArr.length()) {
                val a = evArr.optJSONArray(i) ?: continue
                val k = a.optString(0)
                if (k.isNotEmpty()) {
                    add(
                        ZombieNetEvent(
                            kind = k,
                            x = optFiniteFloat(a, 1, 0f),
                            y = optFiniteFloat(a, 2, 0f),
                            arg = a.optInt(3, 0),
                            text = a.optString(4, "")
                        )
                    )
                }
            }
        }

        ZombieHostSnapshot(
            t = optFiniteFloat(obj, "t", 0f),
            wave = obj.optInt("w", 1),
            waveBreak = optFiniteFloat(obj, "wb", 0f),
            status = status,
            score = obj.optInt("sc", 0),
            players = players,
            zombies = zombies,
            pickups = pickups,
            turrets = turrets,
            fields = fields,
            barrels = barrels,
            hazards = hazards,
            events = events,
            grenades = grenades,
            bullets = bullets,
            enemyProjectiles = enemyProjectiles
        )
    }.getOrNull()

    fun encodeMatchEnd(msg: ZombieMatchEnd): String = JSONObject().apply {
        put("k", "H_END")
        put("win", msg.win)
        put("wave", msg.wave)
        put("score", msg.score)
        put("stats", JSONArray().apply {
            msg.stats.forEach { s ->
                put(
                    JSONObject()
                        .put("p", s.peerId)
                        .put("name", s.name.take(20))
                        .put("cls", s.cls.name)
                        .put("kills", s.kills)
                        .put("crits", s.crits)
                        .put("credits", s.creditsEarned)
                        .put("xp", s.xpEarned)
                )
            }
        })
    }.toString()

    fun decodeMatchEnd(raw: String): ZombieMatchEnd? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "H_END") return null
        val arr = obj.optJSONArray("stats") ?: JSONArray()
        val stats = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                add(
                    ZombiePlayerMatchStat(
                        peerId = item.optString("p"),
                        name = item.optString("name", "Игрок"),
                        cls = ZombieClass.fromName(item.optString("cls")),
                        kills = item.optInt("kills", 0),
                        crits = item.optInt("crits", 0),
                        creditsEarned = item.optInt("credits", 0),
                        xpEarned = item.optInt("xp", 0)
                    )
                )
            }
        }
        ZombieMatchEnd(
            win = obj.optBoolean("win", false),
            wave = obj.optInt("wave", 1),
            score = obj.optInt("score", 0),
            stats = stats
        )
    }.getOrNull()
}

// ==================== Сессия кооперативного мультиплеера (2–4 игрока) ====================

class ZombieCoopSession private constructor(
    initialRelay: OnlineRelayClient,
    private val relayFactory: (() -> OnlineRelayClient)?
) {
    constructor(relay: OnlineRelayClient) : this(relay, null)
    constructor(serverAddress: String = OnlineServerConfig.serverAddress) : this(
        initialRelay = OnlineRelayClient(serverAddress),
        relayFactory = { OnlineRelayClient(serverAddress) }
    )

    @Volatile
    var relay: OnlineRelayClient = initialRelay
        private set

    companion object {
        private const val SNAPSHOT_INTERVAL_SEC = 0.05f // 20 Hz
        private const val INPUT_INTERVAL_SEC = 0.05f // 20 Hz
        private const val BASE_INTERP_DELAY_SEC = 0.062f // ~1.24 интервала снимка (20 Гц)
        private const val MAX_INTERP_DELAY_SEC = 0.115f
        private const val MAX_EXTRAPOLATION_SEC = 0.120f
        private const val EXTRAP_LINEAR_CAP_SEC = 0.055f
        private const val SNAP_BUFFER_CAP = 6
        private const val SMOOTH_ERR_DECAY_SEC = 0.055f
        private const val LOCAL_TRAIL_CAP = 64
        private const val LOCAL_TRAIL_WINDOW_SEC = 0.34f
        private const val LOCAL_RECONCILE_HARD_SNAP_DIST = 120f
        private const val HOST_STALE_TIMEOUT_SEC = 6.0f
    }

    private enum class PendingAction { NONE, BROWSE, CREATE, JOIN }

    private class SampleOut {
        var x: Float = 0f
        var y: Float = 0f
        var angle: Float = 0f
    }

    /**
     * Кольцевой буфер реальных снимков хоста для удалённой сущности (игрока или зомби).
     * Отделяет фактические координаты и временные метки snap.t от рендера и экстраполяции,
     * не вычисляет скорость от уже экстраполированного отображения и без рывков склеивает
     * расхождение после потерь пакетов.
     */
    private class RemoteEntityTrack(
        initialT: Float,
        initialX: Float,
        initialY: Float,
        initialAngle: Float
    ) {
        private val ts = FloatArray(SNAP_BUFFER_CAP)
        private val xs = FloatArray(SNAP_BUFFER_CAP)
        private val ys = FloatArray(SNAP_BUFFER_CAP)
        private val angles = FloatArray(SNAP_BUFFER_CAP)
        private var head: Int = 0
        private var count: Int = 1
        var authVx: Float = 0f
            private set
        var authVy: Float = 0f
            private set
        var smoothErrX: Float = 0f
        var smoothErrY: Float = 0f

        init {
            ts[0] = initialT
            xs[0] = initialX
            ys[0] = initialY
            angles[0] = initialAngle
        }

        private fun slotAtAge(ageFromOldest: Int): Int {
            val oldest = (head - (count - 1) + SNAP_BUFFER_CAP) % SNAP_BUFFER_CAP
            return (oldest + ageFromOldest) % SNAP_BUFFER_CAP
        }

        fun pushSnapshot(
            snapT: Float,
            rawX: Float,
            rawY: Float,
            rawAngle: Float,
            maxSpeed: Float,
            renderT: Float,
            hasRenderClock: Boolean,
            scratch: SampleOut
        ) {
            val prevT = ts[head]
            val dtSnap = snapT - prevT
            if (dtSnap <= 0.0001f) return

            // Снимаем позицию до вставки нового снимка, чтобы при выходе из экстраполяции
            // (после потери/джиттера) сохранить C0-непрерывность без обратного скачка
            var hadBefore = false
            var beforeX = 0f
            var beforeY = 0f
            if (hasRenderClock && renderT > prevT) {
                sampleRaw(renderT, scratch)
                beforeX = scratch.x + smoothErrX
                beforeY = scratch.y + smoothErrY
                hadBefore = true
            }

            val prevX = xs[head]
            val prevY = ys[head]
            if (dtSnap <= 0.40f) {
                val instVx = ((rawX - prevX) / dtSnap).coerceIn(-maxSpeed, maxSpeed)
                val instVy = ((rawY - prevY) / dtSnap).coerceIn(-maxSpeed, maxSpeed)
                if (count <= 1) {
                    authVx = instVx
                    authVy = instVy
                } else {
                    authVx = authVx * 0.20f + instVx * 0.80f
                    authVy = authVy * 0.20f + instVy * 0.80f
                }
            } else {
                authVx = 0f
                authVy = 0f
            }

            head = (head + 1) % SNAP_BUFFER_CAP
            ts[head] = snapT
            xs[head] = rawX
            ys[head] = rawY
            angles[head] = rawAngle
            if (count < SNAP_BUFFER_CAP) count++

            if (hadBefore) {
                sampleRaw(renderT, scratch)
                val dx = beforeX - scratch.x
                val dy = beforeY - scratch.y
                val errDist = hypot(dx, dy)
                if (errDist in 0.05f..95f) {
                    smoothErrX = dx
                    smoothErrY = dy
                } else if (errDist > 95f) {
                    smoothErrX = 0f
                    smoothErrY = 0f
                }
            }
        }

        fun sampleRaw(renderT: Float, out: SampleOut) {
            val oldestIdx = slotAtAge(0)
            if (count <= 1 || renderT <= ts[oldestIdx]) {
                out.x = xs[oldestIdx]
                out.y = ys[oldestIdx]
                out.angle = angles[oldestIdx]
                return
            }
            val newestIdx = head
            val newestT = ts[newestIdx]
            if (renderT >= newestT) {
                val rawExtrap = (renderT - newestT).coerceIn(0f, MAX_EXTRAPOLATION_SEC)
                val effExtrap = if (rawExtrap <= EXTRAP_LINEAR_CAP_SEC) {
                    rawExtrap
                } else {
                    EXTRAP_LINEAR_CAP_SEC + (rawExtrap - EXTRAP_LINEAR_CAP_SEC) * 0.50f
                }
                out.x = xs[newestIdx] + authVx * effExtrap
                out.y = ys[newestIdx] + authVy * effExtrap
                out.angle = angles[newestIdx]
                return
            }

            // Ищем пару смежных фактических снимков [t0 .. t1], охватывающих renderT
            var i0 = oldestIdx
            for (k in 1 until count) {
                val i1 = slotAtAge(k)
                val t1 = ts[i1]
                if (t1 >= renderT) {
                    val t0 = ts[i0]
                    val span = (t1 - t0).coerceAtLeast(0.0001f)
                    val u = ((renderT - t0) / span).coerceIn(0f, 1f)
                    out.x = xs[i0] + (xs[i1] - xs[i0]) * u
                    out.y = ys[i0] + (ys[i1] - ys[i0]) * u
                    out.angle = lerpAngleStatic(angles[i0], angles[i1], u)
                    return
                }
                i0 = i1
            }
            out.x = xs[newestIdx]
            out.y = ys[newestIdx]
            out.angle = angles[newestIdx]
        }

        fun sampleSmoothed(renderT: Float, dt: Float, pad: Float, out: SampleOut) {
            sampleRaw(renderT, out)
            if (abs(smoothErrX) > 0.02f || abs(smoothErrY) > 0.02f) {
                val decay = exp(-dt / SMOOTH_ERR_DECAY_SEC)
                smoothErrX *= decay
                smoothErrY *= decay
                if (abs(smoothErrX) < 0.02f) smoothErrX = 0f
                if (abs(smoothErrY) < 0.02f) smoothErrY = 0f
            }
            out.x = (out.x + smoothErrX).coerceIn(pad, ZombieShooterEngine.WORLD_W - pad)
            out.y = (out.y + smoothErrY).coerceIn(pad, ZombieShooterEngine.WORLD_H - pad)
        }

        private fun lerpAngleStatic(a: Float, b: Float, alpha: Float): Float {
            var diff = (b - a) % (2f * PI.toFloat())
            if (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
            if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
            return a + diff * alpha
        }
    }

    /**
     * Кольцевой след последних предсказанных координат локального гостя.
     * Позволяет отличать естественную задержку RTT от реального расхождения с хостом
     * (стена, отбрасывание, рывок, замедление), убирая 20 Гц рывки назад.
     */
    private class LocalTrailBuffer {
        private val ts = FloatArray(LOCAL_TRAIL_CAP)
        private val xs = FloatArray(LOCAL_TRAIL_CAP)
        private val ys = FloatArray(LOCAL_TRAIL_CAP)
        private var head: Int = -1
        private var count: Int = 0

        fun clear() {
            head = -1
            count = 0
        }

        fun record(t: Float, x: Float, y: Float) {
            if (count > 0 && t - ts[head] < 0.007f) {
                xs[head] = x
                ys[head] = y
                ts[head] = t
                return
            }
            head = (head + 1) % LOCAL_TRAIL_CAP
            ts[head] = t
            xs[head] = x
            ys[head] = y
            if (count < LOCAL_TRAIL_CAP) count++
        }

        /** Находит ближайшую к (px, py) точку на ломаной следа за окно [minT .. now]. */
        fun findClosestInWindow(px: Float, py: Float, minT: Float, fallbackX: Float, fallbackY: Float, out: SampleOut): Float {
            if (count == 0) {
                out.x = fallbackX
                out.y = fallbackY
                return hypot(px - fallbackX, py - fallbackY)
            }
            val oldest = (head - (count - 1) + LOCAL_TRAIL_CAP) % LOCAL_TRAIL_CAP
            var bestX = xs[head]
            var bestY = ys[head]
            var bestDistSq = (px - bestX) * (px - bestX) + (py - bestY) * (py - bestY)

            var hasPrev = false
            var prevX = 0f
            var prevY = 0f
            for (k in 0 until count) {
                val idx = (oldest + k) % LOCAL_TRAIL_CAP
                if (ts[idx] < minT) continue
                val cx = xs[idx]
                val cy = ys[idx]
                val dSq = (px - cx) * (px - cx) + (py - cy) * (py - cy)
                if (dSq < bestDistSq) {
                    bestDistSq = dSq
                    bestX = cx
                    bestY = cy
                }
                if (hasPrev) {
                    val segDx = cx - prevX
                    val segDy = cy - prevY
                    val segLenSq = segDx * segDx + segDy * segDy
                    if (segLenSq > 0.0001f) {
                        val proj = (((px - prevX) * segDx + (py - prevY) * segDy) / segLenSq).coerceIn(0f, 1f)
                        val qx = prevX + segDx * proj
                        val qy = prevY + segDy * proj
                        val qDistSq = (px - qx) * (px - qx) + (py - qy) * (py - qy)
                        if (qDistSq < bestDistSq) {
                            bestDistSq = qDistSq
                            bestX = qx
                            bestY = qy
                        }
                    }
                }
                prevX = cx
                prevY = cy
                hasPrev = true
            }
            out.x = bestX
            out.y = bestY
            return kotlin.math.sqrt(bestDistSq)
        }
    }

    internal data class GuestInputLatch(
        var lastSeq: Int = -1,
        var lastDiscreteSeq: Int = -1,
        var targetX: Float = 0f,
        var targetY: Float = 0f,
        var lastMoveDirX: Float = 0f,
        var lastMoveDirY: Float = 0f,
        var angle: Float = 0f,
        var moveMag: Float = 0f,
        var aimDist: Float = 0f,
        var skillAngle: Float? = null,
        var slot: Int = 0,
        var fire: Boolean = false,
        var pendingReload: Boolean = false,
        var pendingDash: Boolean = false,
        var pendingSkillQ: Boolean = false,
        var pendingSkillE: Boolean = false,
        var pendingInteract: Boolean = false,
        var initializedPos: Boolean = false
    )

    var phase by mutableStateOf(ZombieCoopPhase.DISCONNECTED)
        private set
    var rooms by mutableStateOf<List<OnlineRoomInfo>>(emptyList())
        private set
    var roomCode by mutableStateOf("")
        private set
    var isHost by mutableStateOf(false)
        private set
    var localPeerId by mutableStateOf("")
        private set
    var lobbyPeers by mutableStateOf<List<ZombieLobbyPeer>>(emptyList())
        private set
    var selectedLocation by mutableStateOf(ZombieLocation.OUTPOST_7)
        private set
    var selectedDifficulty by mutableStateOf(ZombieDifficulty.NORMAL)
        private set
    var statusBanner by mutableStateOf<String?>(null)
        private set
    var errorText by mutableStateOf<String?>(null)
        private set
    var matchEndSummary by mutableStateOf<ZombieMatchEnd?>(null)
        private set

    private val stateLock = Any()
    private val engineLock = Any()
    private val incomingQueue = ConcurrentLinkedQueue<() -> Unit>()

    private var attachedRelay: OnlineRelayClient? = null
    @Volatile private var relayClosedOrDead: Boolean = false
    private var localName: String = "Игрок"
    private var authToken: String = ""
    private var localProfile: ZombiePlayerProfile = ZombiePlayerProfile()
    private var localReady: Boolean = false

    private var pendingAction: PendingAction = PendingAction.NONE
    private var pendingMaxPlayers: Int = 4
    private var pendingIsPublic: Boolean = true
    private var pendingJoinCode: String = ""
    private var pendingMatchStart: ZombieMatchStart? = null

    private var boundEngine: ZombieShooterEngine? = null
    private var snapshotAccumSec: Float = 0f
    private var inputAccumSec: Float = 0f
    private var inputSeq: Int = 0
    private var timeSinceLastSnapshotSec: Float = 0f
    private var matchEndSent: Boolean = false
    private var guestSnapshotReceived: Boolean = false
    private var lastAppliedSnapshotT: Float = -1f

    // Очередь событий, не теряемая при coalescing H_SNAP (дренируется при отправке H_SNAP)
    private val hostPendingEvents = ArrayList<ZombieNetEvent>(24)
    private val hostGuestInputs = HashMap<String, GuestInputLatch>()

    // Локальные защёлки дискретных действий гостя до ближайшего пакета C_IN
    private var localPendingReload = false
    private var localPendingDash = false
    private var localPendingSkillQ = false
    private var localPendingSkillE = false
    private var pendingSkillAngle: Float? = null
    private var pendingSkillDistance = 0f
    private var localPendingInteract = false
    private var lastSentSlot: Int = -1
    private var localSlotGraceTimer: Float = 0f
    private var localDashGraceTimer: Float = 0f

    // Буферы интерполяции и плавного примирения на стороне гостя (без покадровых аллокаций)
    private val guestZombieTracks = HashMap<Int, RemoteEntityTrack>(64)
    private val guestPlayerTracks = HashMap<String, RemoteEntityTrack>(8)
    private val guestPendingSoundEvents = ArrayList<ZombieSoundEvent>(16)
    private val localTrail = LocalTrailBuffer()
    private val scratchSample = SampleOut()
    private val scratchSeenPeerIds = HashSet<String>(8)
    private val scratchSeenZombieIds = HashSet<Int>(64)
    private val scratchExistingZombies = HashMap<Int, ZombieShooterEngine.ZombieEntity>(64)
    private val scratchNextZombies = ArrayList<ZombieShooterEngine.ZombieEntity>(64)
    private val scratchBarrelById = HashMap<Int, ZombieNetBarrelSnap>(16)
    private val scratchMatchedDeadIds = HashSet<Int>(16)

    private var guestLocalClockSec: Float = 0f
    private var guestRenderTimeSec: Float = 0f
    private var guestRenderClockInit: Boolean = false
    private var lastSnapshotArrivalClockSec: Float = -1f
    private var arrivalJitterEmaSec: Float = 0f
    private var adaptiveInterpDelaySec: Float = BASE_INTERP_DELAY_SEC
    private var localCorrX: Float = 0f
    private var localCorrY: Float = 0f
    private var localStationarySec: Float = 0f

    private fun resetGuestSmoothingState() {
        guestZombieTracks.clear()
        guestPlayerTracks.clear()
        guestPendingSoundEvents.clear()
        localTrail.clear()
        lastSentSlot = -1
        localSlotGraceTimer = 0f
        localDashGraceTimer = 0f
        lastAppliedSnapshotT = -1f
        guestLocalClockSec = 0f
        guestRenderTimeSec = 0f
        guestRenderClockInit = false
        lastSnapshotArrivalClockSec = -1f
        arrivalJitterEmaSec = 0f
        adaptiveInterpDelaySec = BASE_INTERP_DELAY_SEC
        localCorrX = 0f
        localCorrY = 0f
        localStationarySec = 0f
    }

    private fun ensureActiveRelay(forceRecreateIfClosed: Boolean = true): OnlineRelayClient {
        val active = synchronized(stateLock) {
            val current = relay
            val next = if (forceRecreateIfClosed && relayFactory != null && relayClosedOrDead && !current.isConnected()) {
                runCatching { current.close(sendLeave = false) }
                relayFactory.invoke().also { fresh ->
                    relay = fresh
                    relayClosedOrDead = false
                }
            } else {
                current
            }
            if (attachedRelay !== next) {
                attachCallbacks(next)
                attachedRelay = next
            }
            next
        }
        return active
    }

    private fun attachCallbacks(target: OnlineRelayClient) {
        target.onConnected = {
            if (target === relay) {
                val actionToRun: PendingAction
                val codeToJoin: String
                val maxP: Int
                val pub: Boolean
                val pName: String
                val tok: String
                synchronized(stateLock) {
                    relayClosedOrDead = false
                    actionToRun = pendingAction
                    pendingAction = PendingAction.NONE
                    codeToJoin = pendingJoinCode
                    maxP = pendingMaxPlayers
                    pub = pendingIsPublic
                    pName = localName
                    tok = authToken
                    errorText = null
                    if (actionToRun == PendingAction.BROWSE || actionToRun == PendingAction.NONE) {
                        phase = ZombieCoopPhase.BROWSING
                    }
                }
                when (actionToRun) {
                    PendingAction.CREATE -> target.createRoom("ZOMBIE", pName, maxP, pub, tok)
                    PendingAction.JOIN -> target.joinRoom(codeToJoin, "ZOMBIE", pName, tok)
                    PendingAction.BROWSE, PendingAction.NONE -> target.requestRoomList("ZOMBIE")
                }
            }
        }

        target.onRoomsList = { list ->
            if (target === relay) {
                synchronized(stateLock) {
                    rooms = list
                }
            }
        }

        target.onRoomCreated = { code, peerId, _, _ ->
            if (target === relay) {
                synchronized(stateLock) {
                    roomCode = code
                    localPeerId = peerId.ifEmpty { "host" }
                    isHost = true
                    localReady = true
                    phase = ZombieCoopPhase.IN_LOBBY
                    errorText = null
                    statusBanner = null
                    matchEndSummary = null
                    lobbyPeers = listOf(buildLocalLobbyPeer(ready = true, hostFlag = true))
                }
            }
        }

        target.onRoomJoined = { code, peerId, hostName, _, _ ->
            if (target === relay) {
                val helloJson: String
                synchronized(stateLock) {
                    roomCode = code
                    localPeerId = peerId
                    isHost = false
                    localReady = false
                    phase = ZombieCoopPhase.IN_LOBBY
                    errorText = null
                    statusBanner = null
                    matchEndSummary = null
                    if (lobbyPeers.none { it.peerId == localPeerId }) {
                        val fallback = mutableListOf(
                            ZombieLobbyPeer(
                                peerId = "host",
                                name = hostName.ifBlank { "Хост" },
                                cls = ZombieClass.ASSAULT,
                                level = 1,
                                weapon = null,
                                ready = true,
                                isHost = true
                            )
                        )
                        if (localPeerId != "host") {
                            fallback.add(buildLocalLobbyPeer(ready = false, hostFlag = false))
                        }
                        lobbyPeers = fallback
                    }
                    helloJson = ZombieWireCodec.encodeHello(buildLocalHello())
                }
                target.sendPayload("host", helloJson)
            }
        }

        target.onRoomRoster = { roster ->
            if (target === relay) {
                synchronized(stateLock) {
                    val existingById = lobbyPeers.associateBy { it.peerId }
                    val updated = roster.map { peer ->
                        val prev = existingById[peer.peerId]
                        if (peer.peerId == localPeerId) {
                            buildLocalLobbyPeer(ready = localReady, hostFlag = peer.peerId == "host")
                        } else if (prev != null) {
                            prev.copy(name = peer.name.ifBlank { prev.name })
                        } else {
                            ZombieLobbyPeer(
                                peerId = peer.peerId,
                                name = peer.name.ifBlank { "Игрок" },
                                cls = ZombieClass.ASSAULT,
                                level = 1,
                                weapon = null,
                                ready = peer.peerId == "host",
                                isHost = peer.peerId == "host"
                            )
                        }
                    }
                    if (updated.isNotEmpty()) {
                        lobbyPeers = updated
                    }
                }
            }
        }

        target.onPeerJoined = { peerId, name, _, _ ->
            if (target === relay) {
                var stateJsonToBroadcast: String? = null
                synchronized(stateLock) {
                    if (peerId.isNotBlank() && lobbyPeers.none { it.peerId == peerId }) {
                        val nextList = lobbyPeers.toMutableList()
                        nextList.add(
                            ZombieLobbyPeer(
                                peerId = peerId,
                                name = name.trim().take(20).ifEmpty { "Игрок" },
                                cls = ZombieClass.ASSAULT,
                                level = 1,
                                weapon = null,
                                ready = false,
                                isHost = peerId == "host"
                            )
                        )
                        lobbyPeers = nextList
                    }
                    if (isHost && phase == ZombieCoopPhase.IN_LOBBY) {
                        stateJsonToBroadcast = ZombieWireCodec.encodeLobbyState(buildCurrentLobbyState(started = false))
                    }
                }
                stateJsonToBroadcast?.let { target.sendPayload("all", it) }
            }
        }

        target.onPeerLeft = { peerId, name, _ ->
            if (target === relay) {
                var stateJsonToBroadcast: String? = null
                synchronized(stateLock) {
                    val leftName = lobbyPeers.firstOrNull { it.peerId == peerId }?.name ?: name.ifBlank { "Игрок" }
                    lobbyPeers = lobbyPeers.filterNot { it.peerId == peerId }
                    hostGuestInputs.remove(peerId)
                    if (phase == ZombieCoopPhase.IN_MATCH) {
                        statusBanner = "Игрок $leftName отключился"
                    }
                    if (isHost && phase == ZombieCoopPhase.IN_LOBBY) {
                        stateJsonToBroadcast = ZombieWireCodec.encodeLobbyState(buildCurrentLobbyState(started = false))
                    }
                }
                stateJsonToBroadcast?.let { target.sendPayload("all", it) }
                incomingQueue.add {
                    boundEngine?.removePlayerByPeerId(peerId)
                    guestPlayerTracks.remove(peerId)
                }
            }
        }

        target.onRoomClosed = { _ ->
            if (target === relay) {
                // Обработчики входящих пакетов берут engineLock перед stateLock.
                // Не ждём движок, удерживая stateLock в сетевом потоке.
                val summary = buildLocalMatchEndFromEngine()
                synchronized(stateLock) {
                    if (!isHost) {
                        if (summary != null && matchEndSummary == null) {
                            matchEndSummary = summary
                        }
                        phase = ZombieCoopPhase.HOST_LEFT
                        statusBanner = "Хост покинул комнату — матч завершён"
                        roomCode = ""
                        lobbyPeers = emptyList()
                        pendingMatchStart = null
                    } else {
                        phase = ZombieCoopPhase.BROWSING
                        roomCode = ""
                        lobbyPeers = emptyList()
                    }
                }
            }
        }

        target.onMessage = { from, dataLine ->
            if (target === relay) {
                handleWireMessage(from, dataLine)
            }
        }

        target.onError = { code, expectedGame ->
            if (target === relay) {
                val localized = if (code == "unknown_game") {
                    "Сервер ещё не обновлён для коопа Зомби-шутера (обновите server.py)"
                } else {
                    OnlineServerConfig.localizedError(code, expectedGame)
                }
                synchronized(stateLock) {
                    errorText = localized
                    if (phase == ZombieCoopPhase.CONNECTING) {
                        phase = ZombieCoopPhase.BROWSING
                    }
                }
            }
        }

        target.onDisconnected = { reason ->
            if (target === relay) {
                val summary = buildLocalMatchEndFromEngine()
                synchronized(stateLock) {
                    relayClosedOrDead = true
                    if (phase == ZombieCoopPhase.IN_MATCH && (!isHost || target is ZombieLocalLink)) {
                        if (summary != null && matchEndSummary == null) {
                            matchEndSummary = summary
                        }
                        phase = ZombieCoopPhase.CONNECTION_LOST
                        statusBanner = if (target is ZombieLocalLink) reason else "Потеряна связь с хостом"
                    } else if (phase != ZombieCoopPhase.HOST_LEFT) {
                        phase = ZombieCoopPhase.DISCONNECTED
                        errorText = reason
                    }
                }
            }
        }
    }

    internal fun dispatchWireForTest(from: String, dataLine: String) {
        handleWireMessage(from, dataLine)
    }

    internal fun setHostModeForTest(hostFlag: Boolean, peerId: String = if (hostFlag) "host" else "g1") {
        synchronized(stateLock) {
            isHost = hostFlag
            localPeerId = peerId
            phase = ZombieCoopPhase.IN_MATCH
        }
    }

    private fun handleWireMessage(from: String, dataLine: String) {
        when (ZombieWireCodec.decodePacketKind(dataLine)) {
            "L_HELLO" -> {
                val hello = ZombieWireCodec.decodeHello(dataLine) ?: return
                val senderId = from.ifBlank { hello.peerId }
                var broadcastJson: String? = null
                synchronized(stateLock) {
                    if (!isHost) return
                    val updated = lobbyPeers.toMutableList()
                    val idx = updated.indexOfFirst { it.peerId == senderId }
                    val wpn1 = ZombieWeaponDef.fromNameOrNull(hello.weaponId)?.takeIf { it.isCompatibleWith(hello.cls) }
                    val wpn2 = ZombieWeaponDef.fromNameOrNull(hello.weapon2Id)?.takeIf { it.isCompatibleWith(hello.cls) }
                    val wpn3 = ZombieWeaponDef.fromNameOrNull(hello.weapon3Id)?.takeIf { it.isCompatibleWith(hello.cls) }
                    val armors = hello.armorIds.mapNotNull { ZombieArmorDef.fromName(it) }
                    val peerEntry = ZombieLobbyPeer(
                        peerId = senderId,
                        name = hello.name.trim().take(20).ifEmpty { "Игрок" },
                        cls = hello.cls,
                        level = hello.level,
                        weapon = wpn1,
                        ready = hello.ready,
                        isHost = senderId == "host",
                        weapon2 = wpn2,
                        needsStarter = hello.needsStarter && wpn1 == null && wpn2 == null && wpn3 == null,
                        weapon3 = wpn3,
                        armors = armors
                    )
                    if (idx >= 0) updated[idx] = peerEntry else updated.add(peerEntry)
                    lobbyPeers = updated
                    broadcastJson = ZombieWireCodec.encodeLobbyState(
                        buildCurrentLobbyState(started = phase == ZombieCoopPhase.IN_MATCH)
                    )
                }
                broadcastJson?.let { relay.sendPayload("all", it) }
            }

            "L_STATE" -> {
                val state = ZombieWireCodec.decodeLobbyState(dataLine) ?: return
                synchronized(stateLock) {
                    if (isHost) return
                    selectedLocation = state.location
                    selectedDifficulty = state.difficulty
                    if (state.players.isNotEmpty()) {
                        lobbyPeers = state.players
                    }
                }
            }

            "L_START" -> {
                val start = ZombieWireCodec.decodeMatchStart(dataLine) ?: return
                synchronized(stateLock) {
                    if (isHost) return
                    selectedLocation = start.location
                    selectedDifficulty = start.difficulty
                    pendingMatchStart = start
                    matchEndSummary = null
                    statusBanner = null
                    errorText = null
                    timeSinceLastSnapshotSec = 0f
                    guestSnapshotReceived = false
                    phase = ZombieCoopPhase.IN_MATCH
                }
                incomingQueue.add {
                    val eng = boundEngine
                    val pending = synchronized(stateLock) { pendingMatchStart }
                    if (eng != null && pending != null) {
                        configureGuestEngine(eng, pending)
                        synchronized(stateLock) { pendingMatchStart = null }
                    }
                }
            }

            "C_IN" -> {
                val cin = ZombieWireCodec.decodeClientInput(dataLine) ?: return
                incomingQueue.add {
                    if (!isHost) return@add
                    val latch = hostGuestInputs.getOrPut(from) { GuestInputLatch() }
                    val isNewerContinuous = cin.seq > latch.lastSeq || (latch.lastSeq - cin.seq >= 10_000)
                    if (isNewerContinuous) {
                        latch.lastSeq = cin.seq
                        latch.targetX = cin.x
                        latch.targetY = cin.y
                        latch.angle = cin.angle
                        latch.moveMag = cin.moveMag
                        latch.slot = cin.slot
                        latch.fire = cin.fire
                    }
                    // Дискретные действия принимаются даже при обгоне коалесированным пакетом, но строго 1 раз на seq
                    val hasDiscrete = cin.reload || cin.dash || cin.skillQ || cin.skillE || cin.interact
                    val isNewerDiscrete = cin.seq > latch.lastDiscreteSeq || (latch.lastDiscreteSeq - cin.seq >= 10_000)
                    if (hasDiscrete && isNewerDiscrete) {
                        latch.lastDiscreteSeq = cin.seq
                        if (cin.reload) latch.pendingReload = true
                        if (cin.dash) latch.pendingDash = true
                        if (cin.skillQ) latch.pendingSkillQ = true
                        if (cin.skillE) {
                            latch.pendingSkillE = true
                            latch.aimDist = cin.aimDist
                            latch.skillAngle = cin.skillAngle ?: cin.angle
                        }
                        if (cin.interact) latch.pendingInteract = true
                    }
                }
            }

            "H_SNAP" -> {
                val snap = ZombieWireCodec.decodeHostSnapshot(dataLine) ?: return
                incomingQueue.add {
                    if (isHost) return@add
                    val eng = boundEngine ?: return@add
                    timeSinceLastSnapshotSec = 0f
                    guestSnapshotReceived = true
                    applyHostSnapshotToGuest(eng, snap)
                }
            }

            "H_END" -> {
                val end = ZombieWireCodec.decodeMatchEnd(dataLine) ?: return
                incomingQueue.add {
                    synchronized(stateLock) {
                        matchEndSummary = end
                    }
                    val eng = boundEngine
                    if (eng != null && eng.status != ZombieGameStatus.GAME_OVER) {
                        eng.applyClientSnapshot(end.wave, 0f, ZombieGameStatus.GAME_OVER, end.score) {
                            it.players.forEach { p ->
                                p.alive = false
                                p.downed = false
                            }
                        }
                    }
                }
            }
        }
    }

    // ==================== Публичные действия лобби ====================

    fun connect(playerName: String, authToken: String = "") {
        val activeRelay = ensureActiveRelay(forceRecreateIfClosed = true)
        synchronized(stateLock) {
            this.localName = playerName.trim().take(20).ifEmpty { "Игрок" }
            this.authToken = authToken
            errorText = null
            statusBanner = null
            if (activeRelay.isConnected()) {
                if (phase != ZombieCoopPhase.IN_LOBBY && phase != ZombieCoopPhase.IN_MATCH) {
                    phase = ZombieCoopPhase.BROWSING
                }
                pendingAction = PendingAction.NONE
            } else {
                phase = ZombieCoopPhase.CONNECTING
                if (pendingAction == PendingAction.NONE) {
                    pendingAction = PendingAction.BROWSE
                }
            }
        }
        if (activeRelay.isConnected()) {
            activeRelay.requestRoomList("ZOMBIE")
        } else {
            activeRelay.connectAsync()
        }
    }

    fun refreshRooms() {
        val activeRelay = ensureActiveRelay(forceRecreateIfClosed = true)
        if (activeRelay.isConnected()) {
            activeRelay.requestRoomList("ZOMBIE")
        } else {
            connect(localName, authToken)
        }
    }

    fun createRoom(
        location: ZombieLocation = selectedLocation,
        difficulty: ZombieDifficulty = selectedDifficulty,
        maxPlayers: Int = 4,
        isPublic: Boolean = true
    ) {
        val activeRelay = ensureActiveRelay(forceRecreateIfClosed = true)
        val cappedPlayers = maxPlayers.coerceIn(2, 4)
        val nameToSend: String
        val tokToSend: String
        synchronized(stateLock) {
            selectedLocation = location
            selectedDifficulty = difficulty
            errorText = null
            statusBanner = null
            matchEndSummary = null
            pendingMaxPlayers = cappedPlayers
            pendingIsPublic = isPublic
            nameToSend = localProfile.playerName.trim().take(20).ifEmpty { localName }
            localName = nameToSend
            tokToSend = authToken
        }
        if (activeRelay.isConnected()) {
            activeRelay.createRoom("ZOMBIE", nameToSend, cappedPlayers, isPublic, tokToSend)
        } else {
            synchronized(stateLock) {
                pendingAction = PendingAction.CREATE
            }
            connect(nameToSend, tokToSend)
        }
    }

    fun joinRoom(code: String) {
        val activeRelay = ensureActiveRelay(forceRecreateIfClosed = true)
        val cleanCode = code.trim()
        val nameToSend: String
        val tokToSend: String
        synchronized(stateLock) {
            errorText = null
            statusBanner = null
            matchEndSummary = null
            pendingJoinCode = cleanCode
            nameToSend = localProfile.playerName.trim().take(20).ifEmpty { localName }
            localName = nameToSend
            tokToSend = authToken
        }
        if (activeRelay.isConnected()) {
            activeRelay.joinRoom(cleanCode, "ZOMBIE", nameToSend, tokToSend)
        } else {
            synchronized(stateLock) {
                pendingAction = PendingAction.JOIN
            }
            connect(nameToSend, tokToSend)
        }
    }

    fun leaveRoom() {
        if (relay is ZombieLocalLink) {
            disconnect()
            return
        }
        val activeRelay = ensureActiveRelay(forceRecreateIfClosed = false)
        if (activeRelay.isConnected()) {
            activeRelay.leaveRoom()
        }
        synchronized(stateLock) {
            roomCode = ""
            isHost = false
            localReady = false
            lobbyPeers = emptyList()
            pendingMatchStart = null
            matchEndSent = false
            guestSnapshotReceived = false
            timeSinceLastSnapshotSec = 0f
            hostGuestInputs.clear()
            hostPendingEvents.clear()
            resetGuestSmoothingState()
            statusBanner = null
            errorText = null
            if (activeRelay.isConnected()) {
                phase = ZombieCoopPhase.BROWSING
            } else {
                phase = ZombieCoopPhase.DISCONNECTED
            }
        }
        if (activeRelay.isConnected()) {
            activeRelay.requestRoomList("ZOMBIE")
        }
    }

    fun syncLocalProfile(profile: ZombiePlayerProfile) {
        var broadcastJson: String? = null
        var helloToHostJson: String? = null
        synchronized(stateLock) {
            localProfile = profile
            if (profile.playerName.isNotBlank()) {
                localName = profile.playerName.trim().take(20)
            }
            if (phase == ZombieCoopPhase.IN_LOBBY) {
                val myPeer = buildLocalLobbyPeer(ready = if (isHost) true else localReady, hostFlag = isHost)
                val list = lobbyPeers.toMutableList()
                val idx = list.indexOfFirst { it.peerId == localPeerId }
                if (idx >= 0) list[idx] = myPeer else if (localPeerId.isNotEmpty()) list.add(myPeer)
                lobbyPeers = list
                if (isHost) {
                    broadcastJson = ZombieWireCodec.encodeLobbyState(buildCurrentLobbyState(started = false))
                } else {
                    helloToHostJson = ZombieWireCodec.encodeHello(buildLocalHello())
                }
            }
        }
        broadcastJson?.let { relay.sendPayload("all", it) }
        helloToHostJson?.let { relay.sendPayload("host", it) }
    }

    fun setLocalProfile(profile: ZombiePlayerProfile, ready: Boolean) {
        var broadcastJson: String? = null
        var helloToHostJson: String? = null
        synchronized(stateLock) {
            localProfile = profile
            if (profile.playerName.isNotBlank()) {
                localName = profile.playerName.trim().take(20)
            }
            localReady = if (isHost) true else ready
            val myPeer = buildLocalLobbyPeer(ready = localReady, hostFlag = isHost)
            val list = lobbyPeers.toMutableList()
            val idx = list.indexOfFirst { it.peerId == localPeerId }
            if (idx >= 0) list[idx] = myPeer else if (localPeerId.isNotEmpty()) list.add(myPeer)
            lobbyPeers = list

            if (phase == ZombieCoopPhase.IN_LOBBY) {
                if (isHost) {
                    broadcastJson = ZombieWireCodec.encodeLobbyState(buildCurrentLobbyState(started = false))
                } else {
                    helloToHostJson = ZombieWireCodec.encodeHello(buildLocalHello())
                }
            }
        }
        broadcastJson?.let { relay.sendPayload("all", it) }
        helloToHostJson?.let { relay.sendPayload("host", it) }
    }

    fun setHostSettings(location: ZombieLocation, difficulty: ZombieDifficulty) {
        var broadcastJson: String? = null
        synchronized(stateLock) {
            if (!isHost) return
            selectedLocation = location
            selectedDifficulty = difficulty
            if (phase == ZombieCoopPhase.IN_LOBBY) {
                broadcastJson = ZombieWireCodec.encodeLobbyState(buildCurrentLobbyState(started = false))
            }
        }
        broadcastJson?.let { relay.sendPayload("all", it) }
    }

    fun startHostMatch(
        engine: ZombieShooterEngine,
        localProfile: ZombiePlayerProfile,
        seed: Long = System.nanoTime()
    ) {
        val loc: ZombieLocation
        val diff: ZombieDifficulty
        val myId: String
        val myName: String
        val remotes: List<ZombieShooterEngine.RemotePlayerInit>
        val stateJson: String
        val startJson: String

        synchronized(stateLock) {
            if (!isHost) return
            this.localProfile = localProfile
            if (localProfile.playerName.isNotBlank()) {
                localName = localProfile.playerName.trim().take(20)
            }
            loc = selectedLocation
            diff = selectedDifficulty
            myId = localPeerId.ifEmpty { "host" }
            myName = localName
            boundEngine = engine
            matchEndSent = false
            matchEndSummary = null
            snapshotAccumSec = 0f
            hostPendingEvents.clear()
            hostGuestInputs.clear()

            remotes = lobbyPeers
                .filter { it.peerId != myId }
                .map { peer ->
                    ZombieShooterEngine.RemotePlayerInit(
                        peerId = peer.peerId,
                        name = peer.name,
                        loadout = buildRemoteLoadout(peer)
                    )
                }

            phase = ZombieCoopPhase.IN_MATCH
            statusBanner = null
            stateJson = ZombieWireCodec.encodeLobbyState(buildCurrentLobbyState(started = true))
            startJson = ZombieWireCodec.encodeMatchStart(ZombieMatchStart(seed, loc, diff))
        }

        engine.configureMatch(
            location = loc,
            difficulty = diff,
            seed = seed,
            localLoadout = localProfile.toLoadout(),
            localName = myName,
            localPeerId = myId,
            remotePlayers = remotes,
            isCoop = true,
            authoritativeHost = true
        )

        relay.lockRoom()
        relay.sendPayload("all", stateJson)
        relay.sendPayload("all", startJson)
    }

    internal var browseOnline by mutableStateOf(false)

    internal fun useLocalLink(link: ZombieLocalLink, host: Boolean, profile: ZombiePlayerProfile) {
        disconnect()
        synchronized(stateLock) {
            incomingQueue.clear()
            relay = link
            relayClosedOrDead = false
            authToken = ""
            attachCallbacks(link)
            attachedRelay = link
            matchEndSummary = null
            syncLocalProfile(profile)
            if (host) link.onRoomCreated?.invoke("Bluetooth", "host", 2, false)
            else link.onRoomJoined?.invoke("Bluetooth", "guest", "Хост", 2, 2)
        }
        link.start(host)
    }

    fun disconnect() {
        relay.close(sendLeave = true)
        synchronized(stateLock) {
            relayClosedOrDead = true
            phase = ZombieCoopPhase.DISCONNECTED
            roomCode = ""
            isHost = false
            localPeerId = ""
            lobbyPeers = emptyList()
            rooms = emptyList()
            pendingAction = PendingAction.NONE
            pendingMatchStart = null
            boundEngine = null
            hostGuestInputs.clear()
            hostPendingEvents.clear()
            resetGuestSmoothingState()
        }
    }

    // ==================== Интеграция с игровым циклом ====================

    fun bindEngine(engine: ZombieShooterEngine) {
        val pending: ZombieMatchStart?
        val hostFlag: Boolean
        synchronized(stateLock) {
            pending = pendingMatchStart
            pendingMatchStart = null
            hostFlag = isHost
        }
        synchronized(engineLock) {
            boundEngine = engine
            if (pending != null && !hostFlag) {
                configureGuestEngine(engine, pending)
            }
        }
    }

    fun pollEvents() {
        synchronized(engineLock) {
            val eng = boundEngine
            if (!isHost && lastSentSlot >= 0 && eng != null && eng.localPlayer.currentSlot != lastSentSlot) {
                localSlotGraceTimer = 0.35f
            }
            while (true) {
                val task = incomingQueue.poll() ?: break
                task.invoke()
            }
        }
    }

    fun queueLocalDiscreteAction(
        reload: Boolean = false,
        dash: Boolean = false,
        skillQ: Boolean = false,
        skillE: Boolean = false,
        interact: Boolean = false,
        skillETargetX: Float? = null,
        skillETargetY: Float? = null
    ) {
        if (reload) localPendingReload = true
        if (dash) {
            localPendingDash = true
            if (!isHost && boundEngine?.predictLocalGuestDashStart() == true) {
                localDashGraceTimer = 0.28f
            }
        }
        if (skillQ) localPendingSkillQ = true
        if (skillE) {
            localPendingSkillE = true
            val p = boundEngine?.localPlayer
            pendingSkillDistance = 0f
            pendingSkillAngle = null
            if (p != null && skillETargetX != null && skillETargetY != null) {
                val dx = skillETargetX - p.x
                val dy = skillETargetY - p.y
                pendingSkillDistance = hypot(dx, dy).coerceIn(1f, 280f)
                pendingSkillAngle = atan2(dy, dx)
            } else if (p != null && p.hasAimTarget) {
                val dx = p.aimTargetX - p.x
                val dy = p.aimTargetY - p.y
                pendingSkillDistance = hypot(dx, dy).coerceIn(1f, 280f)
                pendingSkillAngle = atan2(dy, dx)
            } else if (p != null && hypot(p.aimInputX, p.aimInputY) > 0.1f) {
                pendingSkillDistance = 185f
                pendingSkillAngle = atan2(p.aimInputY, p.aimInputX)
            }
        }
        if (interact) localPendingInteract = true
    }

    fun stepCoop(
        engine: ZombieShooterEngine,
        dt: Float,
        localInput: ZombieClientInput? = null
    ): List<ZombieSoundEvent> {
        if (boundEngine !== engine) {
            bindEngine(engine)
        }
        val clampedDt = dt.coerceIn(0f, 0.05f)
        var pendingSummary: ZombieMatchEnd? = null
        var connectionLost = false
        val resultSounds: List<ZombieSoundEvent>

        synchronized(engineLock) {
            if (!isHost && lastSentSlot >= 0) {
                val activeSlot = localInput?.slot ?: engine.localPlayer.currentSlot
                if (activeSlot != lastSentSlot) {
                    localSlotGraceTimer = 0.35f
                }
            }
            while (true) {
                val task = incomingQueue.poll() ?: break
                task.invoke()
            }
            val curPhase = phase
            if (curPhase == ZombieCoopPhase.IN_LOBBY ||
                curPhase == ZombieCoopPhase.HOST_LEFT ||
                curPhase == ZombieCoopPhase.CONNECTION_LOST
            ) {
                return emptyList()
            }
            if (isHost) {
                val (sounds, summary) = stepHost(engine, clampedDt, localInput)
                resultSounds = sounds
                pendingSummary = summary
            } else {
                val (sounds, lost) = stepGuest(engine, clampedDt, localInput)
                resultSounds = sounds
                connectionLost = lost
            }
        }

        if (pendingSummary != null) {
            synchronized(stateLock) {
                matchEndSummary = pendingSummary
            }
        }
        if (connectionLost) {
            val summary = buildLocalMatchEndFromEngine()
            synchronized(stateLock) {
                if (summary != null && matchEndSummary == null) {
                    matchEndSummary = summary
                }
                phase = ZombieCoopPhase.CONNECTION_LOST
                statusBanner = "Потеряна связь с хостом"
            }
        }
        return resultSounds
    }

    private fun stepHost(
        engine: ZombieShooterEngine,
        dt: Float,
        localInput: ZombieClientInput?
    ): Pair<List<ZombieSoundEvent>, ZombieMatchEnd?> {
        // Применяем вход локального игрока если передан явно
        if (localInput != null) {
            val lp = engine.localPlayer
            lp.angle = localInput.angle
            lp.manualFiring = localInput.fire
            if (localInput.slot != lp.currentSlot) engine.selectSlot(localInput.slot, lp.index)
            if (localInput.reload && engine.triggerReload(lp.index) && hostPendingEvents.size < 64) {
                hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.RELOAD.name, lp.x, lp.y))
            }
            if (localInput.dash && engine.triggerDash(lp.index) && hostPendingEvents.size < 64) {
                hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.DASH.name, lp.x, lp.y))
            }
            if (localInput.skillQ && engine.triggerSkillQ(lp.index) && hostPendingEvents.size < 64) {
                hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.SKILL.name, lp.x, lp.y))
            }
            if (localInput.skillE && engine.triggerSkillE(lp.index) && hostPendingEvents.size < 64) {
                hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.SKILL.name, lp.x, lp.y))
            }
            if (localInput.interact && engine.triggerInteract(lp.index) && hostPendingEvents.size < 64) {
                hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.PICKUP.name, lp.x, lp.y))
            }
        }

        // Применяем входы удалённых гостей
        for (actor in engine.players) {
            if (actor.peerId == localPeerId || actor.index == engine.localPlayerIndex) continue
            val latch = hostGuestInputs[actor.peerId] ?: continue
            applyGuestLatchOnHost(engine, actor, latch, dt)
        }

        val soundEvents = engine.step(dt)

        // Забираем дискретные события движка в надёжную очередь до фактической сериализации H_SNAP
        if (engine.pendingNetEvents.isNotEmpty()) {
            engine.pendingNetEvents.forEach { ev ->
                if (hostPendingEvents.size < 96) {
                    hostPendingEvents.add(ZombieNetEvent(ev.kind, ev.x, ev.y, ev.arg, ev.text))
                } else if (ev.kind == "CASE_DROP" ||
                    ev.kind == ZombieSoundEvent.KILL.name ||
                    ev.kind == ZombieSoundEvent.EXPLOSION.name ||
                    ev.kind == ZombieSoundEvent.DISMEMBER.name ||
                    ev.kind == ZombieSoundEvent.REVIVE.name ||
                    ev.kind == ZombieSoundEvent.BOSS_ROAR.name
                ) {
                    val dropIdx = hostPendingEvents.indexOfFirst {
                        it.kind != "CASE_DROP" &&
                            it.kind != ZombieSoundEvent.KILL.name &&
                            it.kind != ZombieSoundEvent.EXPLOSION.name &&
                            it.kind != ZombieSoundEvent.DISMEMBER.name &&
                            it.kind != ZombieSoundEvent.REVIVE.name &&
                            it.kind != ZombieSoundEvent.BOSS_ROAR.name
                    }
                    if (dropIdx >= 0) {
                        hostPendingEvents.removeAt(dropIdx)
                        hostPendingEvents.add(ZombieNetEvent(ev.kind, ev.x, ev.y, ev.arg, ev.text))
                    }
                }
            }
            engine.pendingNetEvents.clear()
        }

        snapshotAccumSec += dt
        if (snapshotAccumSec >= SNAPSHOT_INTERVAL_SEC) {
            snapshotAccumSec %= SNAPSHOT_INTERVAL_SEC
            val snap = buildHostSnapshot(engine)
            val encoded = ZombieWireCodec.encodeHostSnapshot(snap)
            if (snap.events.isNotEmpty()) {
                hostPendingEvents.clear()
                relay.sendPayload("all", encoded)
            } else {
                relay.sendCoalescedPayload("all", "H_SNAP", encoded)
            }
        }

        var endToPublish: ZombieMatchEnd? = null
        if (engine.status == ZombieGameStatus.GAME_OVER && !matchEndSent) {
            matchEndSent = true
            val summary = ZombieMatchEnd(
                win = false,
                wave = engine.wave,
                score = engine.score,
                stats = engine.players.map { p ->
                    ZombiePlayerMatchStat(
                        peerId = p.peerId,
                        name = p.name,
                        cls = p.loadout.selectedClass,
                        kills = p.kills,
                        crits = p.crits,
                        creditsEarned = p.creditsEarned,
                        xpEarned = p.xpEarned
                    )
                }
            )
            endToPublish = summary
            relay.sendPayload("all", ZombieWireCodec.encodeMatchEnd(summary))
        }

        return soundEvents to endToPublish
    }

    internal fun applyGuestLatchOnHost(
        engine: ZombieShooterEngine,
        actor: ZombieShooterEngine.PlayerActor,
        latch: GuestInputLatch,
        dt: Float
    ) {
        if (!actor.alive) return

        actor.angle = latch.angle
        actor.aimInputX = cos(latch.angle)
        actor.aimInputY = sin(latch.angle)
        actor.pointerAiming = true
        actor.autoAimEnabled = false
        actor.manualFiring = latch.fire
        actor.moveInputX = 0f
        actor.moveInputY = 0f

        if (!latch.initializedPos) {
            latch.initializedPos = true
            latch.targetX = actor.x
            latch.targetY = actor.y
        }

        // Вычисляем вектор движения ДО сближения actor.x/y с latch.targetX/Y,
        // иначе при коротком шаге (5..15px) остаток обнуляется и рывок уходит по углу взгляда
        val preMoveDx = latch.targetX - actor.x
        val preMoveDy = latch.targetY - actor.y
        val preMoveLen = hypot(preMoveDx, preMoveDy)
        if (preMoveLen > 0.5f) {
            latch.lastMoveDirX = preMoveDx / preMoveLen
            latch.lastMoveDirY = preMoveDy / preMoveLen
        } else if (latch.moveMag <= 0.15f) {
            latch.lastMoveDirX = 0f
            latch.lastMoveDirY = 0f
        }

        if (actor.dashTimer <= 0f) {
            val dx = preMoveDx
            val dy = preMoveDy
            val dist = preMoveLen
            val maxStep = (actor.computeMoveSpeed() * 1.45f * max(dt, 0.016f)).coerceAtLeast(18f)
            val step = if (dist > maxStep) maxStep / dist else 1f
            val candX = (actor.x + dx * step).coerceIn(
                ZombieShooterEngine.PLAYER_RADIUS + 8f,
                ZombieShooterEngine.WORLD_W - ZombieShooterEngine.PLAYER_RADIUS - 8f
            )
            val candY = (actor.y + dy * step).coerceIn(
                ZombieShooterEngine.PLAYER_RADIUS + 8f,
                ZombieShooterEngine.WORLD_H - ZombieShooterEngine.PLAYER_RADIUS - 8f
            )
            val (rx, ry) = resolveCircleObstacles(
                candX,
                candY,
                ZombieShooterEngine.PLAYER_RADIUS,
                engine.mapLayout.obstacles
            )
            actor.x = rx
            actor.y = ry
            if (latch.moveMag > 0.05f) {
                actor.walkPhase += dt * 11f * latch.moveMag
            }
        }

        if (!actor.downed) {
            if (latch.slot != actor.currentSlot) {
                engine.selectSlot(latch.slot, actor.index)
            }
            if (latch.pendingReload) {
                latch.pendingReload = false
                if (engine.triggerReload(actor.index) && hostPendingEvents.size < 64) {
                    hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.RELOAD.name, actor.x, actor.y))
                }
            }
            if (latch.pendingDash) {
                latch.pendingDash = false
                // Приоритет: фактический вектор смещения этого тика -> последний вектор движения при moveMag > 0.15 -> угол взгляда
                if (preMoveLen > 0.5f) {
                    actor.moveInputX = preMoveDx / preMoveLen
                    actor.moveInputY = preMoveDy / preMoveLen
                } else if (latch.moveMag > 0.15f && hypot(latch.lastMoveDirX, latch.lastMoveDirY) > 0.5f) {
                    actor.moveInputX = latch.lastMoveDirX
                    actor.moveInputY = latch.lastMoveDirY
                }
                if (engine.triggerDash(actor.index) && hostPendingEvents.size < 64) {
                    hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.DASH.name, actor.x, actor.y))
                }
                actor.moveInputX = 0f
                actor.moveInputY = 0f
            }
            if (latch.pendingSkillQ) {
                latch.pendingSkillQ = false
                if (engine.triggerSkillQ(actor.index) && hostPendingEvents.size < 64) {
                    hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.SKILL.name, actor.x, actor.y))
                }
            }
            if (latch.pendingSkillE) {
                latch.pendingSkillE = false
                if (latch.aimDist > 0f) {
                    val d = latch.aimDist.coerceAtMost(280f)
                    val ang = latch.skillAngle ?: latch.angle
                    actor.aimTargetX = actor.x + cos(ang) * d
                    actor.aimTargetY = actor.y + sin(ang) * d
                    actor.hasAimTarget = true
                }
                if (engine.triggerSkillE(actor.index) && hostPendingEvents.size < 64) {
                    hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.SKILL.name, actor.x, actor.y))
                }
                actor.hasAimTarget = false
            }
            if (latch.pendingInteract) {
                latch.pendingInteract = false
                if (engine.triggerInteract(actor.index) && hostPendingEvents.size < 64) {
                    hostPendingEvents.add(ZombieNetEvent(ZombieSoundEvent.PICKUP.name, actor.x, actor.y))
                }
            }
        } else {
            latch.pendingReload = false
            latch.pendingDash = false
            latch.pendingSkillQ = false
            latch.pendingSkillE = false
            latch.pendingInteract = false
        }
    }

    private fun stepGuest(
        engine: ZombieShooterEngine,
        dt: Float,
        localInput: ZombieClientInput?
    ): Pair<List<ZombieSoundEvent>, Boolean> {
        timeSinceLastSnapshotSec += dt
        guestLocalClockSec += dt
        if (timeSinceLastSnapshotSec > HOST_STALE_TIMEOUT_SEC) {
            return emptyList<ZombieSoundEvent>() to true
        }

        localSlotGraceTimer = max(0f, localSlotGraceTimer - dt)
        localDashGraceTimer = max(0f, localDashGraceTimer - dt)

        // Локальное предсказание движения, рывка, поворота и плавного примирения для 60/120 FPS
        val lp = engine.localPlayer
        var hasAutoAimTarget = false
        if (lp.alive && engine.status == ZombieGameStatus.RUNNING) {
            lp.dashCooldownTimer = max(0f, lp.dashCooldownTimer - dt)
            lp.skillQCooldown = max(0f, lp.skillQCooldown - dt)
            lp.skillECooldown = max(0f, lp.skillECooldown - dt)
            lp.reloadTimer = max(0f, lp.reloadTimer - dt)

            if (localInput?.dash == true && engine.predictLocalGuestDashStart()) {
                localDashGraceTimer = 0.28f
            }

            val moveX = lp.moveInputX
            val moveY = lp.moveInputY
            val moveLen = hypot(moveX, moveY)
            val dashedThisFrame = engine.stepLocalGuestDash(dt)
            if (dashedThisFrame) {
                localStationarySec = 0f
            } else if (moveLen > 0.06f) {
                localStationarySec = 0f
                val clamped = min(1f, moveLen)
                val spd = lp.computeMoveSpeed() * clamped
                engine.moveLocalPlayerPredicted(moveX / moveLen * spd * dt, moveY / moveLen * spd * dt)
                lp.walkPhase += dt * 11f * clamped
            } else {
                localStationarySec += dt
            }

            // Плавное покадровое выравнивание реального расхождения (стена/отбрасывание/остановка) без 20 Гц ступенек
            val corrLen = hypot(localCorrX, localCorrY)
            if (corrLen > 0.02f) {
                val bleed = 1f - exp(-dt * 12f)
                val stepX = localCorrX * bleed
                val stepY = localCorrY * bleed
                engine.moveLocalPlayerPredicted(stepX, stepY)
                localCorrX -= stepX
                localCorrY -= stepY
                if (hypot(localCorrX, localCorrY) < 0.05f) {
                    localCorrX = 0f
                    localCorrY = 0f
                }
            }

            localTrail.record(guestLocalClockSec, lp.x, lp.y)

            val aimMag = hypot(lp.aimInputX, lp.aimInputY)
            if (aimMag > 0.18f) {
                lp.angle = atan2(lp.aimInputY, lp.aimInputX)
            } else if (!lp.pointerAiming && lp.autoAimEnabled && !lp.downed) {
                val helmet = lp.armorPiece(ZombieArmorSlot.HELMET)
                val range = 460f + (helmet?.effectiveRadarBonus(lp.armorLevel(ZombieArmorSlot.HELMET)) ?: 0f)
                val nearest = engine.findBestAutoAimTarget(
                    fromX = lp.x,
                    fromY = lp.y,
                    maxRange = range,
                    bulletRadius = engine.bulletRadiusFor(lp.currentWeapon),
                    preferredTargetId = lp.lastAutoAimTargetId
                )
                if (nearest != null) {
                    lp.lastAutoAimTargetId = nearest.id
                    lp.angle = atan2(nearest.y - lp.y, nearest.x - lp.x)
                    val unarmedGuest = lp.currentWeapon == null || !lp.hasAnyFireableAmmo()
                    hasAutoAimTarget = if (unarmedGuest) {
                        hypot(nearest.x - lp.x, nearest.y - lp.y) <= ZombieShooterEngine.FIST_REACH + nearest.radius + 4f
                    } else true
                } else {
                    lp.lastAutoAimTargetId = -1
                    if (moveLen > 0.15f) {
                        lp.angle = atan2(moveY, moveX)
                    }
                }
            } else if (moveLen > 0.15f) {
                lp.angle = atan2(moveY, moveX)
            }
        }

        // Монотонные часы интерполяции удалённых сущностей с мягкой фазовой подстройкой под буфер снимков
        if (guestRenderClockInit && lastAppliedSnapshotT >= 0f) {
            val targetRenderT = (lastAppliedSnapshotT - adaptiveInterpDelaySec).coerceAtLeast(0f)
            val clockErr = targetRenderT - guestRenderTimeSec
            if (abs(clockErr) > 0.40f) {
                guestRenderTimeSec = targetRenderT
            } else {
                val rate = (1f + clockErr * 2.2f).coerceIn(0.88f, 1.15f)
                guestRenderTimeSec += dt * rate
            }
        }

        // Плавная интерполяция удалённых игроков и зомби по буферу фактических снимков (с ограниченной экстраполяцией)
        val renderT = guestRenderTimeSec
        for (actor in engine.players) {
            if (actor.peerId == lp.peerId) continue
            val track = guestPlayerTracks[actor.peerId] ?: continue
            val prevX = actor.x
            val prevY = actor.y
            track.sampleSmoothed(renderT, dt, ZombieShooterEngine.PLAYER_RADIUS + 8f, scratchSample)
            actor.x = scratchSample.x
            actor.y = scratchSample.y
            actor.angle = scratchSample.angle
            val moved = hypot(actor.x - prevX, actor.y - prevY)
            if (moved > 0.15f) {
                actor.walkPhase += (moved / 20f).coerceAtMost(dt * 14f)
            }
        }

        for (z in engine.zombies) {
            val track = guestZombieTracks[z.id] ?: continue
            val prevX = z.x
            val prevY = z.y
            track.sampleSmoothed(renderT, dt, z.radius + 4f, scratchSample)
            z.x = scratchSample.x
            z.y = scratchSample.y
            z.angle = scratchSample.angle
            z.hitFlash = max(0f, z.hitFlash - dt)
            val moved = hypot(z.x - prevX, z.y - prevY)
            val walkStep = if (z.attackPhase != ZombieAttackPhase.IDLE) dt * 3.2f else if (moved > 0.08f) dt * 6.8f else dt * 1.8f
            z.walkPhase += walkStep
            advanceGuestZombieAttackVisual(z, dt)
        }

        // Локальное обновление визуальных эффектов, трассеров пуль, гранат и плавной камеры по dt (60/120 Гц)
        tickGuestVisualEffects(engine, dt)
        if (engine.status == ZombieGameStatus.RUNNING) engine.updateGrenades(dt, events = null)
        engine.tickClientPresentation(
            dt = dt,
            authoritativeElapsedSec = if (lastAppliedSnapshotT >= 0f) lastAppliedSnapshotT else null
        )

        // Формирование и отправка пакета ввода гостя (20 Гц + немедленно на дискретные действия и смену слота)
        val activeSlot = localInput?.slot ?: lp.currentSlot
        val slotChanged = lastSentSlot >= 0 && activeSlot != lastSentSlot
        if (slotChanged) {
            localSlotGraceTimer = 0.35f
        }
        val hasDiscrete = slotChanged || localPendingReload || localPendingDash || localPendingSkillQ ||
            localPendingSkillE || localPendingInteract ||
            (localInput != null && (localInput.reload || localInput.dash || localInput.skillQ || localInput.skillE || localInput.interact))

        inputAccumSec += dt
        if (inputAccumSec >= INPUT_INTERVAL_SEC || hasDiscrete) {
            inputAccumSec %= INPUT_INTERVAL_SEC
            val inp = localInput ?: ZombieClientInput(
                seq = ++inputSeq,
                x = lp.x,
                y = lp.y,
                angle = lp.angle,
                moveMag = hypot(lp.moveInputX, lp.moveInputY).coerceIn(0f, 1f),
                slot = lp.currentSlot,
                fire = lp.manualFiring || (!lp.pointerAiming && (hypot(lp.aimInputX, lp.aimInputY) > 0.30f || hasAutoAimTarget)),
                reload = localPendingReload,
                dash = localPendingDash,
                skillQ = localPendingSkillQ,
                skillE = localPendingSkillE,
                interact = localPendingInteract,
                aimDist = if (localPendingSkillE) pendingSkillDistance else 0f,
                skillAngle = if (localPendingSkillE) pendingSkillAngle else null
            )
            lastSentSlot = inp.slot
            localPendingReload = false
            localPendingDash = false
            localPendingSkillQ = false
            localPendingSkillE = false
            localPendingInteract = false
            val encoded = ZombieWireCodec.encodeClientInput(inp)
            if (hasDiscrete) {
                // Дискретные действия идут через надёжную очередь без перезаписи следующим пустым C_IN
                relay.sendPayload("host", encoded)
            } else {
                relay.sendCoalescedPayload("host", "C_IN", encoded)
            }
        }

        val outSounds = if (guestPendingSoundEvents.isEmpty()) {
            emptyList()
        } else {
            ArrayList(guestPendingSoundEvents).also { guestPendingSoundEvents.clear() }
        }
        return outSounds to false
    }

    private fun applyHostSnapshotToGuest(engine: ZombieShooterEngine, snap: ZombieHostSnapshot) {
        val isFirstSnap = lastAppliedSnapshotT < 0f
        // Отбрасываем устаревшие и дублированные снимки ДО мутации игроков, зомби и однократных событий
        if (!isFirstSnap && snap.t <= lastAppliedSnapshotT + 0.0001f) {
            return
        }

        val realSnapDt = if (isFirstSnap) SNAPSHOT_INTERVAL_SEC else (snap.t - lastAppliedSnapshotT)
        if (!isFirstSnap && lastSnapshotArrivalClockSec >= 0f) {
            val arrivalGap = (guestLocalClockSec - lastSnapshotArrivalClockSec).coerceIn(0f, 0.5f)
            val jitterSample = abs(arrivalGap - realSnapDt).coerceAtMost(0.12f)
            arrivalJitterEmaSec = arrivalJitterEmaSec * 0.78f + jitterSample * 0.22f
            adaptiveInterpDelaySec = (BASE_INTERP_DELAY_SEC + arrivalJitterEmaSec * 1.15f)
                .coerceIn(BASE_INTERP_DELAY_SEC, MAX_INTERP_DELAY_SEC)
        }
        lastSnapshotArrivalClockSec = guestLocalClockSec
        lastAppliedSnapshotT = snap.t
        if (!guestRenderClockInit) {
            guestRenderTimeSec = (snap.t - adaptiveInterpDelaySec).coerceAtLeast(0f)
            guestRenderClockInit = true
        }

        val prevWave = engine.wave
        val prevHadBoss = engine.activeBoss != null
        engine.applyClientSnapshot(
            waveNum = snap.wave,
            waveBreak = snap.waveBreak,
            nextStatus = snap.status,
            nextScore = snap.score
        ) { eng ->
            if (snap.wave > prevWave) {
                eng.setClientWaveBanner("ВОЛНА ${snap.wave}", 2.4f)
            }
            // 1. Игроки: примирение локального по следу предсказания и буфер реальных снимков для союзников
            scratchSeenPeerIds.clear()
            for (ps in snap.players) {
                scratchSeenPeerIds.add(ps.peerId)
                var p = eng.players.firstOrNull { it.peerId == ps.peerId }
                if (p == null) {
                    val peerMeta = lobbyPeers.firstOrNull { it.peerId == ps.peerId }
                    p = ZombieShooterEngine.PlayerActor(
                        index = eng.players.size,
                        peerId = ps.peerId,
                        name = peerMeta?.name ?: ps.peerId,
                        loadout = ZombieLoadout(selectedClass = ps.cls),
                        x = ps.x,
                        y = ps.y
                    ).apply {
                        maxHp = ps.maxHp.coerceAtLeast(1)
                        hp = ps.hp.coerceIn(0, maxHp)
                        maxShield = max(120, ps.shield)
                        shield = ps.shield.coerceAtLeast(0)
                    }
                    eng.players.add(p)
                }
                val prevSlot = p.currentSlot
                val prevMag = if (ps.slot in 0..2) p.magAmmo[ps.slot] else 0
                val isLocal = if (localPeerId.isNotBlank()) p.peerId == localPeerId else p.index == eng.localPlayerIndex
                if (isLocal) {
                    val directErr = hypot(ps.x - p.x, ps.y - p.y)
                    if (isFirstSnap || !p.alive || ps.downed) {
                        p.x = ps.x
                        p.y = ps.y
                        localCorrX = 0f
                        localCorrY = 0f
                        localTrail.clear()
                        localTrail.record(guestLocalClockSec, p.x, p.y)
                        if (isFirstSnap) {
                            eng.snapCameraToLocalPlayer()
                        }
                    } else {
                        val windowSec = if (localStationarySec > 0.22f) 0.04f else LOCAL_TRAIL_WINDOW_SEC
                        val reconcileDeadzone = if (localStationarySec > 0.18f) 0.4f else 3.0f
                        val trailErr = localTrail.findClosestInWindow(
                            px = ps.x,
                            py = ps.y,
                            minT = guestLocalClockSec - windowSec,
                            fallbackX = p.x,
                            fallbackY = p.y,
                            out = scratchSample
                        )
                        if (trailErr > LOCAL_RECONCILE_HARD_SNAP_DIST || directErr > LOCAL_RECONCILE_HARD_SNAP_DIST * 1.6f) {
                            p.x = ps.x
                            p.y = ps.y
                            localCorrX = 0f
                            localCorrY = 0f
                            localTrail.clear()
                            localTrail.record(guestLocalClockSec, p.x, p.y)
                        } else if (trailErr > reconcileDeadzone) {
                            localCorrX = ps.x - scratchSample.x
                            localCorrY = ps.y - scratchSample.y
                        } else if (localStationarySec > 0.18f) {
                            localCorrX = 0f
                            localCorrY = 0f
                        }
                    }
                    if (ps.downed && !p.downed) {
                        p.hurtFlash = 1.0f
                    }
                } else {
                    val track = guestPlayerTracks[ps.peerId]
                    if (track == null) {
                        p.x = ps.x
                        p.y = ps.y
                        p.angle = ps.angle
                        guestPlayerTracks[ps.peerId] = RemoteEntityTrack(snap.t, ps.x, ps.y, ps.angle)
                    } else {
                        track.pushSnapshot(
                            snapT = snap.t,
                            rawX = ps.x,
                            rawY = ps.y,
                            rawAngle = ps.angle,
                            maxSpeed = 680f,
                            renderT = guestRenderTimeSec,
                            hasRenderClock = guestRenderClockInit,
                            scratch = scratchSample
                        )
                    }
                }
                if (ps.hp < p.hp && p.hp > 0) {
                    p.hurtFlash = 0.7f
                }
                p.maxHp = ps.maxHp.coerceAtLeast(1)
                p.hp = ps.hp.coerceIn(0, p.maxHp)
                p.shield = ps.shield.coerceAtLeast(0)
                p.maxShield = max(p.maxShield, max(120, p.shield))
                p.downed = ps.downed
                p.bleedoutTimer = ps.bleedoutTimer
                p.reviveProgress = ps.reviveProgress
                if (!isLocal || localSlotGraceTimer <= 0f) {
                    p.currentSlot = ps.slot
                }
                p.reloadTimer = if (ps.reloading) max(p.reloadTimer, 0.25f) else 0f
                p.alive = ps.alive
                p.kills = ps.kills
                p.creditsEarned = ps.creditsEarned
                p.xpEarned = ps.xpEarned
                if (ps.slot in 0..2) {
                    if (prevSlot == ps.slot && prevMag > ps.magAmmo && p.alive && !p.downed) {
                        p.muzzleFlashTimer = 0.065f
                    }
                    p.magAmmo[ps.slot] = ps.magAmmo
                    p.reserveAmmo[ps.slot] = ps.reserveAmmo
                }
                p.skillQCooldown = ps.skillQCd
                p.skillECooldown = ps.skillECd
                p.apAmmoTimer = ps.apTimer
                if (ps.punchTimer > 0f && p.punchTimer <= 0.02f) {
                    p.punchTimer = ps.punchTimer
                    p.punchSide = if (p.punchSide >= 0) -1 else 1
                }
                if (!isLocal || localDashGraceTimer <= 0f || ps.dashCd > 0f) {
                    p.dashCooldownTimer = ps.dashCd
                }
            }

            // Удаляем отключившихся удалённых игроков, которых больше нет в снимке хоста
            eng.players.removeAll { it.peerId != localPeerId && it.peerId !in scratchSeenPeerIds }
            guestPlayerTracks.keys.retainAll(scratchSeenPeerIds)
            eng.players.forEachIndexed { idx, actor ->
                actor.index = idx
            }
            if (localPeerId.isNotBlank()) {
                val localIdx = eng.players.indexOfFirst { it.peerId == localPeerId }
                if (localIdx >= 0) eng.localPlayerIndex = localIdx
            }

            // 2. Снаряды, гранаты, зомби и боссы с интерполяцией по реальным снимкам
            eng.grenades.clear()
            for (g in snap.grenades) eng.grenades.add(g.copy())
            eng.bullets.clear()
            for (b in snap.bullets) {
                eng.bullets.add(
                    ZombieShooterEngine.BulletEntity(
                        x = b.x,
                        y = b.y,
                        prevX = b.x - b.vx * 0.022f,
                        prevY = b.y - b.vy * 0.022f,
                        vx = b.vx,
                        vy = b.vy,
                        damage = 0f,
                        knockback = 0f,
                        radius = b.radius,
                        pierceLeft = 0,
                        blastRadius = 0f,
                        isPlasmaBurn = false,
                        critChance = 0f,
                        canConcuss = false,
                        ownerIndex = 0,
                        color = Color(b.colorArgb),
                        life = 0.22f,
                        isArmorPiercing = b.isArmorPiercing
                    )
                )
            }
            eng.enemyProjectiles.clear()
            for (ep in snap.enemyProjectiles) {
                eng.enemyProjectiles.add(
                    ZombieShooterEngine.EnemyProjectileEntity(
                        x = ep.x,
                        y = ep.y,
                        vx = ep.vx,
                        vy = ep.vy,
                        radius = ep.radius,
                        damage = 0,
                        color = Color(ep.colorArgb),
                        leavesAcidPool = ep.leavesAcid,
                        life = 0.45f
                    )
                )
            }

            scratchExistingZombies.clear()
            for (ez in eng.zombies) scratchExistingZombies[ez.id] = ez
            scratchNextZombies.clear()
            scratchSeenZombieIds.clear()
            for (zs in snap.zombies) {
                scratchSeenZombieIds.add(zs.id)
                val existing = scratchExistingZombies[zs.id]
                val targetRadius = zs.bossType?.radius
                    ?: (zs.kind.radius * if (zs.eliteMod != ZombieEliteMod.NONE) 1.12f else 1.0f)
                if (existing != null) {
                    val dmgDelta = existing.hp - zs.hp
                    existing.maxHp = zs.maxHp.coerceAtLeast(1f)
                    existing.hp = zs.hp.coerceIn(0f, existing.maxHp)
                    val bossType = zs.bossType
                    if (bossType != null) {
                        val reachedPhase2 = existing.hp / existing.maxHp <= bossType.phase2Threshold
                        if (!existing.bossPhase2 && reachedPhase2) {
                            existing.bossPhase2 = true
                            eng.triggerClientBossPhase2Visual(existing.x, existing.y, existing.radius, bossType)
                        }
                    }
                    if (dmgDelta > 0.5f) {
                        existing.hitFlash = 0.12f
                        if (eng.particles.size < 160) {
                            repeat(3) { k ->
                                val ang = existing.angle + (k - 1) * 0.9f
                                eng.particles.add(
                                    ZombieShooterEngine.ParticleEntity(
                                        x = existing.x,
                                        y = existing.y,
                                        vx = cos(ang) * 95f,
                                        vy = sin(ang) * 95f,
                                        radius = 2.4f,
                                        color = if (existing.kind == ZombieKind.BLOATER || existing.kind == ZombieKind.SPITTER) Color(0xFF839B30) else Color(0xFF991B1B),
                                        life = 0.22f,
                                        maxLife = 0.22f
                                    )
                                )
                            }
                        }
                    }
                    val newlyLost = zs.limbFlags and existing.limbFlags.inv()
                    existing.limbFlags = zs.limbFlags
                    if (newlyLost != 0) {
                        val perp = if ((newlyLost and ZombieShooterEngine.LIMB_LEFT_ARM_LOST) != 0) -1f else 1f
                        val gKind = if ((newlyLost and ZombieShooterEngine.LIMB_ARMOR_DAMAGED) != 0 &&
                            (newlyLost and (ZombieShooterEngine.LIMB_LEFT_ARM_LOST or ZombieShooterEngine.LIMB_RIGHT_ARM_LOST)) == 0
                        ) ZombieShooterEngine.ZombieGibKind.SHIELD_SHARD else ZombieShooterEngine.ZombieGibKind.ARM
                        eng.spawnSeveredGib(
                            x = existing.x,
                            y = existing.y,
                            dirX = -sin(existing.angle) * perp,
                            dirY = cos(existing.angle) * perp,
                            kind = gKind,
                            zKind = existing.kind,
                            bossType = existing.bossType,
                            zRadius = existing.radius
                        )
                    }
                    syncGuestZombieAttackFromSnapshot(existing, zs, isStaleOrDuplicateSnap = false)
                    scratchNextZombies.add(existing)

                    val track = guestZombieTracks[zs.id]
                    if (track == null) {
                        guestZombieTracks[zs.id] = RemoteEntityTrack(snap.t, zs.x, zs.y, zs.angle)
                    } else {
                        track.pushSnapshot(
                            snapT = snap.t,
                            rawX = zs.x,
                            rawY = zs.y,
                            rawAngle = zs.angle,
                            maxSpeed = 520f,
                            renderT = guestRenderTimeSec,
                            hasRenderClock = guestRenderClockInit,
                            scratch = scratchSample
                        )
                    }
                } else {
                    val createdMaxHp = zs.maxHp.coerceAtLeast(1f)
                    val createdHp = zs.hp.coerceIn(0f, createdMaxHp)
                    val created = ZombieShooterEngine.ZombieEntity(
                        id = zs.id,
                        x = zs.x,
                        y = zs.y,
                        angle = zs.angle,
                        kind = zs.kind,
                        bossType = zs.bossType,
                        eliteMod = zs.eliteMod,
                        hp = createdHp,
                        maxHp = createdMaxHp,
                        baseSpeed = zs.bossType?.baseSpeed ?: zs.kind.baseSpeed,
                        radius = targetRadius,
                        bossPhase2 = zs.bossType != null && (createdHp / createdMaxHp <= zs.bossType.phase2Threshold),
                        limbFlags = zs.limbFlags
                    )
                    syncGuestZombieAttackFromSnapshot(created, zs, isStaleOrDuplicateSnap = false)
                    scratchNextZombies.add(created)
                    guestZombieTracks[zs.id] = RemoteEntityTrack(snap.t, zs.x, zs.y, zs.angle)
                }
            }
            eng.zombies.clear()
            eng.zombies.addAll(scratchNextZombies)
            guestZombieTracks.keys.retainAll(scratchSeenZombieIds)
            val newBoss = eng.activeBoss
            if (!prevHadBoss && newBoss != null) {
                eng.setClientWaveBanner("БОСС: ${newBoss.bossType?.title ?: "ОМЕГА"}", 2.8f)
            }

            // 3. Лут, турели, поля, бочки и кислотные лужи
            eng.pickups.clear()
            for (pk in snap.pickups) {
                eng.pickups.add(ZombieShooterEngine.PickupEntity(pk.id, pk.x, pk.y, pk.kind))
            }

            eng.activeTurrets.clear()
            for (t in snap.turrets) {
                eng.activeTurrets.add(
                    ZombieShooterEngine.ActiveTurretEntity(
                        x = t.x, y = t.y, angle = t.angle,
                        life = t.life, maxLife = t.maxLife,
                        damage = 22f, ownerIndex = 0
                    )
                )
            }

            eng.activeFields.clear()
            for (f in snap.fields) {
                eng.activeFields.add(
                    ZombieShooterEngine.ActiveFieldEntity(
                        kind = f.kind, x = f.x, y = f.y,
                        radius = f.radius, life = f.life, maxLife = f.maxLife,
                        ownerIndex = 0
                    )
                )
            }

            scratchBarrelById.clear()
            for (bs in snap.barrels) scratchBarrelById[bs.id] = bs
            for (b in eng.barrels) {
                val bs = scratchBarrelById[b.id] ?: continue
                if (b.intact && !bs.intact) {
                    if (eng.shockwaves.size < 20) {
                        val color = if (b.kind == ZombieBarrelKind.CRYO) Color(0xFF38BDF8) else Color(0xFFFF6B35)
                        eng.shockwaves.add(ZombieShooterEngine.ShockwaveEntity(b.x, b.y, 115f, 0.34f, 0.34f, color))
                    }
                }
                b.intact = bs.intact
                b.hp = bs.hp
            }

            // The guest already advances the pool clock each frame. Correct small packet jitter
            // gradually and never rewind a puddle. A large jump means a new pool or a long gap.
            val oldPools = if (eng.hazardPools.isEmpty()) emptyList() else eng.hazardPools.toList()
            eng.hazardPools.clear()
            for (h in snap.hazards) {
                val prev = oldPools.firstOrNull {
                    it.kind == h.kind && it.x == h.x && it.y == h.y && it.radius == h.radius &&
                        it.maxLife == h.maxLife && abs(it.life - h.life) < .18f
                }
                val remaining = if (prev == null) h.life else min(prev.life, prev.life + (h.life - prev.life) * .28f)
                eng.hazardPools.add(
                    ZombieShooterEngine.HazardPoolEntity(
                        kind = h.kind, x = h.x, y = h.y,
                        radius = h.radius, life = remaining, maxLife = h.maxLife,
                        dps = 12f
                    )
                )
            }

            // 4. Непропускаемые дискретные события FX/SFX
            // Визуальные эффекты (включая брызги при убийстве и массовые взрывы) полностью отделены
            // от очереди звуков и срабатывают даже при выключенном звуке или переполнении лимита SFX.
            scratchMatchedDeadIds.clear()
            var killCountInSnap = 0
            for (ev in snap.events) {
                if (ev.kind == ZombieSoundEvent.KILL.name) killCountInSnap++
            }
            val killSplashDensity = if (killCountInSnap >= 5) {
                (160f / (killCountInSnap * 22f)).coerceIn(0.45f, 1f)
            } else {
                1f
            }
            for (ev in snap.events) {
                if (ev.kind == "CASE_DROP") {
                    val parts = ev.text.split('|')
                    val grantId = parts.getOrNull(0)?.trim().orEmpty()
                    val bossType = ZombieBossType.fromNameOrNull(parts.getOrNull(1)) ?: ZombieBossType.SCAVENGER_BRUTE
                    val waveNum = parts.getOrNull(2)?.toIntOrNull() ?: snap.wave
                    val tier = ZombieCaseTier.entries.getOrNull(ev.arg)
                        ?: ZombieCaseTier.forBoss(bossType, waveNum, selectedDifficulty)
                    if (grantId.isNotEmpty()) {
                        val added = eng.recordBossCaseDrop(
                            grantId = grantId,
                            tier = tier,
                            bossType = bossType,
                            waveNum = waveNum,
                            x = ev.x,
                            y = ev.y,
                            emitNetEvent = false
                        )
                        if (added && guestPendingSoundEvents.size < 24) {
                            guestPendingSoundEvents.add(ZombieSoundEvent.PICKUP)
                        }
                    }
                    continue
                }
                val soundEv = ZombieSoundEvent.entries.firstOrNull { it.name == ev.kind } ?: continue
                when (soundEv) {
                    ZombieSoundEvent.EXPLOSION -> {
                        eng.spawnVisualExplosion(ev.x, ev.y, ZombieShooterEngine.FragGrenade.RADIUS, Color(0xFFFF6A1A), isHeavyGrenade = true, applyCameraImpact = true)
                    }
                    ZombieSoundEvent.SHOT_ROCKET -> {
                        if (eng.shockwaves.size < 20) {
                            eng.shockwaves.add(ZombieShooterEngine.ShockwaveEntity(ev.x, ev.y, 90f, 0.30f, 0.30f, Color(0xFFFF6B35)))
                        }
                    }
                    ZombieSoundEvent.DISMEMBER -> {
                        eng.spawnSeveredGib(ev.x, ev.y, 0f, 0f, ZombieShooterEngine.ZombieGibKind.CHUNK, ZombieKind.SHAMBLER, null, 15f, 1.1f)
                    }
                    ZombieSoundEvent.KILL -> {
                        var bestDead: ZombieShooterEngine.ZombieEntity? = null
                        var bestDist = 76f
                        for ((deadId, candidate) in scratchExistingZombies) {
                            if (deadId in scratchSeenZombieIds || deadId in scratchMatchedDeadIds) continue
                            val d = hypot(candidate.x - ev.x, candidate.y - ev.y)
                            if (d <= bestDist) {
                                bestDist = d
                                bestDead = candidate
                            }
                        }
                        if (bestDead != null) {
                            scratchMatchedDeadIds.add(bestDead.id)
                            eng.spawnClientZombieDeathSplash(ev.x, ev.y, bestDead.kind, bestDead.bossType, bestDead.radius, killSplashDensity)
                        } else {
                            eng.spawnClientZombieDeathSplash(ev.x, ev.y, null, null, 15f, killSplashDensity)
                        }
                    }
                    ZombieSoundEvent.REVIVE -> {
                        if (eng.shockwaves.size < 20) {
                            eng.shockwaves.add(ZombieShooterEngine.ShockwaveEntity(ev.x, ev.y, 90f, 0.34f, 0.34f, Color(0xFF2EE59D)))
                        }
                    }
                    else -> Unit
                }
                if (guestPendingSoundEvents.size < 24) {
                    guestPendingSoundEvents.add(soundEv)
                }
            }
        }
    }

    // ==================== Вспомогательные методы ====================

    private fun phaseDurationFor(kind: ZombieAttackKind, phase: ZombieAttackPhase): Float {
        val spec = ZombieShooterEngine.attackSpecFor(kind)
        return when (phase) {
            ZombieAttackPhase.WINDUP -> spec.windupSec
            ZombieAttackPhase.STRIKE -> spec.strikeSec
            ZombieAttackPhase.RECOVERY -> spec.recoverySec
            ZombieAttackPhase.IDLE -> 0f
        }
    }

    private fun syncGuestZombieAttackFromSnapshot(
        z: ZombieShooterEngine.ZombieEntity,
        zs: ZombieNetZombieSnap,
        isStaleOrDuplicateSnap: Boolean
    ) {
        if (zs.attackPhase == ZombieAttackPhase.IDLE || zs.attackKind == ZombieAttackKind.NONE) {
            // Если хост прервал замах (стан/сброс) в более свежем снимке — мягко гасим замах на госте,
            // но уже начавшийся удар/возврат даём плавно доиграть по локальному dt.
            if (!isStaleOrDuplicateSnap && z.attackPhase == ZombieAttackPhase.WINDUP) {
                z.attackPhase = ZombieAttackPhase.IDLE
                z.attackKind = ZombieAttackKind.NONE
                z.attackTimer = 0f
                z.attackPhaseDuration = 0f
            }
            return
        }
        if (zs.attackCycleId > z.attackCycleId) {
            z.attackCycleId = zs.attackCycleId
            z.attackKind = zs.attackKind
            z.attackSide = zs.attackSide
            z.attackPhase = zs.attackPhase
            z.attackPhaseDuration = phaseDurationFor(zs.attackKind, zs.attackPhase)
            z.attackTimer = zs.attackTimer.coerceIn(0f, z.attackPhaseDuration.coerceAtLeast(0.01f))
            z.attackDirX = cos(zs.angle)
            z.attackDirY = sin(zs.angle)
        } else if (zs.attackCycleId == z.attackCycleId) {
            if (isStaleOrDuplicateSnap) return
            if (zs.attackPhase.ordinal > z.attackPhase.ordinal) {
                z.attackKind = zs.attackKind
                z.attackSide = zs.attackSide
                z.attackPhase = zs.attackPhase
                z.attackPhaseDuration = phaseDurationFor(zs.attackKind, zs.attackPhase)
                z.attackTimer = zs.attackTimer.coerceIn(0f, z.attackPhaseDuration.coerceAtLeast(0.01f))
                z.attackDirX = cos(zs.angle)
                z.attackDirY = sin(zs.angle)
            } else if (zs.attackPhase == z.attackPhase && zs.attackTimer > z.attackTimer) {
                z.attackTimer = zs.attackTimer.coerceIn(0f, z.attackPhaseDuration.coerceAtLeast(0.01f))
            }
        }
    }

    private fun advanceGuestZombieAttackVisual(z: ZombieShooterEngine.ZombieEntity, dt: Float) {
        if (z.attackPhase == ZombieAttackPhase.IDLE || z.attackKind == ZombieAttackKind.NONE) return
        val spec = ZombieShooterEngine.attackSpecFor(z.attackKind)
        val frenzyRate = if (z.eliteMod == ZombieEliteMod.FRENZIED) 1.12f else 1.0f
        var rem = dt * frenzyRate
        var guard = 0
        while (rem > 1e-5f && z.attackPhase != ZombieAttackPhase.IDLE && guard++ < 4) {
            val dur = z.attackPhaseDuration.coerceAtLeast(0.01f)
            val left = dur - z.attackTimer
            if (rem < left) {
                z.attackTimer += rem
                rem = 0f
            } else {
                rem -= left
                when (z.attackPhase) {
                    ZombieAttackPhase.WINDUP -> {
                        z.attackPhase = ZombieAttackPhase.STRIKE
                        z.attackTimer = 0f
                        z.attackPhaseDuration = spec.strikeSec.coerceAtLeast(0.01f)
                    }
                    ZombieAttackPhase.STRIKE -> {
                        z.attackPhase = ZombieAttackPhase.RECOVERY
                        z.attackTimer = 0f
                        z.attackPhaseDuration = spec.recoverySec.coerceAtLeast(0.01f)
                    }
                    ZombieAttackPhase.RECOVERY -> {
                        z.attackPhase = ZombieAttackPhase.IDLE
                        z.attackKind = ZombieAttackKind.NONE
                        z.attackTimer = 0f
                        z.attackPhaseDuration = 0f
                    }
                    ZombieAttackPhase.IDLE -> rem = 0f
                }
            }
        }
    }

    private fun configureGuestEngine(engine: ZombieShooterEngine, start: ZombieMatchStart) {
        val myId = localPeerId.ifEmpty { "g1" }
        val myName = localProfile.playerName.ifBlank { localName }
        val remotes = lobbyPeers
            .filter { it.peerId != myId }
            .map { peer ->
                ZombieShooterEngine.RemotePlayerInit(
                    peerId = peer.peerId,
                    name = peer.name,
                    loadout = buildRemoteLoadout(peer)
                )
            }
        resetGuestSmoothingState()

        engine.configureMatch(
            location = start.location,
            difficulty = start.difficulty,
            seed = start.seed,
            localLoadout = localProfile.toLoadout(),
            localName = myName,
            localPeerId = myId,
            remotePlayers = remotes,
            isCoop = true,
            authoritativeHost = false
        )
    }

    private fun buildHostSnapshot(engine: ZombieShooterEngine): ZombieHostSnapshot {
        val playerSnaps = engine.players.map { p ->
            val slot = p.currentSlot.coerceIn(0, 2)
            ZombieNetPlayerSnap(
                peerId = p.peerId,
                x = p.x,
                y = p.y,
                angle = p.angle,
                hp = p.hp,
                maxHp = p.maxHp,
                shield = p.shield,
                downed = p.downed,
                bleedoutTimer = p.bleedoutTimer,
                reviveProgress = p.reviveProgress,
                slot = slot,
                reloading = p.reloadTimer > 0f,
                alive = p.alive,
                kills = p.kills,
                creditsEarned = p.creditsEarned,
                cls = p.loadout.selectedClass,
                magAmmo = p.magAmmo.getOrElse(slot) { 0 },
                reserveAmmo = p.reserveAmmo.getOrElse(slot) { -1 },
                xpEarned = p.xpEarned,
                skillQCd = p.skillQCooldown,
                skillECd = p.skillECooldown,
                dashCd = p.dashCooldownTimer,
                apTimer = p.apAmmoTimer,
                punchTimer = p.punchTimer
            )
        }
        val zombieSnaps = engine.zombies.map { z ->
            ZombieNetZombieSnap(
                id = z.id,
                kind = z.kind,
                x = z.x,
                y = z.y,
                angle = z.angle,
                hp = z.hp,
                maxHp = z.maxHp,
                bossType = z.bossType,
                eliteMod = z.eliteMod,
                attackPhase = z.attackPhase,
                attackKind = z.attackKind,
                attackCycleId = z.attackCycleId,
                attackSide = z.attackSide,
                attackTimer = z.attackTimer,
                limbFlags = z.limbFlags
            )
        }
        val pickupSnaps = engine.pickups.map { pk ->
            ZombieNetPickupSnap(pk.id, pk.kind, pk.x, pk.y)
        }
        val turretSnaps = engine.activeTurrets.map { t ->
            ZombieNetTurretSnap(t.x, t.y, t.angle, t.life, t.maxLife)
        }
        val fieldSnaps = engine.activeFields.map { f ->
            ZombieNetFieldSnap(f.kind, f.x, f.y, f.radius, f.life, f.maxLife)
        }
        val barrelSnaps = engine.barrels.map { b ->
            ZombieNetBarrelSnap(b.id, b.intact, b.hp)
        }
        val hazardSnaps = engine.hazardPools.map { h ->
            ZombieNetHazardSnap(h.kind, h.x, h.y, h.radius, h.life, h.maxLife)
        }
        val bulletSnaps = engine.bullets.take(24).map { b ->
            ZombieNetBulletSnap(b.x, b.y, b.vx, b.vy, b.radius, b.color.toArgb(), b.isArmorPiercing)
        }
        val enemyProjSnaps = engine.enemyProjectiles.take(16).map { ep ->
            ZombieNetEnemyProjSnap(ep.x, ep.y, ep.vx, ep.vy, ep.radius, ep.leavesAcidPool, ep.color.toArgb())
        }
        return ZombieHostSnapshot(
            t = engine.elapsedSec,
            wave = engine.wave,
            waveBreak = engine.waveBreakTimer,
            status = engine.status,
            score = engine.score,
            players = playerSnaps,
            zombies = zombieSnaps,
            pickups = pickupSnaps,
            turrets = turretSnaps,
            fields = fieldSnaps,
            barrels = barrelSnaps,
            hazards = hazardSnaps,
            events = ArrayList(hostPendingEvents),
            grenades = engine.grenades.map { it.copy() },
            bullets = bulletSnaps,
            enemyProjectiles = enemyProjSnaps
        )
    }

    private fun buildLocalMatchEndFromEngine(): ZombieMatchEnd? = synchronized(engineLock) {
        val eng = boundEngine ?: return null
        val statsCopy = eng.players.toList().map { p ->
            ZombiePlayerMatchStat(
                peerId = p.peerId,
                name = p.name,
                cls = p.loadout.selectedClass,
                kills = p.kills,
                crits = p.crits,
                creditsEarned = p.creditsEarned,
                xpEarned = p.xpEarned
            )
        }
        ZombieMatchEnd(
            win = false,
            wave = eng.wave,
            score = eng.score,
            stats = statsCopy
        )
    }

    private fun buildLocalLobbyPeer(ready: Boolean, hostFlag: Boolean): ZombieLobbyPeer {
        val slots = ZombiePlayerProfile.normalizeEquippedSlots(
            raw = localProfile.equippedWeapons,
            unlocked = localProfile.unlockedWeapons,
            cls = localProfile.selectedClass,
            autoFillCompatible = false
        )
        val armors = ZombieArmorSlot.entries.mapNotNull { slot ->
            localProfile.equippedArmor[slot]?.takeIf { it in localProfile.unlockedArmors && it.slot == slot }
        }
        return ZombieLobbyPeer(
            peerId = localPeerId.ifEmpty { if (hostFlag) "host" else "g1" },
            name = localProfile.playerName.ifBlank { localName }.take(20),
            cls = localProfile.selectedClass,
            level = localProfile.level,
            weapon = slots.getOrNull(0),
            ready = ready,
            isHost = hostFlag,
            weapon2 = slots.getOrNull(1),
            needsStarter = localProfile.needsStarterCase(),
            weapon3 = slots.getOrNull(2),
            armors = armors
        )
    }

    private fun buildLocalHello(): ZombieLobbyHello {
        val peer = buildLocalLobbyPeer(ready = localReady, hostFlag = isHost)
        return ZombieLobbyHello(
            peerId = peer.peerId,
            name = peer.name,
            cls = peer.cls,
            level = peer.level,
            weaponId = peer.weapon?.name ?: "",
            ready = peer.ready,
            weapon2Id = peer.weapon2?.name ?: "",
            needsStarter = peer.needsStarter,
            weapon3Id = peer.weapon3?.name ?: "",
            armorIds = peer.armors.map { it.name }
        )
    }

    private fun buildCurrentLobbyState(started: Boolean): ZombieLobbyState = ZombieLobbyState(
        location = selectedLocation,
        difficulty = selectedDifficulty,
        started = started,
        players = lobbyPeers
    )

    private fun buildRemoteLoadout(peer: ZombieLobbyPeer): ZombieLoadout = ZombieLoadout(
        selectedClass = peer.cls,
        needsStarter = peer.needsStarter,
        equippedWeapons = listOf(peer.weapon, peer.weapon2, peer.weapon3),
        equippedArmor = peer.armors.associateBy { it.slot }
    ).normalizedForClass()

    private fun tickGuestVisualEffects(engine: ZombieShooterEngine, dt: Float) {
        for (i in engine.bullets.indices.reversed()) {
            val b = engine.bullets[i]
            b.prevX = b.x
            b.prevY = b.y
            b.x += b.vx * dt
            b.y += b.vy * dt
            b.life -= dt
            val outOfBounds = b.x < 0f || b.x > ZombieShooterEngine.WORLD_W || b.y < 0f || b.y > ZombieShooterEngine.WORLD_H
            val hitWall = !outOfBounds && engine.mapLayout.obstacles.any { obs ->
                obs.blocksBullets && b.x >= obs.x && b.x <= obs.x + obs.w && b.y >= obs.y && b.y <= obs.y + obs.h
            }
            if (b.life <= 0f || outOfBounds || hitWall) {
                engine.bullets.removeAt(i)
            }
        }
        for (i in engine.enemyProjectiles.indices.reversed()) {
            val ep = engine.enemyProjectiles[i]
            ep.x += ep.vx * dt
            ep.y += ep.vy * dt
            ep.life -= dt
            val outOfBounds = ep.x < 0f || ep.x > ZombieShooterEngine.WORLD_W || ep.y < 0f || ep.y > ZombieShooterEngine.WORLD_H
            if (ep.life <= 0f || outOfBounds) {
                engine.enemyProjectiles.removeAt(i)
            }
        }
        for (i in engine.particles.indices.reversed()) {
            val p = engine.particles[i]
            p.life -= dt
            if (p.life <= 0f) engine.particles.removeAt(i) else {
                p.x += p.vx * dt
                p.y += p.vy * dt
            }
        }
        for (i in engine.shockwaves.indices.reversed()) {
            engine.shockwaves[i].life -= dt
            if (engine.shockwaves[i].life <= 0f) engine.shockwaves.removeAt(i)
        }
        for (i in engine.decals.indices.reversed()) {
            engine.decals[i].life -= dt
            if (engine.decals[i].life <= 0f) engine.decals.removeAt(i)
        }
        for (i in engine.hazardPools.indices.reversed()) {
            engine.hazardPools[i].life = max(0f, engine.hazardPools[i].life - dt)
        }
        for (i in engine.gibs.indices.reversed()) {
            val g = engine.gibs[i]
            g.life -= dt
            if (g.life <= 0f) engine.gibs.removeAt(i) else if (!g.settled) {
                g.x = (g.x + g.vx * dt).coerceIn(8f, ZombieShooterEngine.WORLD_W - 8f)
                g.y = (g.y + g.vy * dt).coerceIn(8f, ZombieShooterEngine.WORLD_H - 8f)
                g.vz -= 520f * dt
                g.height += g.vz * dt
                g.angle += g.angularVel * dt
                if (g.height <= 0f) {
                    g.height = 0f
                    if (kotlin.math.abs(g.vz) > 48f) {
                        g.vz = -g.vz * 0.30f
                        g.vx *= 0.56f
                        g.vy *= 0.56f
                    } else {
                        g.settled = true
                    }
                }
            }
        }
        for (i in engine.explosions.indices.reversed()) {
            engine.explosions[i].age += dt
            if (engine.explosions[i].age >= engine.explosions[i].duration) engine.explosions.removeAt(i)
        }
        for (i in engine.popups.indices.reversed()) {
            val pop = engine.popups[i]
            pop.life -= dt
            pop.y -= 32f * dt
            if (pop.life <= 0f) engine.popups.removeAt(i)
        }
        for (i in engine.players.indices) {
            val p = engine.players[i]
            p.hurtFlash = max(0f, p.hurtFlash - dt * 2.8f)
            p.muzzleFlashTimer = max(0f, p.muzzleFlashTimer - dt)
        }
    }

    private fun resolveCircleObstacles(
        cx: Float,
        cy: Float,
        radius: Float,
        obstacles: List<ZombieMapObstacle>
    ): Pair<Float, Float> {
        var rx = cx
        var ry = cy
        for (obs in obstacles) {
            val closestX = rx.coerceIn(obs.x, obs.x + obs.w)
            val closestY = ry.coerceIn(obs.y, obs.y + obs.h)
            val dx = rx - closestX
            val dy = ry - closestY
            val distSq = dx * dx + dy * dy
            if (distSq < radius * radius && distSq > 0.0001f) {
                val dist = kotlin.math.sqrt(distSq)
                val push = radius - dist
                rx += (dx / dist) * push
                ry += (dy / dist) * push
            }
        }
        return rx.coerceIn(radius + 8f, ZombieShooterEngine.WORLD_W - radius - 8f) to
            ry.coerceIn(radius + 8f, ZombieShooterEngine.WORLD_H - radius - 8f)
    }
}
