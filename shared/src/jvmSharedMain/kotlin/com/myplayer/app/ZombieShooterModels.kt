package com.myplayer.app

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ==================== Константы прогрессии и сохранения ====================

const val ZOMBIE_PREFS_NAME = "baka_backer_zombie_shooter_prefs"
const val KEY_ZOMBIE_BEST_SCORE = "zombie_best_score"
const val KEY_ZOMBIE_BEST_WAVE = "zombie_best_wave"
const val KEY_ZOMBIE_TOTAL_KILLS = "zombie_total_kills"
private const val KEY_ZOMBIE_PROFILE_V2 = "zombie_profile_v2"
const val ZOMBIE_MAX_LEADERBOARD_SCORE = 50_000_000
const val ZOMBIE_MAX_PLAYER_LEVEL = 30
const val ZOMBIE_MAX_SKILL_RANK = 5
const val ZOMBIE_MAX_ITEM_LEVEL = 10

// ==================== Классы персонажа (SAS 4) ====================

enum class ZombieClass(
    val title: String,
    val subtitle: String,
    val accentColor: Color,
    val maxHp: Int,
    val baseSpeed: Float,
    val armorBonus: Float,
    val reloadSpeedMul: Float,
    val damageMul: Float,
    val activeSkillName: String,
    val activeSkillDesc: String,
    val activeSkillCd: Float,
    val activeSkillDuration: Float,
    val tacticalSkillName: String,
    val tacticalSkillDesc: String,
    val tacticalSkillCd: Float
) {
    ASSAULT(
        title = "Штурмовик",
        subtitle = "Высокий темп огня, Адреналин и осколочные гранаты",
        accentColor = Color(0xFFFF8A3D),
        maxHp = 120,
        baseSpeed = 215f,
        armorBonus = 0.05f,
        reloadSpeedMul = 1.15f,
        damageMul = 1.10f,
        activeSkillName = "Выброс адреналина",
        activeSkillDesc = "+45% темп огня, +35% скорость, +50% перезарядка (5с)",
        activeSkillCd = 14f,
        activeSkillDuration = 5f,
        tacticalSkillName = "Осколочная граната",
        tacticalSkillDesc = "Взрыв 160px по прицелу с высоким оглушением",
        tacticalSkillCd = 10f
    ),
    MEDIC(
        title = "Медик",
        subtitle = "Поле лечения отряда, крио-бомба и быстрое возрождение",
        accentColor = Color(0xFF2EE59D),
        maxHp = 110,
        baseSpeed = 225f,
        armorBonus = 0.04f,
        reloadSpeedMul = 1.05f,
        damageMul = 1.00f,
        activeSkillName = "Био-поле лечения",
        activeSkillDesc = "Поле 110px: +12 HP/с союзникам, очищение яда, 18 DPS врагам (5с)",
        activeSkillCd = 16f,
        activeSkillDuration = 5f,
        tacticalSkillName = "Крио-бомба",
        tacticalSkillDesc = "Замедляет врагов на 55% и снимает броню в 140px (4с)",
        tacticalSkillCd = 12f
    ),
    HEAVY(
        title = "Тяжеловес",
        subtitle = "Броня джаггернаута, энергощит и боевая турель",
        accentColor = Color(0xFF38BDF8),
        maxHp = 165,
        baseSpeed = 185f,
        armorBonus = 0.18f,
        reloadSpeedMul = 0.92f,
        damageMul = 1.05f,
        activeSkillName = "Бастион-щит",
        activeSkillDesc = "+75 щита, 50% сопротивление, антиотбрасывание, +25% тяж. урон (6с)",
        activeSkillCd = 15f,
        activeSkillDuration = 6f,
        tacticalSkillName = "Автотурель",
        tacticalSkillDesc = "Автоматическая турель на 10с с быстрым трассирующим огнём",
        tacticalSkillCd = 18f
    );

    companion object {
        fun fromName(name: String?): ZombieClass =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: ASSAULT
    }
}

data class ZombieSkillNodeInfo(
    val index: Int,
    val title: String,
    val shortDesc: String
)

fun zombieClassSkillNodes(cls: ZombieClass): List<ZombieSkillNodeInfo> = listOf(
    when (cls) {
        ZombieClass.ASSAULT -> ZombieSkillNodeInfo(0, "Серия убийств", "+3% урона за ранг; 5 убийств за 4с дают +25% крит")
        ZombieClass.MEDIC -> ZombieSkillNodeInfo(0, "Защитная аура", "+3% стойкость отряда и +2 HP/с регенерации за ранг")
        ZombieClass.HEAVY -> ZombieSkillNodeInfo(0, "Тяжёлый корпус", "+4% брони и +10 макс. HP за ранг")
    },
    when (cls) {
        ZombieClass.ASSAULT -> ZombieSkillNodeInfo(1, "Стим-инъектор", "Автохил +15% HP при <25% HP (КД 35с) и +урон гранаты")
        ZombieClass.MEDIC -> ZombieSkillNodeInfo(1, "Полевой триаж", "+40% скорость возрождения (+35 щита) и усиление крио")
        ZombieClass.HEAVY -> ZombieSkillNodeInfo(1, "Контузия", "Взрывы и дробовики оглушают на 0.6с; +урон турели")
    },
    ZombieSkillNodeInfo(2, "Живучесть и шаг", "+8 макс. HP, +2% брони и +2% скорости за ранг"),
    ZombieSkillNodeInfo(3, "Оружейная школа", "+4% перезарядки, +3% крита и -5% КД навыков за ранг")
)

// ==================== Оружие, редкость и броня ====================

enum class ZombieWeaponCategory(val title: String) {
    PISTOL("Пистолет"),
    SMG("Пистолет-пулемёт"),
    SHOTGUN("Дробовик"),
    ASSAULT_RIFLE("Штурмовая"),
    LMG("Пулемёт"),
    SNIPER("Снайперская"),
    PLASMA("Плазма"),
    LAUNCHER("Гранатомёт")
}

enum class ZombieItemTier(
    val title: String,
    val badge: String,
    val statMul: Float,
    val color: Color,
    val upgradeCostCredits: Int
) {
    STANDARD("Standard", "STD", 1.00f, Color(0xFF94A3B8), 0),
    RED("RED", "RED", 1.20f, Color(0xFFEF4444), 1600),
    BLACK("BLACK", "BLK", 1.45f, Color(0xFF38BDF8), 3800);

    fun nextTier(): ZombieItemTier? = when (this) {
        STANDARD -> RED
        RED -> BLACK
        BLACK -> null
    }

    companion object {
        fun fromName(name: String?): ZombieItemTier =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: STANDARD
    }
}

enum class ZombieSoundEvent(val sfxResName: String) {
    SHOT_PISTOL("zs_sfx_pistol"),
    SHOT_SHOTGUN("zs_sfx_shotgun"),
    SHOT_RIFLE("zs_sfx_rifle"),
    SHOT_PLASMA("zs_sfx_plasma"),
    SHOT_ROCKET("zs_sfx_rocket"),
    RELOAD("zs_sfx_reload"),
    HIT("zs_sfx_hit"),
    KILL("zs_sfx_kill"),
    DASH("zs_sfx_dash"),
    SKILL("zs_sfx_skill"),
    PICKUP("zs_sfx_pickup"),
    PLAYER_HIT("zs_sfx_player_hit"),
    BOSS_ROAR("zs_sfx_boss_roar"),
    WAVE_CLEAR("zs_sfx_wave_clear"),
    LEVEL_UP("zs_sfx_level_up"),
    REVIVE("zs_sfx_revive"),
    GAME_OVER("zs_sfx_game_over");

    val isShot: Boolean
        get() = this == SHOT_PISTOL || this == SHOT_SHOTGUN || this == SHOT_RIFLE ||
            this == SHOT_PLASMA || this == SHOT_ROCKET
}

