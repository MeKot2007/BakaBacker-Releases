package com.myplayer.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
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
    val weaponId: String,
    val ready: Boolean,
    val weapon2Id: String = ""
)

data class ZombieLobbyPeer(
    val peerId: String,
    val name: String,
    val cls: ZombieClass,
    val level: Int,
    val weapon: ZombieWeaponDef,
    val ready: Boolean = false,
    val isHost: Boolean = false,
    val weapon2: ZombieWeaponDef = ZombieWeaponDef.STRIPPER_SHOTGUN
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
    val reserveAmmo: Int = -1,
    val xpEarned: Int = 0,
    val skillQCd: Float = 0f,
    val skillECd: Float = 0f,
    val dashCd: Float = 0f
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
    val attackTimer: Float = 0f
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
    val grenades: List<ZombieShooterEngine.FragGrenade> = emptyList()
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
    private const val MAX_EVENTS_PER_SNAP = 48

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
        .apply { if (msg.weapon2Id.isNotBlank()) put("wpn2", msg.weapon2Id) }
        .toString()

    fun decodeHello(raw: String): ZombieLobbyHello? = runCatching {
        val obj = JSONObject(raw)
        if (obj.optString("k") != "L_HELLO") return null
        ZombieLobbyHello(
            peerId = obj.optString("p"),
            name = obj.optString("name", "Игрок").take(20).ifEmpty { "Игрок" },
            cls = ZombieClass.fromName(obj.optString("cls")),
            level = obj.optInt("lvl", 1).coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL),
            weaponId = obj.optString("wpn", ZombieWeaponDef.HVM_001_PISTOL.name),
            ready = obj.optBoolean("ready", false),
            weapon2Id = obj.optString("wpn2", "")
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
                        .put("wpn", p.weapon.name)
                        .put("wpn2", p.weapon2.name)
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
                val wpn2Raw = item.optString("wpn2", "")
                val wpn2 = if (wpn2Raw.isNotBlank()) ZombieWeaponDef.fromName(wpn2Raw) else ZombieWeaponDef.STRIPPER_SHOTGUN
                add(
                    ZombieLobbyPeer(
                        peerId = pid,
                        name = item.optString("name", "Игрок").take(20).ifEmpty { "Игрок" },
                        cls = ZombieClass.fromName(item.optString("cls")),
                        level = item.optInt("lvl", 1).coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL),
                        weapon = ZombieWeaponDef.fromName(item.optString("wpn")),
                        ready = item.optBoolean("ready", false),
                        isHost = item.optBoolean("host", pid == "host"),
                        weapon2 = wpn2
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
                    if (z.attackPhase != ZombieAttackPhase.IDLE && z.attackKind != ZombieAttackKind.NONE) {
                        put(z.attackPhase.ordinal)
                        put(z.attackKind.ordinal)
                        put(z.attackCycleId)
                        put(z.attackSide)
                        put(r2(z.attackTimer))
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
        put("ev", JSONArray().apply {
            snap.events.take(MAX_EVENTS_PER_SNAP).forEach { e ->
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
                        dashCd = optFiniteFloat(a, 21, 0f)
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
                        attackTimer = atkTimer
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
            grenades = grenades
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

class ZombieCoopSession(
    val relay: OnlineRelayClient = OnlineRelayClient(OnlineServerConfig.serverAddress)
) {
    constructor(serverAddress: String) : this(OnlineRelayClient(serverAddress))

    companion object {
        private const val SNAPSHOT_INTERVAL_SEC = 0.05f // 20 Hz
        private const val INPUT_INTERVAL_SEC = 0.05f // 20 Hz
        private const val INTERP_TIME_CONST_SEC = 0.055f
        private const val MAX_EXTRAPOLATION_SEC = 0.120f
        private const val RECONCILE_SNAP_DIST = 45f
        private const val HOST_STALE_TIMEOUT_SEC = 6.0f
    }

    private enum class PendingAction { NONE, BROWSE, CREATE, JOIN }

    private data class RemoteZombieInterp(
        val id: Int,
        var targetX: Float,
        var targetY: Float,
        var vx: Float,
        var vy: Float,
        var targetAngle: Float,
        var ageSec: Float = 0f
    )

    private data class RemotePlayerInterp(
        val peerId: String,
        var targetX: Float,
        var targetY: Float,
        var vx: Float,
        var vy: Float,
        var targetAngle: Float,
        var ageSec: Float = 0f
    )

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

    private var callbacksAttached = false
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

    // Буферы интерполяции на стороне гостя
    private val guestZombieTargets = HashMap<Int, RemoteZombieInterp>()
    private val guestPlayerTargets = HashMap<String, RemotePlayerInterp>()
    private val guestPendingSoundEvents = ArrayList<ZombieSoundEvent>(16)

    private fun ensureCallbacksAttached() {
        if (callbacksAttached) return
        callbacksAttached = true

        relay.onConnected = {
            val actionToRun: PendingAction
            val codeToJoin: String
            val maxP: Int
            val pub: Boolean
            val pName: String
            val tok: String
            synchronized(stateLock) {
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
                PendingAction.CREATE -> relay.createRoom("ZOMBIE", pName, maxP, pub, tok)
                PendingAction.JOIN -> relay.joinRoom(codeToJoin, "ZOMBIE", pName, tok)
                PendingAction.BROWSE, PendingAction.NONE -> relay.requestRoomList("ZOMBIE")
            }
        }

        relay.onRoomsList = { list ->
            synchronized(stateLock) {
                rooms = list
            }
        }

        relay.onRoomCreated = { code, peerId, _, _ ->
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

        relay.onRoomJoined = { code, peerId, hostName, _, _ ->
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
                            weapon = ZombieWeaponDef.HVM_001_PISTOL,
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
            relay.sendPayload("host", helloJson)
        }

        relay.onRoomRoster = { roster ->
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
                            weapon = ZombieWeaponDef.HVM_001_PISTOL,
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

        relay.onPeerJoined = { peerId, name, _, _ ->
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
                            weapon = ZombieWeaponDef.HVM_001_PISTOL,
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
            stateJsonToBroadcast?.let { relay.sendPayload("all", it) }
        }

        relay.onPeerLeft = { peerId, name, _ ->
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
            stateJsonToBroadcast?.let { relay.sendPayload("all", it) }
            incomingQueue.add {
                boundEngine?.removePlayerByPeerId(peerId)
                guestPlayerTargets.remove(peerId)
            }
        }

        relay.onRoomClosed = { _ ->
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

        relay.onMessage = { from, dataLine ->
            handleWireMessage(from, dataLine)
        }

        relay.onError = { code, expectedGame ->
            val localized = OnlineServerConfig.localizedError(code, expectedGame)
            synchronized(stateLock) {
                errorText = localized
                if (phase == ZombieCoopPhase.CONNECTING) {
                    phase = ZombieCoopPhase.BROWSING
                }
            }
        }

        relay.onDisconnected = { reason ->
            val summary = buildLocalMatchEndFromEngine()
            synchronized(stateLock) {
                if (phase == ZombieCoopPhase.IN_MATCH && !isHost) {
                    if (summary != null && matchEndSummary == null) {
                        matchEndSummary = summary
                    }
                    phase = ZombieCoopPhase.CONNECTION_LOST
                    statusBanner = "Потеряна связь с хостом"
                } else if (phase != ZombieCoopPhase.HOST_LEFT) {
                    phase = ZombieCoopPhase.DISCONNECTED
                    errorText = reason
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
                    val wpn2 = if (hello.weapon2Id.isNotBlank()) {
                        ZombieWeaponDef.fromName(hello.weapon2Id)
                    } else {
                        ZombieWeaponDef.STRIPPER_SHOTGUN
                    }
                    val peerEntry = ZombieLobbyPeer(
                        peerId = senderId,
                        name = hello.name.trim().take(20).ifEmpty { "Игрок" },
                        cls = hello.cls,
                        level = hello.level,
                        weapon = ZombieWeaponDef.fromName(hello.weaponId),
                        ready = hello.ready,
                        isHost = senderId == "host",
                        weapon2 = wpn2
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
        ensureCallbacksAttached()
        synchronized(stateLock) {
            this.localName = playerName.trim().take(20).ifEmpty { "Игрок" }
            this.authToken = authToken
            errorText = null
            statusBanner = null
            if (relay.isConnected()) {
                phase = ZombieCoopPhase.BROWSING
                pendingAction = PendingAction.NONE
            } else {
                phase = ZombieCoopPhase.CONNECTING
                if (pendingAction == PendingAction.NONE) {
                    pendingAction = PendingAction.BROWSE
                }
            }
        }
        if (relay.isConnected()) {
            relay.requestRoomList("ZOMBIE")
        } else {
            relay.connectAsync()
        }
    }

    fun refreshRooms() {
        ensureCallbacksAttached()
        if (relay.isConnected()) {
            relay.requestRoomList("ZOMBIE")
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
        ensureCallbacksAttached()
        val cappedPlayers = maxPlayers.coerceIn(2, 4)
        synchronized(stateLock) {
            selectedLocation = location
            selectedDifficulty = difficulty
            errorText = null
            statusBanner = null
            matchEndSummary = null
            pendingMaxPlayers = cappedPlayers
            pendingIsPublic = isPublic
        }
        if (relay.isConnected()) {
            relay.createRoom("ZOMBIE", localName, cappedPlayers, isPublic, authToken)
        } else {
            synchronized(stateLock) {
                pendingAction = PendingAction.CREATE
            }
            connect(localName, authToken)
        }
    }

    fun joinRoom(code: String) {
        ensureCallbacksAttached()
        val cleanCode = code.trim()
        synchronized(stateLock) {
            errorText = null
            statusBanner = null
            matchEndSummary = null
            pendingJoinCode = cleanCode
        }
        if (relay.isConnected()) {
            relay.joinRoom(cleanCode, "ZOMBIE", localName, authToken)
        } else {
            synchronized(stateLock) {
                pendingAction = PendingAction.JOIN
            }
            connect(localName, authToken)
        }
    }

    fun leaveRoom() {
        if (relay.isConnected()) {
            relay.leaveRoom()
        }
        synchronized(stateLock) {
            roomCode = ""
            isHost = false
            lobbyPeers = emptyList()
            pendingMatchStart = null
            hostGuestInputs.clear()
            hostPendingEvents.clear()
            guestZombieTargets.clear()
            guestPlayerTargets.clear()
            guestPendingSoundEvents.clear()
            lastSentSlot = -1
            localSlotGraceTimer = 0f
            statusBanner = null
            if (relay.isConnected()) {
                phase = ZombieCoopPhase.BROWSING
            } else {
                phase = ZombieCoopPhase.DISCONNECTED
            }
        }
        if (relay.isConnected()) {
            relay.requestRoomList("ZOMBIE")
        }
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

    fun disconnect() {
        relay.close(sendLeave = true)
        synchronized(stateLock) {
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
            guestZombieTargets.clear()
            guestPlayerTargets.clear()
            guestPendingSoundEvents.clear()
            lastSentSlot = -1
            localSlotGraceTimer = 0f
            lastAppliedSnapshotT = -1f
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
        interact: Boolean = false
    ) {
        if (reload) localPendingReload = true
        if (dash) localPendingDash = true
        if (skillQ) localPendingSkillQ = true
        if (skillE) {
            localPendingSkillE = true
            val p = boundEngine?.localPlayer
            pendingSkillDistance = 0f
            pendingSkillAngle = null
            if (p != null && p.hasAimTarget) {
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
                if (hostPendingEvents.size < 64) {
                    hostPendingEvents.add(ZombieNetEvent(ev.kind, ev.x, ev.y, ev.arg, ev.text))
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
        if (timeSinceLastSnapshotSec > HOST_STALE_TIMEOUT_SEC) {
            return emptyList<ZombieSoundEvent>() to true
        }

        localSlotGraceTimer = max(0f, localSlotGraceTimer - dt)

        // Локальное предсказание движения и поворота для плавных 60 FPS
        val lp = engine.localPlayer
        var hasAutoAimTarget = false
        if (lp.alive && engine.status == ZombieGameStatus.RUNNING) {
            val moveX = lp.moveInputX
            val moveY = lp.moveInputY
            val moveLen = hypot(moveX, moveY)
            if (moveLen > 0.06f) {
                val clamped = min(1f, moveLen)
                val spd = lp.computeMoveSpeed() * clamped
                val candX = (lp.x + moveX / moveLen * spd * dt).coerceIn(
                    ZombieShooterEngine.PLAYER_RADIUS + 8f,
                    ZombieShooterEngine.WORLD_W - ZombieShooterEngine.PLAYER_RADIUS - 8f
                )
                val candY = (lp.y + moveY / moveLen * spd * dt).coerceIn(
                    ZombieShooterEngine.PLAYER_RADIUS + 8f,
                    ZombieShooterEngine.WORLD_H - ZombieShooterEngine.PLAYER_RADIUS - 8f
                )
                val (rx, ry) = resolveCircleObstacles(
                    candX,
                    candY,
                    ZombieShooterEngine.PLAYER_RADIUS,
                    engine.mapLayout.obstacles
                )
                lp.x = rx
                lp.y = ry
                lp.walkPhase += dt * 11f * clamped
            }
            val aimMag = hypot(lp.aimInputX, lp.aimInputY)
            if (aimMag > 0.18f) {
                lp.angle = atan2(lp.aimInputY, lp.aimInputX)
            } else if (!lp.pointerAiming && lp.autoAimEnabled && !lp.downed) {
                val helmet = lp.armorPiece(ZombieArmorSlot.HELMET)
                val range = 460f + helmet.effectiveRadarBonus(lp.armorLevel(ZombieArmorSlot.HELMET))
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
                    hasAutoAimTarget = true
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

        // Линейная интерполяция (~55ms) удалённых игроков и зомби с ограниченной экстраполяцией (120ms)
        val alpha = (dt / INTERP_TIME_CONST_SEC).coerceIn(0f, 1f)
        for (actor in engine.players) {
            if (actor.peerId == lp.peerId) continue
            val interp = guestPlayerTargets[actor.peerId] ?: continue
            interp.ageSec += dt
            val extrapDt = if (interp.ageSec <= MAX_EXTRAPOLATION_SEC) dt else 0f
            interp.targetX += interp.vx * extrapDt
            interp.targetY += interp.vy * extrapDt
            actor.x += (interp.targetX - actor.x) * alpha
            actor.y += (interp.targetY - actor.y) * alpha
            actor.angle = lerpAngle(actor.angle, interp.targetAngle, alpha)
            if (hypot(interp.vx, interp.vy) > 10f) {
                actor.walkPhase += dt * 10f
            }
        }

        for (z in engine.zombies) {
            val interp = guestZombieTargets[z.id] ?: continue
            interp.ageSec += dt
            val extrapDt = if (interp.ageSec <= MAX_EXTRAPOLATION_SEC) dt else 0f
            interp.targetX += interp.vx * extrapDt
            interp.targetY += interp.vy * extrapDt
            z.x += (interp.targetX - z.x) * alpha
            z.y += (interp.targetY - z.y) * alpha
            z.angle = lerpAngle(z.angle, interp.targetAngle, alpha)
            z.hitFlash = max(0f, z.hitFlash - dt)
            z.walkPhase += dt * (if (z.attackPhase != ZombieAttackPhase.IDLE) 3.2f else 6.5f)
            advanceGuestZombieAttackVisual(z, dt)
        }

        // Локальное обновление визуальных эффектов и сглаживания камеры
        tickGuestVisualEffects(engine, dt)
        if (engine.status == ZombieGameStatus.RUNNING) engine.updateGrenades(dt, events = null)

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
        engine.applyClientSnapshot(
            waveNum = snap.wave,
            waveBreak = snap.waveBreak,
            nextStatus = snap.status,
            nextScore = snap.score
        ) { eng ->
            // 1. Игроки: примирение локального (> 45px жёстко, <= 45px плавно) и интерполяция союзников
            val seenPeerIds = HashSet<String>(snap.players.size)
            for (ps in snap.players) {
                seenPeerIds.add(ps.peerId)
                val actor = eng.players.firstOrNull { it.peerId == ps.peerId }
                if (actor == null) {
                    val peerMeta = lobbyPeers.firstOrNull { it.peerId == ps.peerId }
                    val added = ZombieShooterEngine.PlayerActor(
                        index = eng.players.size,
                        peerId = ps.peerId,
                        name = peerMeta?.name ?: ps.peerId,
                        loadout = ZombieLoadout(selectedClass = ps.cls),
                        x = ps.x,
                        y = ps.y
                    )
                    eng.players.add(added)
                }
                val p = eng.players.first { it.peerId == ps.peerId }
                val isLocal = p.peerId == localPeerId || p.index == eng.localPlayerIndex
                if (isLocal) {
                    val err = hypot(ps.x - p.x, ps.y - p.y)
                    if (err > RECONCILE_SNAP_DIST || !p.alive || ps.downed) {
                        p.x = ps.x
                        p.y = ps.y
                    } else if (err > 4f) {
                        p.x += (ps.x - p.x) * 0.14f
                        p.y += (ps.y - p.y) * 0.14f
                    }
                    if (ps.downed && !p.downed) {
                        p.hurtFlash = 1.0f
                    }
                } else {
                    val prev = guestPlayerTargets[ps.peerId]
                    if (prev == null) {
                        p.x = ps.x
                        p.y = ps.y
                        p.angle = ps.angle
                        guestPlayerTargets[ps.peerId] = RemotePlayerInterp(ps.peerId, ps.x, ps.y, 0f, 0f, ps.angle)
                    } else {
                        val invDt = 20f
                        prev.vx = ((ps.x - prev.targetX) * invDt).coerceIn(-500f, 500f)
                        prev.vy = ((ps.y - prev.targetY) * invDt).coerceIn(-500f, 500f)
                        prev.targetX = ps.x
                        prev.targetY = ps.y
                        prev.targetAngle = ps.angle
                        prev.ageSec = 0f
                    }
                }
                p.hp = ps.hp
                p.maxHp = ps.maxHp
                p.shield = ps.shield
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
                    p.magAmmo[ps.slot] = ps.magAmmo
                    p.reserveAmmo[ps.slot] = ps.reserveAmmo
                }
                p.skillQCooldown = ps.skillQCd
                p.skillECooldown = ps.skillECd
                p.dashCooldownTimer = ps.dashCd
            }

            // Удаляем отключившихся удалённых игроков, которых больше нет в снимке хоста
            eng.players.removeAll { it.peerId != localPeerId && it.peerId !in seenPeerIds }
            guestPlayerTargets.keys.retainAll(seenPeerIds)
            eng.players.forEachIndexed { idx, actor ->
                actor.index = idx
            }

            // 2. Зомби и боссы с интерполяцией и синхронизацией фаз атаки (без перезапуска на дублях)
            val isStaleOrDuplicateSnap = snap.t <= lastAppliedSnapshotT + 0.0001f
            if (!isStaleOrDuplicateSnap) {
                eng.grenades.clear()
                for (g in snap.grenades) eng.grenades.add(g.copy())
            }
            if (snap.t > lastAppliedSnapshotT) {
                lastAppliedSnapshotT = snap.t
            }
            val existingById = eng.zombies.associateBy { it.id }
            val nextZombies = ArrayList<ZombieShooterEngine.ZombieEntity>(snap.zombies.size)
            val seenZombieIds = HashSet<Int>(snap.zombies.size)
            for (zs in snap.zombies) {
                seenZombieIds.add(zs.id)
                val existing = existingById[zs.id]
                val targetRadius = zs.bossType?.radius
                    ?: (zs.kind.radius * if (zs.eliteMod != ZombieEliteMod.NONE) 1.12f else 1.0f)
                if (existing != null) {
                    val tookDmg = zs.hp < existing.hp
                    existing.hp = zs.hp
                    if (tookDmg) existing.hitFlash = 0.12f
                    syncGuestZombieAttackFromSnapshot(existing, zs, isStaleOrDuplicateSnap)
                    nextZombies.add(existing)

                    val prev = guestZombieTargets[zs.id]
                    if (prev == null) {
                        guestZombieTargets[zs.id] = RemoteZombieInterp(zs.id, zs.x, zs.y, 0f, 0f, zs.angle)
                    } else {
                        val invDt = 20f
                        prev.vx = ((zs.x - prev.targetX) * invDt).coerceIn(-450f, 450f)
                        prev.vy = ((zs.y - prev.targetY) * invDt).coerceIn(-450f, 450f)
                        prev.targetX = zs.x
                        prev.targetY = zs.y
                        prev.targetAngle = zs.angle
                        prev.ageSec = 0f
                    }
                } else {
                    val created = ZombieShooterEngine.ZombieEntity(
                        id = zs.id,
                        x = zs.x,
                        y = zs.y,
                        angle = zs.angle,
                        kind = zs.kind,
                        bossType = zs.bossType,
                        eliteMod = zs.eliteMod,
                        hp = zs.hp,
                        maxHp = zs.maxHp,
                        baseSpeed = zs.bossType?.baseSpeed ?: zs.kind.baseSpeed,
                        radius = targetRadius
                    )
                    syncGuestZombieAttackFromSnapshot(created, zs, isStaleOrDuplicateSnap = false)
                    nextZombies.add(created)
                    guestZombieTargets[zs.id] = RemoteZombieInterp(zs.id, zs.x, zs.y, 0f, 0f, zs.angle)
                }
            }
            eng.zombies.clear()
            eng.zombies.addAll(nextZombies)
            guestZombieTargets.keys.retainAll(seenZombieIds)

            // 3. Лут, турели, поля, бочки и кислотные лужи
            eng.pickups.clear()
            snap.pickups.forEach { pk ->
                eng.pickups.add(ZombieShooterEngine.PickupEntity(pk.id, pk.x, pk.y, pk.kind))
            }

            eng.activeTurrets.clear()
            snap.turrets.forEach { t ->
                eng.activeTurrets.add(
                    ZombieShooterEngine.ActiveTurretEntity(
                        x = t.x, y = t.y, angle = t.angle,
                        life = t.life, maxLife = t.maxLife,
                        damage = 22f, ownerIndex = 0
                    )
                )
            }

            eng.activeFields.clear()
            snap.fields.forEach { f ->
                eng.activeFields.add(
                    ZombieShooterEngine.ActiveFieldEntity(
                        kind = f.kind, x = f.x, y = f.y,
                        radius = f.radius, life = f.life, maxLife = f.maxLife,
                        ownerIndex = 0
                    )
                )
            }

            val barrelMap = snap.barrels.associateBy { it.id }
            for (b in eng.barrels) {
                val bs = barrelMap[b.id] ?: continue
                if (b.intact && !bs.intact) {
                    if (eng.shockwaves.size < 20) {
                        val color = if (b.kind == ZombieBarrelKind.CRYO) Color(0xFF38BDF8) else Color(0xFFFF6B35)
                        eng.shockwaves.add(ZombieShooterEngine.ShockwaveEntity(b.x, b.y, 115f, 0.34f, 0.34f, color))
                    }
                }
                b.intact = bs.intact
                b.hp = bs.hp
            }

            eng.hazardPools.clear()
            snap.hazards.forEach { h ->
                eng.hazardPools.add(
                    ZombieShooterEngine.HazardPoolEntity(
                        kind = h.kind, x = h.x, y = h.y,
                        radius = h.radius, life = h.life, maxLife = h.maxLife,
                        dps = 12f
                    )
                )
            }

            // 4. Непропускаемые дискретные события FX/SFX
            for (ev in snap.events) {
                val soundEv = ZombieSoundEvent.entries.firstOrNull { it.name == ev.kind }
                if (soundEv != null && guestPendingSoundEvents.size < 24) {
                    guestPendingSoundEvents.add(soundEv)
                    when (soundEv) {
                        ZombieSoundEvent.SHOT_ROCKET -> {
                            if (eng.shockwaves.size < 20) {
                                eng.shockwaves.add(ZombieShooterEngine.ShockwaveEntity(ev.x, ev.y, 90f, 0.30f, 0.30f, Color(0xFFFF6B35)))
                            }
                        }
                        ZombieSoundEvent.KILL -> {
                            if (eng.decals.size < 60) {
                                eng.decals.add(ZombieShooterEngine.GroundDecal(ev.x, ev.y, 14f, 10f, 10f, Color(0xFF233022)))
                            }
                        }
                        ZombieSoundEvent.REVIVE -> {
                            if (eng.shockwaves.size < 20) {
                                eng.shockwaves.add(ZombieShooterEngine.ShockwaveEntity(ev.x, ev.y, 90f, 0.34f, 0.34f, Color(0xFF2EE59D)))
                            }
                        }
                        else -> Unit
                    }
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
        guestZombieTargets.clear()
        guestPlayerTargets.clear()
        guestPendingSoundEvents.clear()
        lastSentSlot = -1
        localSlotGraceTimer = 0f
        lastAppliedSnapshotT = -1f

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
                dashCd = p.dashCooldownTimer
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
                attackTimer = z.attackTimer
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
            grenades = engine.grenades.map { it.copy() }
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
        val equipped = localProfile.equippedWeapons
        val primaryWeapon = equipped.getOrNull(1)
            ?.takeIf { it != ZombieWeaponDef.HVM_001_PISTOL }
            ?: equipped.getOrNull(0)
            ?: ZombieWeaponDef.HVM_001_PISTOL
        val slot2Weapon = equipped.getOrNull(2) ?: ZombieWeaponDef.HVM_001_PISTOL
        return ZombieLobbyPeer(
            peerId = localPeerId.ifEmpty { if (hostFlag) "host" else "g1" },
            name = localProfile.playerName.ifBlank { localName }.take(20),
            cls = localProfile.selectedClass,
            level = localProfile.level,
            weapon = primaryWeapon,
            ready = ready,
            isHost = hostFlag,
            weapon2 = slot2Weapon
        )
    }

    private fun buildLocalHello(): ZombieLobbyHello {
        val peer = buildLocalLobbyPeer(ready = localReady, hostFlag = isHost)
        return ZombieLobbyHello(
            peerId = peer.peerId,
            name = peer.name,
            cls = peer.cls,
            level = peer.level,
            weaponId = peer.weapon.name,
            ready = peer.ready,
            weapon2Id = peer.weapon2.name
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
        equippedWeapons = listOf(
            ZombieWeaponDef.HVM_001_PISTOL,
            peer.weapon,
            peer.weapon2
        )
    )

    private fun tickGuestVisualEffects(engine: ZombieShooterEngine, dt: Float) {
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
        for (i in engine.popups.indices.reversed()) {
            val pop = engine.popups[i]
            pop.life -= dt
            pop.y -= 32f * dt
            if (pop.life <= 0f) engine.popups.removeAt(i)
        }
        engine.players.forEach { p ->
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

    private fun lerpAngle(a: Float, b: Float, alpha: Float): Float {
        var diff = (b - a) % (2f * PI.toFloat())
        if (diff > PI.toFloat()) diff -= 2f * PI.toFloat()
        if (diff < -PI.toFloat()) diff += 2f * PI.toFloat()
        return a + diff * alpha
    }
}