enum class ZombieWeaponDef(
    val title: String,
    val shortTitle: String,
    val category: ZombieWeaponCategory,
    val unlockCost: Int,
    val fireIntervalSec: Float,
    val baseDamage: Float,
    val bulletSpeed: Float,
    val pellets: Int,
    val spreadRad: Float,
    val knockback: Float,
    val basePierce: Int,
    val magSize: Int,
    val reserveMax: Int, // -1 = бесконечный боезапас
    val reloadSec: Float,
    val critChance: Float,
    val blastRadius: Float,
    val isPlasmaBurn: Boolean,
    val moveSpeedMul: Float,
    val tracerColor: Color,
    val soundEvent: ZombieSoundEvent
) {
    HVM_001_PISTOL(
        title = "HVM-001 Pistol",
        shortTitle = "HVM-001",
        category = ZombieWeaponCategory.PISTOL,
        unlockCost = 0,
        fireIntervalSec = 0.24f,
        baseDamage = 34f,
        bulletSpeed = 820f,
        pellets = 1,
        spreadRad = 0.03f,
        knockback = 95f,
        basePierce = 0,
        magSize = 12,
        reserveMax = -1,
        reloadSec = 0.95f,
        critChance = 0.08f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.00f,
        tracerColor = Color(0xFFFFE066),
        soundEvent = ZombieSoundEvent.SHOT_PISTOL
    ),
    MP5_KRAKEN(
        title = "MP5 Kraken",
        shortTitle = "Kraken",
        category = ZombieWeaponCategory.SMG,
        unlockCost = 450,
        fireIntervalSec = 0.075f,
        baseDamage = 22f,
        bulletSpeed = 880f,
        pellets = 1,
        spreadRad = 0.08f,
        knockback = 45f,
        basePierce = 0,
        magSize = 36,
        reserveMax = 216,
        reloadSec = 1.30f,
        critChance = 0.07f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.04f,
        tracerColor = Color(0xFF7DD3FC),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    STRIPPER_SHOTGUN(
        title = "Stripper Shotgun",
        shortTitle = "Stripper",
        category = ZombieWeaponCategory.SHOTGUN,
        unlockCost = 650,
        fireIntervalSec = 0.60f,
        baseDamage = 26f,
        bulletSpeed = 720f,
        pellets = 6,
        spreadRad = 0.32f,
        knockback = 220f,
        basePierce = 0,
        magSize = 8,
        reserveMax = 64,
        reloadSec = 1.60f,
        critChance = 0.06f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.97f,
        tracerColor = Color(0xFFFF9F1C),
        soundEvent = ZombieSoundEvent.SHOT_SHOTGUN
    ),
    MIXMASTER_AR(
        title = "Mixmaster AR",
        shortTitle = "Mixmaster",
        category = ZombieWeaponCategory.ASSAULT_RIFLE,
        unlockCost = 950,
        fireIntervalSec = 0.10f,
        baseDamage = 31f,
        bulletSpeed = 920f,
        pellets = 1,
        spreadRad = 0.055f,
        knockback = 70f,
        basePierce = 1,
        magSize = 32,
        reserveMax = 192,
        reloadSec = 1.45f,
        critChance = 0.10f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.98f,
        tracerColor = Color(0xFF4CC9F0),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    HOTSPOT_LMG(
        title = "Hotspot LMG",
        shortTitle = "Hotspot",
        category = ZombieWeaponCategory.LMG,
        unlockCost = 1400,
        fireIntervalSec = 0.085f,
        baseDamage = 29f,
        bulletSpeed = 900f,
        pellets = 1,
        spreadRad = 0.095f,
        knockback = 80f,
        basePierce = 1,
        magSize = 75,
        reserveMax = 300,
        reloadSec = 2.40f,
        critChance = 0.08f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.88f,
        tracerColor = Color(0xFFFBBF24),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    JUPITER_SNIPER(
        title = "Jupiter Rail",
        shortTitle = "Jupiter",
        category = ZombieWeaponCategory.SNIPER,
        unlockCost = 1800,
        fireIntervalSec = 0.68f,
        baseDamage = 145f,
        bulletSpeed = 1280f,
        pellets = 1,
        spreadRad = 0.008f,
        knockback = 180f,
        basePierce = 4,
        magSize = 6,
        reserveMax = 42,
        reloadSec = 1.80f,
        critChance = 0.30f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.94f,
        tracerColor = Color(0xFFA7F3D0),
        soundEvent = ZombieSoundEvent.SHOT_PISTOL
    ),
    SHOCKFIELD_PLASMA(
        title = "Shockfield Plasma",
        shortTitle = "Shockfield",
        category = ZombieWeaponCategory.PLASMA,
        unlockCost = 2200,
        fireIntervalSec = 0.26f,
        baseDamage = 74f,
        bulletSpeed = 960f,
        pellets = 1,
        spreadRad = 0.015f,
        knockback = 135f,
        basePierce = 3,
        magSize = 22,
        reserveMax = 110,
        reloadSec = 1.55f,
        critChance = 0.12f,
        blastRadius = 0f,
        isPlasmaBurn = true,
        moveSpeedMul = 0.96f,
        tracerColor = Color(0xFFE040FB),
        soundEvent = ZombieSoundEvent.SHOT_PLASMA
    ),
    GIGAVOLT_LAUNCHER(
        title = "Gigavolt Launcher",
        shortTitle = "Gigavolt",
        category = ZombieWeaponCategory.LAUNCHER,
        unlockCost = 2800,
        fireIntervalSec = 0.85f,
        baseDamage = 180f,
        bulletSpeed = 680f,
        pellets = 1,
        spreadRad = 0.01f,
        knockback = 260f,
        basePierce = 0,
        magSize = 4,
        reserveMax = 24,
        reloadSec = 2.20f,
        critChance = 0.10f,
        blastRadius = 95f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.90f,
        tracerColor = Color(0xFFFF5252),
        soundEvent = ZombieSoundEvent.SHOT_ROCKET
    );

    val isHeavyOrExplosive: Boolean
        get() = category == ZombieWeaponCategory.LMG || category == ZombieWeaponCategory.LAUNCHER || category == ZombieWeaponCategory.SHOTGUN

    fun effectiveDamage(tier: ZombieItemTier, level: Int): Float {
        val lvl = level.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
        return baseDamage * tier.statMul * (1f + (lvl - 1) * 0.08f)
    }

    fun effectiveFireInterval(tier: ZombieItemTier, level: Int): Float {
        val lvl = level.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
        val tierRpmBonus = when (tier) {
            ZombieItemTier.STANDARD -> 1.00f
            ZombieItemTier.RED -> 1.05f
            ZombieItemTier.BLACK -> 1.12f
        }
        return fireIntervalSec / (tierRpmBonus * (1f + (lvl - 1) * 0.03f))
    }

    fun effectiveReloadSec(tier: ZombieItemTier, level: Int): Float {
        val lvl = level.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
        val tierReloadBonus = when (tier) {
            ZombieItemTier.STANDARD -> 1.00f
            ZombieItemTier.RED -> 1.06f
            ZombieItemTier.BLACK -> 1.14f
        }
        return (reloadSec / (tierReloadBonus * (1f + (lvl - 1) * 0.04f))).coerceAtLeast(0.45f)
    }

    fun effectiveMagSize(tier: ZombieItemTier, level: Int): Int {
        val lvl = level.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
        val steps = (lvl - 1) / 2
        val tierCap = if (tier == ZombieItemTier.BLACK) 1.12f else 1.0f
        return max(magSize, (magSize * tierCap * (1f + steps * 0.10f)).roundToInt())
    }

    fun upgradeCost(currentLevel: Int): Int =
        140 + currentLevel * 120 + currentLevel * currentLevel * 28

    companion object {
        fun fromName(name: String?): ZombieWeaponDef =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: HVM_001_PISTOL
    }
}

enum class ZombieArmorSlot(val title: String) {
    HELMET("Шлем"),
    VEST("Бронежилет"),
    GLOVES("Перчатки"),
    BOOTS("Ботинки")
}

enum class ZombieArmorDef(
    val title: String,
    val slot: ZombieArmorSlot,
    val tier: ZombieItemTier,
    val unlockCost: Int,
    val critBonus: Float = 0f,
    val radarRangeBonus: Float = 0f,
    val armorResistBonus: Float = 0f,
    val maxHpBonus: Int = 0,
    val reloadBonus: Float = 0f,
    val fireRateBonus: Float = 0f,
    val speedBonus: Float = 0f,
    val dashCdReduction: Float = 0f
) {
    HVM_HELMET("HVM Шлем", ZombieArmorSlot.HELMET, ZombieItemTier.STANDARD, 0, critBonus = 0.03f, radarRangeBonus = 40f),
    GRAPHENE_VISOR("Графеновый визор", ZombieArmorSlot.HELMET, ZombieItemTier.RED, 750, critBonus = 0.07f, radarRangeBonus = 95f),
    DRAGONFLY_HELM("Шлем «Стрекоза»", ZombieArmorSlot.HELMET, ZombieItemTier.BLACK, 1900, critBonus = 0.12f, radarRangeBonus = 160f),

    HVM_VEST("HVM Броня", ZombieArmorSlot.VEST, ZombieItemTier.STANDARD, 0, armorResistBonus = 0.06f, maxHpBonus = 15),
    RUBICON_RIG("Жилет «Рубикон»", ZombieArmorSlot.VEST, ZombieItemTier.RED, 900, armorResistBonus = 0.12f, maxHpBonus = 36),
    TITAN_PLATE("Плита «Титан»", ZombieArmorSlot.VEST, ZombieItemTier.BLACK, 2300, armorResistBonus = 0.20f, maxHpBonus = 68),

    HVM_GLOVES("Тактические перчатки", ZombieArmorSlot.GLOVES, ZombieItemTier.STANDARD, 0, reloadBonus = 0.06f, fireRateBonus = 0.03f),
    TITAN_GRIPS("Перчатки «Титан»", ZombieArmorSlot.GLOVES, ZombieItemTier.RED, 700, reloadBonus = 0.14f, fireRateBonus = 0.07f),
    CERBERUS_GAUNTLETS("Краги «Цербер»", ZombieArmorSlot.GLOVES, ZombieItemTier.BLACK, 1850, reloadBonus = 0.24f, fireRateBonus = 0.12f),

    HVM_BOOTS("Армейские берцы", ZombieArmorSlot.BOOTS, ZombieItemTier.STANDARD, 0, speedBonus = 0.04f, dashCdReduction = 0.05f),
    VECTOR_GREAVES("Сапоги «Вектор»", ZombieArmorSlot.BOOTS, ZombieItemTier.RED, 750, speedBonus = 0.10f, dashCdReduction = 0.14f),
    SHADOW_BOOTS("Сапоги «Тень»", ZombieArmorSlot.BOOTS, ZombieItemTier.BLACK, 1950, speedBonus = 0.17f, dashCdReduction = 0.24f);

    fun levelScale(level: Int): Float = 1f + (level.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL) - 1) * 0.08f

    fun effectiveCrit(level: Int): Float = critBonus * levelScale(level)
    fun effectiveRadarBonus(level: Int): Float = radarRangeBonus * levelScale(level)
    fun effectiveArmor(level: Int): Float = armorResistBonus * levelScale(level)
    fun effectiveHpBonus(level: Int): Int = (maxHpBonus * levelScale(level)).roundToInt()
    fun effectiveReloadBonus(level: Int): Float = reloadBonus * levelScale(level)
    fun effectiveFireRateBonus(level: Int): Float = fireRateBonus * levelScale(level)
    fun effectiveSpeedBonus(level: Int): Float = speedBonus * levelScale(level)
    fun effectiveDashReduction(level: Int): Float = (dashCdReduction * levelScale(level)).coerceAtMost(0.45f)

    fun upgradeCost(currentLevel: Int): Int = 110 + currentLevel * 95 + currentLevel * currentLevel * 20

    companion object {
        fun starterFor(slot: ZombieArmorSlot): ZombieArmorDef = when (slot) {
            ZombieArmorSlot.HELMET -> HVM_HELMET
            ZombieArmorSlot.VEST -> HVM_VEST
            ZombieArmorSlot.GLOVES -> HVM_GLOVES
            ZombieArmorSlot.BOOTS -> HVM_BOOTS
        }

        fun fromName(name: String?): ZombieArmorDef? =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }
}

// ==================== Локации, препятствия, бочки и интерактивные объекты ====================

enum class ZombieObstacleKind {
    CONCRETE_WALL,
    SANDBAG,
    REACTOR_CORE,
    LAB_POD,
    TRAIN_CAR,
    TICKET_BOOTH,
    JERSEY_BARRIER
}

data class ZombieMapObstacle(
    val id: Int,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val kind: ZombieObstacleKind,
    val blocksBullets: Boolean = true
)

enum class ZombieBarrelKind { EXPLOSIVE, CRYO }

data class ZombieHazardBarrelSpawn(
    val id: Int,
    val x: Float,
    val y: Float,
    val kind: ZombieBarrelKind = ZombieBarrelKind.EXPLOSIVE
)

enum class ZombieVentKind { ACID, RADIATION }

data class ZombieHazardVentDef(
    val id: Int,
    val x: Float,
    val y: Float,
    val radius: Float,
    val kind: ZombieVentKind,
    val periodSec: Float,
    val activeSec: Float,
    val dps: Float
)

enum class ZombiePadKind { AMMO_TERMINAL, TURRET_PAD }

data class ZombieInteractivePadDef(
    val id: Int,
    val x: Float,
    val y: Float,
    val radius: Float,
    val kind: ZombiePadKind,
    val cooldownSec: Float,
    val costCredits: Int
)

data class ZombieMapLayout(
    val obstacles: List<ZombieMapObstacle>,
    val barrels: List<ZombieHazardBarrelSpawn>,
    val vents: List<ZombieHazardVentDef>,
    val pads: List<ZombieInteractivePadDef>,
    val enemySpawns: List<Pair<Float, Float>>,
    val playerSpawns: List<Pair<Float, Float>>
)

enum class ZombieDifficulty(
    val title: String,
    val hpMul: Float,
    val speedMul: Float,
    val damageMul: Float,
    val rewardMul: Float
) {
    NORMAL("Норма", 1.0f, 1.0f, 1.0f, 1.0f),
    HARD("Тяжело", 1.38f, 1.12f, 1.30f, 1.35f),
    NIGHTMARE("Кошмар", 1.85f, 1.24f, 1.65f, 1.80f);

    companion object {
        fun fromName(name: String?): ZombieDifficulty =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: NORMAL
    }
}

enum class ZombieLocation(
    val title: String,
    val subtitle: String,
    val accentColor: Color,
    val floorPrimary: Color,
    val floorSecondary: Color,
    val hazardHint: String
) {
    OUTPOST_7(
        title = "Аванпост-7 · Карантин",
        subtitle = "Бетонные бункеры, мешки с песком, взрывные бочки и терминал боеприпасов",
        accentColor = Color(0xFFF59E0B),
        floorPrimary = Color(0xFF1A202C),
        floorSecondary = Color(0xFF232B38),
        hazardHint = "Бочки детонируют в радиусе 110px; терминал пополняет патроны"
    ),
    MELTDOWN_LAB(
        title = "Реактор «Омега»",
        subtitle = "Ядро реактора, лабораторные капсулы, кислотные клапаны и крио-бочки",
        accentColor = Color(0xFF10B981),
        floorPrimary = Color(0xFF0E1B1F),
        floorSecondary = Color(0xFF14272C),
        hazardHint = "Периодические выбросы кислоты/радиации ранят всех в зоне"
    ),
    VACCINE_SUBWAY(
        title = "Станция «Надежда»",
        subtitle = "Узкие проходы между вагонами метро, кассы и ящики снабжения на перронах",
        accentColor = Color(0xFF38BDF8),
        floorPrimary = Color(0xFF181924),
        floorSecondary = Color(0xFF202333),
        hazardHint = "Узкие коридоры идеальны для пробивающих и взрывных орудий"
    ),
    ONSLAUGHT_HELIPAD(
        title = "Вертолётная площадка",
        subtitle = "Прожекторы эвакуации, бетонные барьеры и 2 турельные платформы",
        accentColor = Color(0xFFEF4444),
        floorPrimary = Color(0xFF161922),
        floorSecondary = Color(0xFF1E222E),
        hazardHint = "Активируйте турели на площадках (F) для огневой поддержки"
    );

    fun layout(): ZombieMapLayout = when (this) {
        OUTPOST_7 -> ZombieMapLayout(
            obstacles = listOf(
                ZombieMapObstacle(1, 210f, 175f, 140f, 44f, ZombieObstacleKind.CONCRETE_WALL),
                ZombieMapObstacle(2, 930f, 175f, 140f, 44f, ZombieObstacleKind.CONCRETE_WALL),
                ZombieMapObstacle(3, 210f, 640f, 140f, 44f, ZombieObstacleKind.CONCRETE_WALL),
                ZombieMapObstacle(4, 930f, 640f, 140f, 44f, ZombieObstacleKind.CONCRETE_WALL),
                ZombieMapObstacle(5, 435f, 325f, 84f, 34f, ZombieObstacleKind.SANDBAG),
                ZombieMapObstacle(6, 760f, 325f, 84f, 34f, ZombieObstacleKind.SANDBAG),
                ZombieMapObstacle(7, 435f, 505f, 84f, 34f, ZombieObstacleKind.SANDBAG),
                ZombieMapObstacle(8, 760f, 505f, 84f, 34f, ZombieObstacleKind.SANDBAG)
            ),
            barrels = listOf(
                ZombieHazardBarrelSpawn(1, 355f, 255f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(2, 925f, 255f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(3, 355f, 605f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(4, 925f, 605f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(5, 640f, 210f, ZombieBarrelKind.EXPLOSIVE)
            ),
            vents = emptyList(),
            pads = listOf(
                ZombieInteractivePadDef(1, 640f, 145f, 38f, ZombiePadKind.AMMO_TERMINAL, cooldownSec = 25f, costCredits = 0)
            ),
            enemySpawns = defaultPerimeterSpawns(),
            playerSpawns = defaultCenterSpawns()
        )
        MELTDOWN_LAB -> ZombieMapLayout(
            obstacles = listOf(
                ZombieMapObstacle(1, 585f, 375f, 110f, 110f, ZombieObstacleKind.REACTOR_CORE),
                ZombieMapObstacle(2, 230f, 200f, 86f, 64f, ZombieObstacleKind.LAB_POD),
                ZombieMapObstacle(3, 964f, 200f, 86f, 64f, ZombieObstacleKind.LAB_POD),
                ZombieMapObstacle(4, 230f, 596f, 86f, 64f, ZombieObstacleKind.LAB_POD),
                ZombieMapObstacle(5, 964f, 596f, 86f, 64f, ZombieObstacleKind.LAB_POD),
                ZombieMapObstacle(6, 370f, 405f, 34f, 70f, ZombieObstacleKind.CONCRETE_WALL),
                ZombieMapObstacle(7, 876f, 405f, 34f, 70f, ZombieObstacleKind.CONCRETE_WALL)
            ),
            barrels = listOf(
                ZombieHazardBarrelSpawn(1, 455f, 260f, ZombieBarrelKind.CRYO),
                ZombieHazardBarrelSpawn(2, 825f, 260f, ZombieBarrelKind.CRYO),
                ZombieHazardBarrelSpawn(3, 455f, 600f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(4, 825f, 600f, ZombieBarrelKind.EXPLOSIVE)
            ),
            vents = listOf(
                ZombieHazardVentDef(1, 375f, 240f, 68f, ZombieVentKind.ACID, periodSec = 9.0f, activeSec = 3.2f, dps = 14f),
                ZombieHazardVentDef(2, 905f, 620f, 68f, ZombieVentKind.RADIATION, periodSec = 9.0f, activeSec = 3.2f, dps = 16f),
                ZombieHazardVentDef(3, 640f, 185f, 64f, ZombieVentKind.RADIATION, periodSec = 11.0f, activeSec = 3.5f, dps = 15f)
            ),
            pads = listOf(
                ZombieInteractivePadDef(1, 640f, 710f, 38f, ZombiePadKind.AMMO_TERMINAL, cooldownSec = 25f, costCredits = 0)
            ),
            enemySpawns = defaultPerimeterSpawns(),
            playerSpawns = listOf(515f to 430f, 765f to 430f, 640f to 305f, 640f to 555f)
        )
        VACCINE_SUBWAY -> ZombieMapLayout(
            obstacles = listOf(
                ZombieMapObstacle(1, 185f, 225f, 275f, 64f, ZombieObstacleKind.TRAIN_CAR),
                ZombieMapObstacle(2, 820f, 225f, 275f, 64f, ZombieObstacleKind.TRAIN_CAR),
                ZombieMapObstacle(3, 185f, 575f, 275f, 64f, ZombieObstacleKind.TRAIN_CAR),
                ZombieMapObstacle(4, 820f, 575f, 275f, 64f, ZombieObstacleKind.TRAIN_CAR),
                ZombieMapObstacle(5, 590f, 220f, 100f, 52f, ZombieObstacleKind.TICKET_BOOTH),
                ZombieMapObstacle(6, 590f, 590f, 100f, 52f, ZombieObstacleKind.TICKET_BOOTH)
            ),
            barrels = listOf(
                ZombieHazardBarrelSpawn(1, 520f, 330f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(2, 760f, 330f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(3, 520f, 530f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(4, 760f, 530f, ZombieBarrelKind.CRYO)
            ),
            vents = listOf(
                ZombieHazardVentDef(1, 320f, 430f, 60f, ZombieVentKind.ACID, periodSec = 10f, activeSec = 3f, dps = 12f),
                ZombieHazardVentDef(2, 960f, 430f, 60f, ZombieVentKind.ACID, periodSec = 10f, activeSec = 3f, dps = 12f)
            ),
            pads = listOf(
                ZombieInteractivePadDef(1, 640f, 130f, 38f, ZombiePadKind.AMMO_TERMINAL, cooldownSec = 25f, costCredits = 0)
            ),
            enemySpawns = defaultPerimeterSpawns(),
            playerSpawns = defaultCenterSpawns()
        )
        ONSLAUGHT_HELIPAD -> ZombieMapLayout(
            obstacles = listOf(
                ZombieMapObstacle(1, 240f, 195f, 110f, 32f, ZombieObstacleKind.JERSEY_BARRIER),
                ZombieMapObstacle(2, 930f, 195f, 110f, 32f, ZombieObstacleKind.JERSEY_BARRIER),
                ZombieMapObstacle(3, 240f, 635f, 110f, 32f, ZombieObstacleKind.JERSEY_BARRIER),
                ZombieMapObstacle(4, 930f, 635f, 110f, 32f, ZombieObstacleKind.JERSEY_BARRIER),
                ZombieMapObstacle(5, 210f, 375f, 34f, 110f, ZombieObstacleKind.JERSEY_BARRIER),
                ZombieMapObstacle(6, 1036f, 375f, 34f, 110f, ZombieObstacleKind.JERSEY_BARRIER)
            ),
            barrels = listOf(
                ZombieHazardBarrelSpawn(1, 415f, 240f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(2, 865f, 240f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(3, 415f, 620f, ZombieBarrelKind.EXPLOSIVE),
                ZombieHazardBarrelSpawn(4, 865f, 620f, ZombieBarrelKind.EXPLOSIVE)
            ),
            vents = emptyList(),
            pads = listOf(
                ZombieInteractivePadDef(1, 430f, 430f, 36f, ZombiePadKind.TURRET_PAD, cooldownSec = 28f, costCredits = 80),
                ZombieInteractivePadDef(2, 850f, 430f, 36f, ZombiePadKind.TURRET_PAD, cooldownSec = 28f, costCredits = 80),
                ZombieInteractivePadDef(3, 640f, 145f, 38f, ZombiePadKind.AMMO_TERMINAL, cooldownSec = 25f, costCredits = 0)
            ),
            enemySpawns = defaultPerimeterSpawns(),
            playerSpawns = defaultCenterSpawns()
        )
    }

    companion object {
        fun fromName(name: String?): ZombieLocation =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OUTPOST_7

        private fun defaultCenterSpawns(): List<Pair<Float, Float>> = listOf(
            600f to 420f,
            680f to 420f,
            600f to 475f,
            680f to 475f
        )

        private fun defaultPerimeterSpawns(): List<Pair<Float, Float>> = listOf(
            70f to 70f,
            640f to 45f,
            1210f to 70f,
            1235f to 430f,
            1210f to 790f,
            640f to 815f,
            70f to 790f,
            45f to 430f
        )
    }
}

// ==================== Бестиарий зомби, боссы и элитные модификаторы ====================

enum class ZombieKind(
    val title: String,
    val radius: Float,
    val baseHp: Float,
    val baseSpeed: Float,
    val contactDamage: Int,
    val scoreReward: Int,
    val xpReward: Int,
    val creditReward: Int
) {
    SHAMBLER("Бродяга", radius = 16.5f, baseHp = 65f, baseSpeed = 78f, contactDamage = 12, scoreReward = 20, xpReward = 14, creditReward = 6),
    RUNNER("Бегун", radius = 13.5f, baseHp = 42f, baseSpeed = 144f, contactDamage = 10, scoreReward = 30, xpReward = 18, creditReward = 8),
    BLOATER("Толстяк", radius = 22.5f, baseHp = 155f, baseSpeed = 58f, contactDamage = 18, scoreReward = 55, xpReward = 30, creditReward = 14),
    SPITTER("Плеватель", radius = 15.5f, baseHp = 58f, baseSpeed = 72f, contactDamage = 10, scoreReward = 40, xpReward = 24, creditReward = 11),
    RIOT_SHIELD("Бронезомби", radius = 19.5f, baseHp = 185f, baseSpeed = 64f, contactDamage = 16, scoreReward = 65, xpReward = 36, creditReward = 16),
    STALKER("Сталкер", radius = 15.0f, baseHp = 95f, baseSpeed = 126f, contactDamage = 17, scoreReward = 75, xpReward = 40, creditReward = 18),
    NECRO_SPAWNER("Некромант", radius = 18.0f, baseHp = 140f, baseSpeed = 54f, contactDamage = 12, scoreReward = 90, xpReward = 48, creditReward = 22)
}

enum class ZombieBossType(
    val title: String,
    val subtitle: String,
    val radius: Float,
    val baseHp: Float,
    val baseSpeed: Float,
    val contactDamage: Int,
    val scoreReward: Int,
    val xpReward: Int,
    val creditReward: Int,
    val phase2Threshold: Float,
    val accentColor: Color
) {
    REGURGITATOR(
        title = "Пожиратель",
        subtitle = "Токсичный био-титан",
        radius = 34f,
        baseHp = 1250f,
        baseSpeed = 64f,
        contactDamage = 26,
        scoreReward = 500,
        xpReward = 240,
        creditReward = 150,
        phase2Threshold = 0.50f,
        accentColor = Color(0xFF4ADE80)
    ),
    DEVASTATOR(
        title = "Разрушитель",
        subtitle = "Кибер-джаггернаут штурма",
        radius = 37f,
        baseHp = 1850f,
        baseSpeed = 58f,
        contactDamage = 34,
        scoreReward = 750,
        xpReward = 360,
        creditReward = 240,
        phase2Threshold = 0.50f,
        accentColor = Color(0xFFF97316)
    ),
    WICKER_APEX(
        title = "Жнец «Омега»",
        subtitle = "Высшее биооружие",
        radius = 35f,
        baseHp = 2400f,
        baseSpeed = 82f,
        contactDamage = 38,
        scoreReward = 1100,
        xpReward = 520,
        creditReward = 360,
        phase2Threshold = 0.55f,
        accentColor = Color(0xFFF43F5E)
    );

    companion object {
        fun forWave(wave: Int): ZombieBossType = when {
            wave % 15 == 0 -> WICKER_APEX
            wave % 10 == 0 -> DEVASTATOR
            else -> REGURGITATOR
        }
    }
}

enum class ZombieEliteMod(val title: String, val rimColor: Color) {
    NONE("", Color.Transparent),
    FRENZIED("Яростный", Color(0xFFFF3B5C)),
    ARMORED("Бронированный", Color(0xFF60A5FA)),
    REGENERATING("Регенератор", Color(0xFF4ADE80)),
    EXTRA_FAST("Стремительный", Color(0xFFFACC15))
}

enum class ZombieAttackPhase {
    IDLE,
    WINDUP,
    STRIKE,
    RECOVERY
}

enum class ZombieAttackKind {
    NONE,
    SHAMBLER_SWIPE,
    RUNNER_LUNGE,
    BLOATER_SLAM,
    SHIELD_BASH,
    SPITTER_CLAW,
    SPITTER_SPIT,
    STALKER_SLASH,
    STALKER_POUNCE,
    NECRO_SWIPE,
    NECRO_CAST,
    BOSS_JAW_BITE,
    BOSS_SHOULDER_RAM,
    BOSS_REAPER_CLEAVE
}

enum class ZombiePickupKind(val label: String, val color: Color) {
    MEDKIT("+35 HP", Color(0xFF2EE59D)),
    AMMO_CRATE("+Боеприпасы", Color(0xFF4CC9F0)),
    SHIELD("+40 Щит", Color(0xFF38BDF8)),
    OVERDRIVE("2× Урон", Color(0xFFFFEA00)),
    CREDITS_CACHE("+$45", Color(0xFFFBBF24)),
    STRONGBOX("Сейф!", Color(0xFFE040FB))
}

enum class ZombieGameStatus {
    READY,
    RUNNING,
    PAUSED,
    GAME_OVER
}

enum class ZombieScreenTab {
    LOBBY,
    CLASS_SKILLS,
    ARSENAL,
    COOP_LOBBY,
    COMBAT,
    POST_MATCH
}

// ==================== Профиль игрока, лоадаут и хранилище ====================

data class ZombieLoadout(
    val selectedClass: ZombieClass = ZombieClass.ASSAULT,
    val equippedWeapons: List<ZombieWeaponDef> = listOf(
        ZombieWeaponDef.HVM_001_PISTOL,
        ZombieWeaponDef.HVM_001_PISTOL,
        ZombieWeaponDef.HVM_001_PISTOL
    ),
    val weaponTiers: Map<ZombieWeaponDef, ZombieItemTier> = emptyMap(),
    val weaponLevels: Map<ZombieWeaponDef, Int> = emptyMap(),
    val equippedArmor: Map<ZombieArmorSlot, ZombieArmorDef> = ZombieArmorSlot.entries.associateWith { ZombieArmorDef.starterFor(it) },
    val armorLevels: Map<ZombieArmorDef, Int> = emptyMap(),
    val skillRanks: IntArray = IntArray(4)
) {
    fun tierOf(weapon: ZombieWeaponDef): ZombieItemTier = weaponTiers[weapon] ?: ZombieItemTier.STANDARD
    fun weaponLevelOf(weapon: ZombieWeaponDef): Int = (weaponLevels[weapon] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
    fun armorLevelOf(armor: ZombieArmorDef): Int = (armorLevels[armor] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
    fun skillRank(nodeIndex: Int): Int = skillRanks.getOrElse(nodeIndex) { 0 }.coerceIn(0, ZOMBIE_MAX_SKILL_RANK)

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ZombieLoadout) return false
        return selectedClass == other.selectedClass &&
            equippedWeapons == other.equippedWeapons &&
            weaponTiers == other.weaponTiers &&
            weaponLevels == other.weaponLevels &&
            equippedArmor == other.equippedArmor &&
            armorLevels == other.armorLevels &&
            skillRanks.contentEquals(other.skillRanks)
    }

    override fun hashCode(): Int {
        var result = selectedClass.hashCode()
        result = 31 * result + equippedWeapons.hashCode()
        result = 31 * result + weaponTiers.hashCode()
        result = 31 * result + weaponLevels.hashCode()
        result = 31 * result + equippedArmor.hashCode()
        result = 31 * result + armorLevels.hashCode()
        result = 31 * result + skillRanks.contentHashCode()
        return result
    }
}

data class ZombieStatBreakdown(
    val baseHp: Int,
    val armorHp: Int,
    val skillHp: Int,
    val totalHp: Int,
    val baseArmorPct: Int,
    val gearArmorPct: Int,
    val skillArmorPct: Int,
    val totalArmorPct: Int,
    val baseSpeed: Int,
    val totalSpeed: Int,
    val critBonusPct: Int
)

data class ZombiePlayerProfile(
    val playerName: String = "",
    val credits: Int = 350,
    val xp: Int = 0,
    val level: Int = 1,
    val skillPoints: Int = 1,
    val selectedClass: ZombieClass = ZombieClass.ASSAULT,
    val selectedLocation: ZombieLocation = ZombieLocation.OUTPOST_7,
    val selectedDifficulty: ZombieDifficulty = ZombieDifficulty.NORMAL,
    val classSkillRanks: Map<ZombieClass, List<Int>> = ZombieClass.entries.associateWith { listOf(0, 0, 0, 0) },
    val unlockedWeapons: Set<ZombieWeaponDef> = setOf(ZombieWeaponDef.HVM_001_PISTOL),
    val weaponTiers: Map<ZombieWeaponDef, ZombieItemTier> = mapOf(ZombieWeaponDef.HVM_001_PISTOL to ZombieItemTier.STANDARD),
    val weaponLevels: Map<ZombieWeaponDef, Int> = mapOf(ZombieWeaponDef.HVM_001_PISTOL to 1),
    val equippedWeapons: List<ZombieWeaponDef> = listOf(
        ZombieWeaponDef.HVM_001_PISTOL,
        ZombieWeaponDef.HVM_001_PISTOL,
        ZombieWeaponDef.HVM_001_PISTOL
    ),
    val unlockedArmors: Set<ZombieArmorDef> = ZombieArmorSlot.entries.map { ZombieArmorDef.starterFor(it) }.toSet(),
    val armorLevels: Map<ZombieArmorDef, Int> = ZombieArmorSlot.entries.associate { ZombieArmorDef.starterFor(it) to 1 },
    val equippedArmor: Map<ZombieArmorSlot, ZombieArmorDef> = ZombieArmorSlot.entries.associateWith { ZombieArmorDef.starterFor(it) },
    val bestScore: Int = 0,
    val bestWave: Int = 1,
    val totalKills: Int = 0,
    val audioEnabled: Boolean = true,
    val autoAimEnabled: Boolean = true,
    val deathAnimationEnabled: Boolean = true
) {
    fun skillRanksFor(cls: ZombieClass): IntArray {
        val list = classSkillRanks[cls] ?: listOf(0, 0, 0, 0)
        return IntArray(4) { i -> (list.getOrElse(i) { 0 }).coerceIn(0, ZOMBIE_MAX_SKILL_RANK) }
    }

    fun toLoadout(cls: ZombieClass = selectedClass): ZombieLoadout = ZombieLoadout(
        selectedClass = cls,
        equippedWeapons = normalizeEquippedSlots(equippedWeapons, unlockedWeapons),
        weaponTiers = weaponTiers,
        weaponLevels = weaponLevels,
        equippedArmor = ZombieArmorSlot.entries.associateWith { slot ->
            val piece = equippedArmor[slot]
            if (piece != null && piece.slot == slot && piece in unlockedArmors) piece else ZombieArmorDef.starterFor(slot)
        },
        armorLevels = armorLevels,
        skillRanks = skillRanksFor(cls)
    )

    fun weaponLevel(weapon: ZombieWeaponDef): Int = (weaponLevels[weapon] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
    fun weaponTier(weapon: ZombieWeaponDef): ZombieItemTier = weaponTiers[weapon] ?: ZombieItemTier.STANDARD
    fun armorLevel(armor: ZombieArmorDef): Int = (armorLevels[armor] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)

    fun computeStatBreakdown(cls: ZombieClass = selectedClass): ZombieStatBreakdown {
        val ranks = skillRanksFor(cls)
        val vest = equippedArmor[ZombieArmorSlot.VEST] ?: ZombieArmorDef.HVM_VEST
        val vestLvl = armorLevel(vest)
        val helm = equippedArmor[ZombieArmorSlot.HELMET] ?: ZombieArmorDef.HVM_HELMET
        val helmLvl = armorLevel(helm)
        val boots = equippedArmor[ZombieArmorSlot.BOOTS] ?: ZombieArmorDef.HVM_BOOTS
        val bootsLvl = armorLevel(boots)

        val vestHp = vest.effectiveHpBonus(vestLvl)
        val skillHp = (if (cls == ZombieClass.HEAVY) ranks[0] * 10 else 0) + ranks[2] * 8
        val totalHp = (cls.maxHp + vestHp + skillHp).coerceAtLeast(60)

        val vestArmorPct = (vest.effectiveArmor(vestLvl) * 100f).roundToInt()
        val skillArmorPct = (((if (cls == ZombieClass.HEAVY) ranks[0] * 0.04f else 0f) + ranks[2] * 0.02f) * 100f).roundToInt()
        val totalArmorPct = ((cls.armorBonus + vest.effectiveArmor(vestLvl) +
            (if (cls == ZombieClass.HEAVY) ranks[0] * 0.04f else 0f) + ranks[2] * 0.02f)
            .coerceIn(0f, 0.78f) * 100f).roundToInt()

        val speedMul = 1f + boots.effectiveSpeedBonus(bootsLvl) + ranks[2] * 0.02f
        val totalSpeed = (cls.baseSpeed * speedMul).roundToInt()
        val critBonusPct = ((helm.effectiveCrit(helmLvl) + ranks[3] * 0.03f) * 100f).roundToInt()

        return ZombieStatBreakdown(
            baseHp = cls.maxHp,
            armorHp = vestHp,
            skillHp = skillHp,
            totalHp = totalHp,
            baseArmorPct = (cls.armorBonus * 100f).roundToInt(),
            gearArmorPct = vestArmorPct,
            skillArmorPct = skillArmorPct,
            totalArmorPct = totalArmorPct,
            baseSpeed = cls.baseSpeed.roundToInt(),
            totalSpeed = totalSpeed,
            critBonusPct = critBonusPct
        )
    }

    fun xpNeededForNext(): Int = xpForNextLevel(level)

    fun grantRewards(xpEarned: Int, creditsEarned: Int): Pair<ZombiePlayerProfile, Int> {
        var curXp = max(0, xp) + max(0, xpEarned)
        var curLevel = level.coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL)
        var curPoints = max(0, skillPoints)
        var gained = 0
        while (curLevel < ZOMBIE_MAX_PLAYER_LEVEL) {
            val need = xpForNextLevel(curLevel)
            if (curXp < need) break
            curXp -= need
            curLevel++
            curPoints++
            gained++
        }
        if (curLevel >= ZOMBIE_MAX_PLAYER_LEVEL) {
            curXp = curXp.coerceAtMost(xpForNextLevel(ZOMBIE_MAX_PLAYER_LEVEL))
        }
        val next = copy(
            credits = (credits.toLong() + max(0, creditsEarned)).coerceIn(0L, 99_999_999L).toInt(),
            xp = curXp,
            level = curLevel,
            skillPoints = curPoints
        )
        return next to gained
    }

    fun allocateSkillPoint(cls: ZombieClass, nodeIndex: Int): ZombiePlayerProfile? {
        if (nodeIndex !in 0..3 || skillPoints <= 0) return null
        val ranks = skillRanksFor(cls)
        if (ranks[nodeIndex] >= ZOMBIE_MAX_SKILL_RANK) return null
        ranks[nodeIndex] = ranks[nodeIndex] + 1
        val nextMap = classSkillRanks.toMutableMap()
        nextMap[cls] = ranks.toList()
        return copy(skillPoints = skillPoints - 1, classSkillRanks = nextMap)
    }

    fun unlockWeapon(weapon: ZombieWeaponDef): ZombiePlayerProfile? {
        if (weapon in unlockedWeapons) return null
        if (credits < weapon.unlockCost) return null
        val nextUnlocked = unlockedWeapons + weapon
        val nextLevels = weaponLevels + (weapon to 1)
        val nextTiers = weaponTiers + (weapon to ZombieItemTier.STANDARD)
        val nextEquipped = equippedWeapons.toMutableList()
        if (nextEquipped.size < 3) {
            while (nextEquipped.size < 3) nextEquipped.add(ZombieWeaponDef.HVM_001_PISTOL)
        }
        if (nextEquipped[1] == ZombieWeaponDef.HVM_001_PISTOL) {
            nextEquipped[1] = weapon
        } else if (nextEquipped[2] == ZombieWeaponDef.HVM_001_PISTOL) {
            nextEquipped[2] = weapon
        }
        return copy(
            credits = credits - weapon.unlockCost,
            unlockedWeapons = nextUnlocked,
            weaponLevels = nextLevels,
            weaponTiers = nextTiers,
            equippedWeapons = normalizeEquippedSlots(nextEquipped, nextUnlocked)
        )
    }

    fun upgradeWeapon(weapon: ZombieWeaponDef): ZombiePlayerProfile? {
        if (weapon !in unlockedWeapons) return null
        val curLvl = weaponLevel(weapon)
        if (curLvl >= ZOMBIE_MAX_ITEM_LEVEL) return null
        val cost = weapon.upgradeCost(curLvl)
        if (credits < cost) return null
        return copy(
            credits = credits - cost,
            weaponLevels = weaponLevels + (weapon to (curLvl + 1))
        )
    }

    fun upgradeWeaponTier(weapon: ZombieWeaponDef): ZombiePlayerProfile? {
        if (weapon !in unlockedWeapons) return null
        val nextTier = weaponTier(weapon).nextTier() ?: return null
        if (credits < nextTier.upgradeCostCredits) return null
        return copy(
            credits = credits - nextTier.upgradeCostCredits,
            weaponTiers = weaponTiers + (weapon to nextTier)
        )
    }

    fun equipWeaponSlot(slot: Int, weapon: ZombieWeaponDef): ZombiePlayerProfile {
        if (weapon !in unlockedWeapons) return this
        if (slot !in 1..2) return this // Слот 0 всегда пистолет
        val next = normalizeEquippedSlots(equippedWeapons, unlockedWeapons).toMutableList()
        val otherSlot = if (slot == 1) 2 else 1
        if (weapon != ZombieWeaponDef.HVM_001_PISTOL && next[otherSlot] == weapon) {
            // Перестановка слотов вместо дублирования одного ствола (и двойного боезапаса)
            next[otherSlot] = next[slot]
        }
        next[slot] = weapon
        return copy(equippedWeapons = normalizeEquippedSlots(next, unlockedWeapons))
    }

    fun unlockArmor(armor: ZombieArmorDef): ZombiePlayerProfile? {
        if (armor in unlockedArmors) return null
        if (credits < armor.unlockCost) return null
        return copy(
            credits = credits - armor.unlockCost,
            unlockedArmors = unlockedArmors + armor,
            armorLevels = armorLevels + (armor to 1),
            equippedArmor = equippedArmor + (armor.slot to armor)
        )
    }

    fun upgradeArmor(armor: ZombieArmorDef): ZombiePlayerProfile? {
        if (armor !in unlockedArmors) return null
        val curLvl = armorLevel(armor)
        if (curLvl >= ZOMBIE_MAX_ITEM_LEVEL) return null
        val cost = armor.upgradeCost(curLvl)
        if (credits < cost) return null
        return copy(
            credits = credits - cost,
            armorLevels = armorLevels + (armor to (curLvl + 1))
        )
    }

    fun equipArmor(armor: ZombieArmorDef): ZombiePlayerProfile {
        if (armor !in unlockedArmors) return this
        return copy(equippedArmor = equippedArmor + (armor.slot to armor))
    }

    companion object {
        fun xpForNextLevel(level: Int): Int {
            val l = level.coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL)
            return 150 + l * 110 + l * l * 15
        }

        fun normalizeEquippedSlots(
            raw: List<ZombieWeaponDef>,
            unlocked: Set<ZombieWeaponDef>
        ): List<ZombieWeaponDef> {
            val slot0 = ZombieWeaponDef.HVM_001_PISTOL
            val slot1 = raw.getOrNull(1)?.takeIf { it in unlocked } ?: ZombieWeaponDef.HVM_001_PISTOL
            val rawSlot2 = raw.getOrNull(2)?.takeIf { it in unlocked } ?: ZombieWeaponDef.HVM_001_PISTOL
            val slot2 = if (rawSlot2 != ZombieWeaponDef.HVM_001_PISTOL && rawSlot2 == slot1) {
                ZombieWeaponDef.HVM_001_PISTOL
            } else {
                rawSlot2
            }
            return listOf(slot0, slot1, slot2)
        }
    }
}

object ZombieProfileStore {
    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(ZOMBIE_PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): ZombiePlayerProfile = load(prefs(context))

    fun load(prefs: SharedPreferences): ZombiePlayerProfile {
        val legacyBestScore = prefs.getInt(KEY_ZOMBIE_BEST_SCORE, 0).coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE)
        val legacyBestWave = prefs.getInt(KEY_ZOMBIE_BEST_WAVE, 1).coerceAtLeast(1)
        val legacyTotalKills = prefs.getInt(KEY_ZOMBIE_TOTAL_KILLS, 0).coerceAtLeast(0)

        val rawJson = prefs.getString(KEY_ZOMBIE_PROFILE_V2, null)
        if (rawJson.isNullOrBlank()) {
            return ZombiePlayerProfile(
                bestScore = legacyBestScore,
                bestWave = legacyBestWave,
                totalKills = legacyTotalKills
            )
        }

        return runCatching {
            val root = JSONObject(rawJson)
            val level = root.optInt("level", 1).coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL)
            val xp = root.optInt("xp", 0).coerceIn(0, ZombiePlayerProfile.xpForNextLevel(level) * 2)
            val credits = root.optInt("credits", 350).coerceIn(0, 99_999_999)
            val skillPoints = root.optInt("skillPoints", 1).coerceIn(0, ZOMBIE_MAX_PLAYER_LEVEL * 4)
            val selectedClass = ZombieClass.fromName(root.optString("selectedClass", "ASSAULT"))
            val selectedLocation = ZombieLocation.fromName(root.optString("selectedLocation", "OUTPOST_7"))
            val selectedDifficulty = ZombieDifficulty.fromName(root.optString("selectedDifficulty", "NORMAL"))

            val classRanks = HashMap<ZombieClass, List<Int>>()
            val ranksObj = root.optJSONObject("classSkillRanks")
            for (cls in ZombieClass.entries) {
                val arr = ranksObj?.optJSONArray(cls.name)
                val list = (0 until 4).map { idx ->
                    (arr?.optInt(idx, 0) ?: 0).coerceIn(0, ZOMBIE_MAX_SKILL_RANK)
                }
                classRanks[cls] = list
            }

            val unlockedWeapons = LinkedHashSet<ZombieWeaponDef>().apply {
                add(ZombieWeaponDef.HVM_001_PISTOL)
                val arr = root.optJSONArray("unlockedWeapons")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        ZombieWeaponDef.entries.firstOrNull { it.name == arr.optString(i) }?.let(::add)
                    }
                }
            }

            val weaponTiers = HashMap<ZombieWeaponDef, ZombieItemTier>()
            val tiersObj = root.optJSONObject("weaponTiers")
            for (w in unlockedWeapons) {
                weaponTiers[w] = ZombieItemTier.fromName(tiersObj?.optString(w.name))
            }

            val weaponLevels = HashMap<ZombieWeaponDef, Int>()
            val wLvlObj = root.optJSONObject("weaponLevels")
            for (w in unlockedWeapons) {
                weaponLevels[w] = (wLvlObj?.optInt(w.name, 1) ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
            }

            val equippedRaw = ArrayList<ZombieWeaponDef>(3)
            val eqArr = root.optJSONArray("equippedWeapons")
            if (eqArr != null) {
                for (i in 0 until eqArr.length()) {
                    equippedRaw.add(ZombieWeaponDef.fromName(eqArr.optString(i)))
                }
            }
            val equippedWeapons = ZombiePlayerProfile.normalizeEquippedSlots(equippedRaw, unlockedWeapons)

            val unlockedArmors = LinkedHashSet<ZombieArmorDef>().apply {
                ZombieArmorSlot.entries.forEach { add(ZombieArmorDef.starterFor(it)) }
                val arr = root.optJSONArray("unlockedArmors")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        ZombieArmorDef.fromName(arr.optString(i))?.let(::add)
                    }
                }
            }

            val armorLevels = HashMap<ZombieArmorDef, Int>()
            val aLvlObj = root.optJSONObject("armorLevels")
            for (a in unlockedArmors) {
                armorLevels[a] = (aLvlObj?.optInt(a.name, 1) ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
            }

            val equippedArmor = HashMap<ZombieArmorSlot, ZombieArmorDef>()
            val eqArmorObj = root.optJSONObject("equippedArmor")
            for (slot in ZombieArmorSlot.entries) {
                val parsed = ZombieArmorDef.fromName(eqArmorObj?.optString(slot.name))
                equippedArmor[slot] = if (parsed != null && parsed.slot == slot && parsed in unlockedArmors) {
                    parsed
                } else {
                    ZombieArmorDef.starterFor(slot)
                }
            }

            val jsonBestScore = root.optInt("bestScore", 0).coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE)
            val jsonBestWave = root.optInt("bestWave", 1).coerceAtLeast(1)
            val jsonTotalKills = root.optInt("totalKills", 0).coerceAtLeast(0)

            ZombiePlayerProfile(
                playerName = root.optString("playerName", "").take(20),
                credits = credits,
                xp = xp,
                level = level,
                skillPoints = skillPoints,
                selectedClass = selectedClass,
                selectedLocation = selectedLocation,
                selectedDifficulty = selectedDifficulty,
                classSkillRanks = classRanks,
                unlockedWeapons = unlockedWeapons,
                weaponTiers = weaponTiers,
                weaponLevels = weaponLevels,
                equippedWeapons = equippedWeapons,
                unlockedArmors = unlockedArmors,
                armorLevels = armorLevels,
                equippedArmor = equippedArmor,
                bestScore = max(legacyBestScore, jsonBestScore).coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE),
                bestWave = max(legacyBestWave, jsonBestWave).coerceAtLeast(1),
                totalKills = max(legacyTotalKills, jsonTotalKills).coerceAtLeast(0),
                audioEnabled = root.optBoolean("audioEnabled", true),
                autoAimEnabled = root.optBoolean("autoAimEnabled", true),
                deathAnimationEnabled = root.optBoolean("deathAnimationEnabled", true)
            )
        }.getOrElse {
            ZombiePlayerProfile(
                bestScore = legacyBestScore,
                bestWave = legacyBestWave,
                totalKills = legacyTotalKills
            )
        }
    }

    fun save(context: Context, profile: ZombiePlayerProfile) = save(prefs(context), profile)

    fun save(prefs: SharedPreferences, profile: ZombiePlayerProfile) {
        val clampedBestScore = profile.bestScore.coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE)
        val clampedBestWave = profile.bestWave.coerceAtLeast(1)
        val clampedKills = profile.totalKills.coerceAtLeast(0)

        val root = JSONObject().apply {
            put("playerName", profile.playerName.take(20))
            put("credits", profile.credits.coerceAtLeast(0))
            put("xp", profile.xp.coerceAtLeast(0))
            put("level", profile.level.coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL))
            put("skillPoints", profile.skillPoints.coerceAtLeast(0))
            put("selectedClass", profile.selectedClass.name)
            put("selectedLocation", profile.selectedLocation.name)
            put("selectedDifficulty", profile.selectedDifficulty.name)
            put("classSkillRanks", JSONObject().apply {
                for (cls in ZombieClass.entries) {
                    val arr = JSONArray()
                    val ranks = profile.skillRanksFor(cls)
                    for (r in ranks) arr.put(r.coerceIn(0, ZOMBIE_MAX_SKILL_RANK))
                    put(cls.name, arr)
                }
            })
            put("unlockedWeapons", JSONArray().apply {
                (profile.unlockedWeapons + ZombieWeaponDef.HVM_001_PISTOL).forEach { put(it.name) }
            })
            put("weaponTiers", JSONObject().apply {
                profile.weaponTiers.forEach { (k, v) -> put(k.name, v.name) }
            })
            put("weaponLevels", JSONObject().apply {
                profile.weaponLevels.forEach { (k, v) -> put(k.name, v.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)) }
            })
            put("equippedWeapons", JSONArray().apply {
                ZombiePlayerProfile.normalizeEquippedSlots(profile.equippedWeapons, profile.unlockedWeapons)
                    .forEach { put(it.name) }
            })
            put("unlockedArmors", JSONArray().apply {
                profile.unlockedArmors.forEach { put(it.name) }
            })
            put("armorLevels", JSONObject().apply {
                profile.armorLevels.forEach { (k, v) -> put(k.name, v.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)) }
            })
            put("equippedArmor", JSONObject().apply {
                ZombieArmorSlot.entries.forEach { slot ->
                    val piece = profile.equippedArmor[slot] ?: ZombieArmorDef.starterFor(slot)
                    put(slot.name, piece.name)
                }
            })
            put("bestScore", clampedBestScore)
            put("bestWave", clampedBestWave)
            put("totalKills", clampedKills)
            put("audioEnabled", profile.audioEnabled)
            put("autoAimEnabled", profile.autoAimEnabled)
            put("deathAnimationEnabled", profile.deathAnimationEnabled)
        }

        prefs.edit()
            .putInt(KEY_ZOMBIE_BEST_SCORE, clampedBestScore)
            .putInt(KEY_ZOMBIE_BEST_WAVE, clampedBestWave)
            .putInt(KEY_ZOMBIE_TOTAL_KILLS, clampedKills)
            .putString(KEY_ZOMBIE_PROFILE_V2, root.toString())
            .apply()
    }
}
