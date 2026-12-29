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
const val ZOMBIE_CAMERA_ZOOM_BASE = 1.00f
const val ZOMBIE_CAMERA_ZOOM_DEFAULT = 1.18f
const val ZOMBIE_CAMERA_ZOOM_MIN = 1.00f
const val ZOMBIE_CAMERA_ZOOM_MAX = 1.35f
const val ZOMBIE_CAMERA_ZOOM_STEP = 0.05f

// ==================== Классы персонажа ====================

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
    val tacticalSkillCd: Float,
    val tacticalSkillDuration: Float = 0f
) {
    ASSAULT(
        title = "Sniper",
        subtitle = "Винтовки, снайперки, импульс · Адреналин и 5с бронебойных пуль",
        accentColor = Color(0xFFFF2E4C),
        maxHp = 100,
        baseSpeed = 220f,
        armorBonus = 0.02f,
        reloadSpeedMul = 1.15f,
        damageMul = 1.12f,
        activeSkillName = "Выброс адреналина",
        activeSkillDesc = "+45% темп огня, +35% скорость, +50% перезарядка (5с)",
        activeSkillCd = 14f,
        activeSkillDuration = 5f,
        tacticalSkillName = "Бронебойные пули",
        tacticalSkillDesc = "На 5.0с выстрелы игнорируют броню/щиты и прошивают строй врагов насквозь",
        tacticalSkillCd = 14f,
        tacticalSkillDuration = 5.0f
    ),
    MEDIC(
        title = "Medic",
        subtitle = "Дробовики и ПП · Средняя защита, био-поле, крио-бомба и реанимация",
        accentColor = Color(0xFF2EE59D),
        maxHp = 125,
        baseSpeed = 224f,
        armorBonus = 0.10f,
        reloadSpeedMul = 1.06f,
        damageMul = 1.02f,
        activeSkillName = "Био-поле лечения",
        activeSkillDesc = "Поле 110px: +12 HP/с союзникам, очищение яда, 18 DPS врагам (5с)",
        activeSkillCd = 16f,
        activeSkillDuration = 5f,
        tacticalSkillName = "Крио-бомба",
        tacticalSkillDesc = "Замедляет врагов на 55% и снимает броню в 140px (4с)",
        tacticalSkillCd = 12f,
        tacticalSkillDuration = 0f
    ),
    HEAVY(
        title = "Tank",
        subtitle = "Пулемёты и гранатомёты · Высокая защита, Бастион-щит и турель",
        accentColor = Color(0xFFFFD60A),
        maxHp = 175,
        baseSpeed = 186f,
        armorBonus = 0.22f,
        reloadSpeedMul = 0.92f,
        damageMul = 1.06f,
        activeSkillName = "Бастион-щит",
        activeSkillDesc = "+75 щита, 50% сопротивление, антиотбрасывание, +25% тяж. урон (6с)",
        activeSkillCd = 15f,
        activeSkillDuration = 6f,
        tacticalSkillName = "Автотурель",
        tacticalSkillDesc = "Автоматическая турель на 10с с быстрым трассирующим огнём",
        tacticalSkillCd = 18f,
        tacticalSkillDuration = 0f
    );

    val baseEffectiveHp: Float
        get() = maxHp / (1f - armorBonus).coerceAtLeast(0.22f)

    val specializationSummary: String
        get() = when (this) {
            ASSAULT -> "Винтовки · Снайперки · Импульс · Пистолеты"
            MEDIC -> "Дробовики · ПП"
            HEAVY -> "Пулемёты · Гранатомёты"
        }

    companion object {
        fun fromName(name: String?): ZombieClass =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: entries.firstOrNull { it.title.equals(name, ignoreCase = true) }
                ?: ASSAULT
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
        ZombieClass.ASSAULT -> ZombieSkillNodeInfo(1, "Бронебойный заряд", "Автохил +15% HP при <25% HP (КД 35с) и +6% урона ББ-пуль за ранг")
        ZombieClass.MEDIC -> ZombieSkillNodeInfo(1, "Полевой триаж", "+40% скорость возрождения (+35 щита) и усиление крио")
        ZombieClass.HEAVY -> ZombieSkillNodeInfo(1, "Контузия", "Взрывы и пулемёты оглушают на 0.6с; +урон турели")
    },
    ZombieSkillNodeInfo(2, "Живучесть и шаг", "+8 макс. HP, +2% брони и +2% скорости за ранг"),
    ZombieSkillNodeInfo(3, "Оружейная школа", "+4% перезарядки, +3% крита и -5% КД навыков за ранг")
)

// ==================== Оружие, редкость, кейсы и броня ====================

enum class ZombieWeaponCategory(
    val title: String,
    val allowedClasses: Set<ZombieClass>
) {
    PISTOL("Пистолет", setOf(ZombieClass.ASSAULT)),
    SMG("Пистолет-пулемёт", setOf(ZombieClass.MEDIC)),
    SHOTGUN("Дробовик", setOf(ZombieClass.MEDIC)),
    ASSAULT_RIFLE("Винтовка", setOf(ZombieClass.ASSAULT)),
    LMG("Пулемёт", setOf(ZombieClass.HEAVY)),
    SNIPER("Снайперская", setOf(ZombieClass.ASSAULT)),
    PLASMA("Импульс", setOf(ZombieClass.ASSAULT)),
    LAUNCHER("Гранатомёт", setOf(ZombieClass.HEAVY));

    fun isCompatibleWith(cls: ZombieClass): Boolean = cls in allowedClasses
}

enum class ZombieItemTier(
    val title: String,
    val badge: String,
    val statMul: Float,
    val color: Color,
    val upgradeCostCredits: Int,
    val upgradeCostMaterials: Int,
    val dismantleMaterials: Int
) {
    STANDARD("Стандарт", "STD", 1.00f, Color(0xFF94A3B8), 0, 0, 15),
    RED("Алый", "RED", 1.20f, Color(0xFFEF4444), 750, 40, 35),
    BLACK("Обсидиан", "BLK", 1.45f, Color(0xFF38BDF8), 1800, 100, 75);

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
    GAME_OVER("zs_sfx_game_over"),
    EXPLOSION("zs_sfx_explosion"),
    DISMEMBER("zs_sfx_dismember"),
    SHIELD_RICOCHET("zs_sfx_shield_ricochet");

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
    // ==================== ШТУРМОВИК: Пистолеты, Винтовки, Снайперские, Импульс ====================
    HVM_001_PISTOL(
        title = "Пистолет «Сокол-9»",
        shortTitle = "Сокол-9",
        category = ZombieWeaponCategory.PISTOL,
        unlockCost = 0,
        fireIntervalSec = 0.24f,
        baseDamage = 36f,
        bulletSpeed = 840f,
        pellets = 1,
        spreadRad = 0.025f,
        knockback = 95f,
        basePierce = 0,
        magSize = 14,
        reserveMax = -1,
        reloadSec = 0.92f,
        critChance = 0.10f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.02f,
        tracerColor = Color(0xFFFFE066),
        soundEvent = ZombieSoundEvent.SHOT_PISTOL
    ),
    MAGNUM_REVOLVER(
        title = "Револьвер «Молот-44»",
        shortTitle = "Молот-44",
        category = ZombieWeaponCategory.PISTOL,
        unlockCost = 0,
        fireIntervalSec = 0.44f,
        baseDamage = 84f,
        bulletSpeed = 980f,
        pellets = 1,
        spreadRad = 0.016f,
        knockback = 170f,
        basePierce = 1,
        magSize = 6,
        reserveMax = 66,
        reloadSec = 1.35f,
        critChance = 0.24f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.00f,
        tracerColor = Color(0xFFFFB703),
        soundEvent = ZombieSoundEvent.SHOT_PISTOL
    ),
    MIXMASTER_AR(
        title = "Винтовка «Корсар-7»",
        shortTitle = "Корсар-7",
        category = ZombieWeaponCategory.ASSAULT_RIFLE,
        unlockCost = 0,
        fireIntervalSec = 0.10f,
        baseDamage = 32f,
        bulletSpeed = 940f,
        pellets = 1,
        spreadRad = 0.048f,
        knockback = 72f,
        basePierce = 1,
        magSize = 32,
        reserveMax = 224,
        reloadSec = 1.40f,
        critChance = 0.11f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.98f,
        tracerColor = Color(0xFF4CC9F0),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    VALKYRIE_CARBINE(
        title = "Карабин «Искра-М»",
        shortTitle = "Искра-М",
        category = ZombieWeaponCategory.ASSAULT_RIFLE,
        unlockCost = 0,
        fireIntervalSec = 0.082f,
        baseDamage = 26f,
        bulletSpeed = 910f,
        pellets = 1,
        spreadRad = 0.058f,
        knockback = 58f,
        basePierce = 0,
        magSize = 38,
        reserveMax = 266,
        reloadSec = 1.18f,
        critChance = 0.09f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.03f,
        tracerColor = Color(0xFFFF6B6B),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    SPECTRE_DMR(
        title = "Марксман «Беркут-12»",
        shortTitle = "Беркут-12",
        category = ZombieWeaponCategory.ASSAULT_RIFLE,
        unlockCost = 0,
        fireIntervalSec = 0.28f,
        baseDamage = 78f,
        bulletSpeed = 1140f,
        pellets = 1,
        spreadRad = 0.014f,
        knockback = 130f,
        basePierce = 2,
        magSize = 14,
        reserveMax = 112,
        reloadSec = 1.48f,
        critChance = 0.22f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.97f,
        tracerColor = Color(0xFF38BDF8),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    JUPITER_SNIPER(
        title = "Рельсотрон «Копьё-9»",
        shortTitle = "Копьё-9",
        category = ZombieWeaponCategory.SNIPER,
        unlockCost = 0,
        fireIntervalSec = 0.66f,
        baseDamage = 158f,
        bulletSpeed = 1320f,
        pellets = 1,
        spreadRad = 0.007f,
        knockback = 185f,
        basePierce = 4,
        magSize = 6,
        reserveMax = 48,
        reloadSec = 1.75f,
        critChance = 0.30f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.94f,
        tracerColor = Color(0xFFA7F3D0),
        soundEvent = ZombieSoundEvent.SHOT_PISTOL
    ),
    FROSTLINE_AMR(
        title = "Крупнокалибр «Гром-50»",
        shortTitle = "Гром-50",
        category = ZombieWeaponCategory.SNIPER,
        unlockCost = 0,
        fireIntervalSec = 0.94f,
        baseDamage = 248f,
        bulletSpeed = 1420f,
        pellets = 1,
        spreadRad = 0.005f,
        knockback = 250f,
        basePierce = 6,
        magSize = 4,
        reserveMax = 32,
        reloadSec = 2.05f,
        critChance = 0.36f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.90f,
        tracerColor = Color(0xFFFDE047),
        soundEvent = ZombieSoundEvent.SHOT_ROCKET
    ),
    SHOCKFIELD_PLASMA(
        title = "Импульс «Кварц-3»",
        shortTitle = "Кварц-3",
        category = ZombieWeaponCategory.PLASMA,
        unlockCost = 0,
        fireIntervalSec = 0.25f,
        baseDamage = 78f,
        bulletSpeed = 980f,
        pellets = 1,
        spreadRad = 0.014f,
        knockback = 135f,
        basePierce = 3,
        magSize = 22,
        reserveMax = 132,
        reloadSec = 1.52f,
        critChance = 0.14f,
        blastRadius = 0f,
        isPlasmaBurn = true,
        moveSpeedMul = 0.96f,
        tracerColor = Color(0xFFE040FB),
        soundEvent = ZombieSoundEvent.SHOT_PLASMA
    ),

    // ==================== МЕДИК: Дробовики и ПП ====================
    STRIPPER_SHOTGUN(
        title = "Помпа «Заслон-12»",
        shortTitle = "Заслон-12",
        category = ZombieWeaponCategory.SHOTGUN,
        unlockCost = 0,
        fireIntervalSec = 0.56f,
        baseDamage = 27f,
        bulletSpeed = 740f,
        pellets = 6,
        spreadRad = 0.30f,
        knockback = 225f,
        basePierce = 0,
        magSize = 8,
        reserveMax = 72,
        reloadSec = 1.55f,
        critChance = 0.07f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.98f,
        tracerColor = Color(0xFFFF9F1C),
        soundEvent = ZombieSoundEvent.SHOT_SHOTGUN
    ),
    SCALPEL_FLECHETTE(
        title = "Флешетт «Скальпель-F»",
        shortTitle = "Скальпель",
        category = ZombieWeaponCategory.SHOTGUN,
        unlockCost = 0,
        fireIntervalSec = 0.34f,
        baseDamage = 20f,
        bulletSpeed = 860f,
        pellets = 5,
        spreadRad = 0.16f,
        knockback = 145f,
        basePierce = 1,
        magSize = 12,
        reserveMax = 96,
        reloadSec = 1.48f,
        critChance = 0.11f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.00f,
        tracerColor = Color(0xFF34D399),
        soundEvent = ZombieSoundEvent.SHOT_SHOTGUN
    ),
    BASTION_DOUBLE_BARREL(
        title = "Обрез «Дуплет-М»",
        shortTitle = "Дуплет-М",
        category = ZombieWeaponCategory.SHOTGUN,
        unlockCost = 0,
        fireIntervalSec = 0.40f,
        baseDamage = 35f,
        bulletSpeed = 720f,
        pellets = 8,
        spreadRad = 0.36f,
        knockback = 290f,
        basePierce = 0,
        magSize = 2,
        reserveMax = 54,
        reloadSec = 1.12f,
        critChance = 0.09f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.03f,
        tracerColor = Color(0xFFFB7185),
        soundEvent = ZombieSoundEvent.SHOT_SHOTGUN
    ),
    MP5_KRAKEN(
        title = "ПП «Шершень-9»",
        shortTitle = "Шершень-9",
        category = ZombieWeaponCategory.SMG,
        unlockCost = 0,
        fireIntervalSec = 0.075f,
        baseDamage = 23f,
        bulletSpeed = 890f,
        pellets = 1,
        spreadRad = 0.075f,
        knockback = 48f,
        basePierce = 0,
        magSize = 36,
        reserveMax = 252,
        reloadSec = 1.25f,
        critChance = 0.08f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.05f,
        tracerColor = Color(0xFF7DD3FC),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    PULSE_VECTOR_SMG(
        title = "ПП «Вихрь-К»",
        shortTitle = "Вихрь-К",
        category = ZombieWeaponCategory.SMG,
        unlockCost = 0,
        fireIntervalSec = 0.056f,
        baseDamage = 19f,
        bulletSpeed = 900f,
        pellets = 1,
        spreadRad = 0.095f,
        knockback = 38f,
        basePierce = 0,
        magSize = 48,
        reserveMax = 336,
        reloadSec = 1.18f,
        critChance = 0.10f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 1.06f,
        tracerColor = Color(0xFF2EE59D),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),

    // ==================== ТЯЖЕЛОВЕС: Пулемёты и Гранатомёты ====================
    HOTSPOT_LMG(
        title = "Пулемёт «Молот-74»",
        shortTitle = "Молот-74",
        category = ZombieWeaponCategory.LMG,
        unlockCost = 0,
        fireIntervalSec = 0.085f,
        baseDamage = 31f,
        bulletSpeed = 910f,
        pellets = 1,
        spreadRad = 0.088f,
        knockback = 85f,
        basePierce = 1,
        magSize = 75,
        reserveMax = 375,
        reloadSec = 2.35f,
        critChance = 0.08f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.90f,
        tracerColor = Color(0xFFFBBF24),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    ROTARY_MINIGUN(
        title = "Ротор «Вулкан-6»",
        shortTitle = "Вулкан-6",
        category = ZombieWeaponCategory.LMG,
        unlockCost = 0,
        fireIntervalSec = 0.052f,
        baseDamage = 21f,
        bulletSpeed = 940f,
        pellets = 1,
        spreadRad = 0.115f,
        knockback = 62f,
        basePierce = 1,
        magSize = 130,
        reserveMax = 520,
        reloadSec = 2.75f,
        critChance = 0.07f,
        blastRadius = 0f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.84f,
        tracerColor = Color(0xFFF97316),
        soundEvent = ZombieSoundEvent.SHOT_RIFLE
    ),
    HEAVY_AUTOCANNON(
        title = "Автопушка «Бульдог-30»",
        shortTitle = "Бульдог-30",
        category = ZombieWeaponCategory.LMG,
        unlockCost = 0,
        fireIntervalSec = 0.28f,
        baseDamage = 88f,
        bulletSpeed = 860f,
        pellets = 1,
        spreadRad = 0.035f,
        knockback = 175f,
        basePierce = 2,
        magSize = 28,
        reserveMax = 168,
        reloadSec = 2.15f,
        critChance = 0.12f,
        blastRadius = 40f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.87f,
        tracerColor = Color(0xFFFDE047),
        soundEvent = ZombieSoundEvent.SHOT_SHOTGUN
    ),
    GIGAVOLT_LAUNCHER(
        title = "Ракетница «Залп-4»",
        shortTitle = "Залп-4",
        category = ZombieWeaponCategory.LAUNCHER,
        unlockCost = 0,
        fireIntervalSec = 0.84f,
        baseDamage = 190f,
        bulletSpeed = 700f,
        pellets = 1,
        spreadRad = 0.01f,
        knockback = 265f,
        basePierce = 0,
        magSize = 4,
        reserveMax = 28,
        reloadSec = 2.15f,
        critChance = 0.10f,
        blastRadius = 98f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.90f,
        tracerColor = Color(0xFFFF5252),
        soundEvent = ZombieSoundEvent.SHOT_ROCKET
    ),
    ROTARY_GRENADE_LAUNCHER(
        title = "Гранатомёт «Град-6»",
        shortTitle = "Град-6",
        category = ZombieWeaponCategory.LAUNCHER,
        unlockCost = 0,
        fireIntervalSec = 0.48f,
        baseDamage = 114f,
        bulletSpeed = 660f,
        pellets = 1,
        spreadRad = 0.028f,
        knockback = 215f,
        basePierce = 0,
        magSize = 6,
        reserveMax = 42,
        reloadSec = 1.85f,
        critChance = 0.09f,
        blastRadius = 76f,
        isPlasmaBurn = false,
        moveSpeedMul = 0.92f,
        tracerColor = Color(0xFFFB923C),
        soundEvent = ZombieSoundEvent.SHOT_ROCKET
    );

    val isHeavyOrExplosive: Boolean
        get() = category == ZombieWeaponCategory.LMG || category == ZombieWeaponCategory.LAUNCHER || category == ZombieWeaponCategory.SHOTGUN

    fun isCompatibleWith(cls: ZombieClass): Boolean = category.isCompatibleWith(cls)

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

    fun effectiveDps(tier: ZombieItemTier, level: Int): Float =
        (effectiveDamage(tier, level) * pellets) / effectiveFireInterval(tier, level).coerceAtLeast(0.03f)

    fun upgradeCost(currentLevel: Int): Int =
        90 + currentLevel * 85 + currentLevel * currentLevel * 18

    companion object {
        fun forClass(cls: ZombieClass): List<ZombieWeaponDef> =
            entries.filter { it.isCompatibleWith(cls) }

        fun starterPoolFor(cls: ZombieClass): List<ZombieWeaponDef> = when (cls) {
            ZombieClass.ASSAULT -> listOf(VALKYRIE_CARBINE, MIXMASTER_AR, HVM_001_PISTOL)
            ZombieClass.MEDIC -> listOf(STRIPPER_SHOTGUN, MP5_KRAKEN, SCALPEL_FLECHETTE)
            ZombieClass.HEAVY -> listOf(HOTSPOT_LMG, ROTARY_GRENADE_LAUNCHER, HEAVY_AUTOCANNON)
        }

        fun fromNameOrNull(name: String?): ZombieWeaponDef? =
            if (name.isNullOrBlank()) null
            else entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

        fun fromName(name: String?): ZombieWeaponDef =
            fromNameOrNull(name) ?: HVM_001_PISTOL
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
    HVM_HELMET("Шлем «Разведчик»", ZombieArmorSlot.HELMET, ZombieItemTier.STANDARD, 0, critBonus = 0.03f, radarRangeBonus = 40f),
    GRAPHENE_VISOR("Визор «Агат-Р»", ZombieArmorSlot.HELMET, ZombieItemTier.RED, 0, critBonus = 0.07f, radarRangeBonus = 95f),
    DRAGONFLY_HELM("Шлем «Стрекоза-X»", ZombieArmorSlot.HELMET, ZombieItemTier.BLACK, 0, critBonus = 0.12f, radarRangeBonus = 160f),

    HVM_VEST("Жилет «Контур»", ZombieArmorSlot.VEST, ZombieItemTier.STANDARD, 0, armorResistBonus = 0.06f, maxHpBonus = 15),
    RUBICON_RIG("Кираса «Рубикон»", ZombieArmorSlot.VEST, ZombieItemTier.RED, 0, armorResistBonus = 0.12f, maxHpBonus = 36),
    TITAN_PLATE("Плита «Монолит»", ZombieArmorSlot.VEST, ZombieItemTier.BLACK, 0, armorResistBonus = 0.20f, maxHpBonus = 68),

    HVM_GLOVES("Перчатки «Хват»", ZombieArmorSlot.GLOVES, ZombieItemTier.STANDARD, 0, reloadBonus = 0.06f, fireRateBonus = 0.03f),
    TITAN_GRIPS("Краги «Бастион»", ZombieArmorSlot.GLOVES, ZombieItemTier.RED, 0, reloadBonus = 0.14f, fireRateBonus = 0.07f),
    CERBERUS_GAUNTLETS("Краги «Цербер-X»", ZombieArmorSlot.GLOVES, ZombieItemTier.BLACK, 0, reloadBonus = 0.24f, fireRateBonus = 0.12f),

    HVM_BOOTS("Берцы «Марш»", ZombieArmorSlot.BOOTS, ZombieItemTier.STANDARD, 0, speedBonus = 0.04f, dashCdReduction = 0.05f),
    VECTOR_GREAVES("Поножи «Вектор»", ZombieArmorSlot.BOOTS, ZombieItemTier.RED, 0, speedBonus = 0.10f, dashCdReduction = 0.14f),
    SHADOW_BOOTS("Сапоги «Призрак»", ZombieArmorSlot.BOOTS, ZombieItemTier.BLACK, 0, speedBonus = 0.17f, dashCdReduction = 0.24f);

    fun levelScale(level: Int): Float = 1f + (level.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL) - 1) * 0.08f

    fun effectiveCrit(level: Int): Float = critBonus * levelScale(level)
    fun effectiveRadarBonus(level: Int): Float = radarRangeBonus * levelScale(level)
    fun effectiveArmor(level: Int): Float = armorResistBonus * levelScale(level)
    fun effectiveHpBonus(level: Int): Int = (maxHpBonus * levelScale(level)).roundToInt()
    fun effectiveReloadBonus(level: Int): Float = reloadBonus * levelScale(level)
    fun effectiveFireRateBonus(level: Int): Float = fireRateBonus * levelScale(level)
    fun effectiveSpeedBonus(level: Int): Float = speedBonus * levelScale(level)
    fun effectiveDashReduction(level: Int): Float = (dashCdReduction * levelScale(level)).coerceAtMost(0.45f)

    fun upgradeCost(currentLevel: Int): Int = 75 + currentLevel * 65 + currentLevel * currentLevel * 14

    val dismantleMaterials: Int get() = tier.dismantleMaterials

    companion object {
        fun starterFor(slot: ZombieArmorSlot): ZombieArmorDef = when (slot) {
            ZombieArmorSlot.HELMET -> HVM_HELMET
            ZombieArmorSlot.VEST -> HVM_VEST
            ZombieArmorSlot.GLOVES -> HVM_GLOVES
            ZombieArmorSlot.BOOTS -> HVM_BOOTS
        }

        fun forTier(tier: ZombieItemTier): List<ZombieArmorDef> =
            entries.filter { it.tier == tier }

        fun fromName(name: String?): ZombieArmorDef? =
            if (name.isNullOrBlank()) null
            else entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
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

    val hitProtectionSec get() = when (this) {
        NORMAL -> .55f
        HARD -> .22f
        NIGHTMARE -> .12f
    }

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

    val blackout get() = this == VACCINE_SUBWAY || this == OUTPOST_7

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
    SHAMBLER("Бродяга", radius = 16.5f, baseHp = 65f, baseSpeed = 78f, contactDamage = 12, scoreReward = 20, xpReward = 14, creditReward = 2),
    RUNNER("Бегун", radius = 13.5f, baseHp = 42f, baseSpeed = 144f, contactDamage = 10, scoreReward = 30, xpReward = 18, creditReward = 2),
    BLOATER("Толстяк", radius = 22.5f, baseHp = 155f, baseSpeed = 58f, contactDamage = 18, scoreReward = 55, xpReward = 30, creditReward = 4),
    SPITTER("Плеватель", radius = 15.5f, baseHp = 58f, baseSpeed = 72f, contactDamage = 10, scoreReward = 40, xpReward = 24, creditReward = 3),
    RIOT_SHIELD("Бронезомби", radius = 19.5f, baseHp = 185f, baseSpeed = 64f, contactDamage = 16, scoreReward = 65, xpReward = 36, creditReward = 5),
    STALKER("Сталкер", radius = 15.0f, baseHp = 95f, baseSpeed = 126f, contactDamage = 17, scoreReward = 75, xpReward = 40, creditReward = 5),
    NECRO_SPAWNER("Некромант", radius = 18.0f, baseHp = 140f, baseSpeed = 54f, contactDamage = 12, scoreReward = 90, xpReward = 48, creditReward = 6)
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
    SCAVENGER_BRUTE(
        title = "Громила-падальщик",
        subtitle = "Ослабленный вожак первой волны",
        radius = 25f,
        baseHp = 230f,
        baseSpeed = 58f,
        contactDamage = 14,
        scoreReward = 180,
        xpReward = 95,
        creditReward = 25,
        phase2Threshold = 0.45f,
        accentColor = Color(0xFFF59E0B)
    ),
    REGURGITATOR(
        title = "Пожиратель",
        subtitle = "Токсичный био-титан",
        radius = 34f,
        baseHp = 1250f,
        baseSpeed = 64f,
        contactDamage = 26,
        scoreReward = 500,
        xpReward = 240,
        creditReward = 70,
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
        creditReward = 110,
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
        creditReward = 160,
        phase2Threshold = 0.55f,
        accentColor = Color(0xFFF43F5E)
    );

    val isMiniBoss: Boolean get() = this == SCAVENGER_BRUTE

    companion object {
        fun forWave(wave: Int): ZombieBossType = when {
            wave == 1 -> SCAVENGER_BRUTE
            wave % 15 == 0 -> WICKER_APEX
            wave % 10 == 0 -> DEVASTATOR
            else -> REGURGITATOR
        }

        fun fromNameOrNull(name: String?): ZombieBossType? =
            if (name.isNullOrBlank()) null
            else entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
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
    BOSS_BRUTE_SLAM,
    BOSS_JAW_BITE,
    BOSS_SHOULDER_RAM,
    BOSS_REAPER_CLEAVE
}

enum class ZombiePickupKind(val label: String, val color: Color) {
    MEDKIT("+35 HP", Color(0xFF2EE59D)),
    AMMO_CRATE("+Боеприпасы", Color(0xFF4CC9F0)),
    SHIELD("+40 Щит", Color(0xFF38BDF8)),
    OVERDRIVE("2× Урон", Color(0xFFFFEA00)),
    CREDITS_CACHE("+$15", Color(0xFFFBBF24)),
    STRONGBOX("+$30 Сейф", Color(0xFFE040FB))
}

// ==================== Персональные кейсы с боссов ====================

enum class ZombieCaseTier(
    val title: String,
    val shortTitle: String,
    val accentColor: Color,
    val minItemTier: ZombieItemTier,
    val redChance: Float,
    val blackChance: Float,
    val qualityHint: String
) {
    FIELD(
        title = "Полевой кейс",
        shortTitle = "Полевой",
        accentColor = Color(0xFF94A3B8),
        minItemTier = ZombieItemTier.STANDARD,
        redChance = 0.16f,
        blackChance = 0.00f,
        qualityHint = "Стандарт · шанс RED 16%"
    ),
    TACTICAL(
        title = "Тактический кейс",
        shortTitle = "Тактический",
        accentColor = Color(0xFF38BDF8),
        minItemTier = ZombieItemTier.STANDARD,
        redChance = 0.48f,
        blackChance = 0.08f,
        qualityHint = "Стандарт / RED 48% / BLK 8%"
    ),
    ASSAULT_VAULT(
        title = "Штурмовой контейнер",
        shortTitle = "Штурмовой",
        accentColor = Color(0xFFEF4444),
        minItemTier = ZombieItemTier.RED,
        redChance = 0.74f,
        blackChance = 0.26f,
        qualityHint = "Гарант RED · шанс BLK 26%"
    ),
    OMEGA_CACHE(
        title = "Контейнер «Омега»",
        shortTitle = "Омега",
        accentColor = Color(0xFFA855F7),
        minItemTier = ZombieItemTier.BLACK,
        redChance = 0.00f,
        blackChance = 1.00f,
        qualityHint = "Гарант Обсидиан (BLK)"
    );

    fun rollItemTier(rng: kotlin.random.Random): ZombieItemTier {
        val r = rng.nextFloat()
        return when {
            r < blackChance -> ZombieItemTier.BLACK
            r < blackChance + redChance -> ZombieItemTier.RED
            else -> minItemTier
        }
    }

    companion object {
        fun forBoss(bossType: ZombieBossType, wave: Int, difficulty: ZombieDifficulty): ZombieCaseTier = when (bossType) {
            ZombieBossType.SCAVENGER_BRUTE -> when (difficulty) {
                ZombieDifficulty.NIGHTMARE -> TACTICAL
                else -> FIELD
            }
            ZombieBossType.REGURGITATOR -> when {
                difficulty == ZombieDifficulty.NIGHTMARE || (difficulty == ZombieDifficulty.HARD && wave >= 10) -> ASSAULT_VAULT
                else -> TACTICAL
            }
            ZombieBossType.DEVASTATOR -> when {
                difficulty == ZombieDifficulty.NIGHTMARE || wave >= 20 -> OMEGA_CACHE
                else -> ASSAULT_VAULT
            }
            ZombieBossType.WICKER_APEX -> OMEGA_CACHE
        }

        fun fromName(name: String?): ZombieCaseTier =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: FIELD
    }
}

data class ZombieLootCase(
    val id: String,
    val tier: ZombieCaseTier,
    val sourceBoss: ZombieBossType?,
    val wave: Int,
    val earnedAtMs: Long = 0L
)

sealed interface ZombieCaseDropItem {
    val tier: ZombieItemTier
    val title: String

    data class Weapon(
        val weapon: ZombieWeaponDef,
        override val tier: ZombieItemTier
    ) : ZombieCaseDropItem {
        override val title: String get() = weapon.title
    }

    data class Armor(
        val armor: ZombieArmorDef
    ) : ZombieCaseDropItem {
        override val tier: ZombieItemTier get() = armor.tier
        override val title: String get() = armor.title
    }
}

data class ZombieCaseOpenResult(
    val caseId: String,
    val caseTier: ZombieCaseTier,
    val item: ZombieCaseDropItem,
    val isNewUnlock: Boolean,
    val isTierUpgrade: Boolean,
    val previousTier: ZombieItemTier?,
    val isDuplicate: Boolean,
    val isCompatibleWithSelectedClass: Boolean,
    val starterGuaranteed: Boolean,
    val dismantleMaterials: Int
)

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

private const val ZOMBIE_PROFILE_SCHEMA_VERSION = 3
private const val MAX_CLAIMED_CASE_GRANT_IDS = 256

data class ZombieLoadout(
    val selectedClass: ZombieClass = ZombieClass.ASSAULT,
    val equippedWeapons: List<ZombieWeaponDef?> = listOf(null, null, null),
    val weaponTiers: Map<ZombieWeaponDef, ZombieItemTier> = emptyMap(),
    val weaponLevels: Map<ZombieWeaponDef, Int> = emptyMap(),
    val equippedArmor: Map<ZombieArmorSlot, ZombieArmorDef> = emptyMap(),
    val armorLevels: Map<ZombieArmorDef, Int> = emptyMap(),
    val skillRanks: IntArray = IntArray(4),
    val needsStarter: Boolean = equippedWeapons.all { it == null }
) {
    fun tierOf(weapon: ZombieWeaponDef): ZombieItemTier = weaponTiers[weapon] ?: ZombieItemTier.STANDARD
    fun weaponLevelOf(weapon: ZombieWeaponDef): Int = (weaponLevels[weapon] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
    fun armorLevelOf(armor: ZombieArmorDef): Int = (armorLevels[armor] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
    fun skillRank(nodeIndex: Int): Int = skillRanks.getOrElse(nodeIndex) { 0 }.coerceIn(0, ZOMBIE_MAX_SKILL_RANK)

    fun normalizedForClass(): ZombieLoadout {
        val seen = HashSet<ZombieWeaponDef>(3)
        val cleanSlots = List(3) { idx ->
            val w = equippedWeapons.getOrNull(idx)
            if (w != null && w.isCompatibleWith(selectedClass) && seen.add(w)) w else null
        }
        val cleanArmor = equippedArmor.filter { (slot, piece) -> piece.slot == slot }
        return copy(equippedWeapons = cleanSlots, equippedArmor = cleanArmor)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ZombieLoadout) return false
        return selectedClass == other.selectedClass &&
            equippedWeapons == other.equippedWeapons &&
            weaponTiers == other.weaponTiers &&
            weaponLevels == other.weaponLevels &&
            equippedArmor == other.equippedArmor &&
            armorLevels == other.armorLevels &&
            needsStarter == other.needsStarter && skillRanks.contentEquals(other.skillRanks)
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
    val effectiveHp: Int,
    val baseSpeed: Int,
    val totalSpeed: Int,
    val critBonusPct: Int
)

data class ZombiePlayerProfile(
    val playerName: String = "",
    val credits: Int = 0,
    val materials: Int = 0,
    val xp: Int = 0,
    val level: Int = 1,
    val skillPoints: Int = 1,
    val selectedClass: ZombieClass = ZombieClass.ASSAULT,
    val selectedLocation: ZombieLocation = ZombieLocation.OUTPOST_7,
    val selectedDifficulty: ZombieDifficulty = ZombieDifficulty.NORMAL,
    val classSkillRanks: Map<ZombieClass, List<Int>> = ZombieClass.entries.associateWith { listOf(0, 0, 0, 0) },
    val unlockedWeapons: Set<ZombieWeaponDef> = emptySet(),
    val weaponTiers: Map<ZombieWeaponDef, ZombieItemTier> = emptyMap(),
    val weaponLevels: Map<ZombieWeaponDef, Int> = emptyMap(),
    val equippedWeapons: List<ZombieWeaponDef?> = listOf(null, null, null),
    val unlockedArmors: Set<ZombieArmorDef> = emptySet(),
    val armorLevels: Map<ZombieArmorDef, Int> = emptyMap(),
    val equippedArmor: Map<ZombieArmorSlot, ZombieArmorDef> = emptyMap(),
    val cases: List<ZombieLootCase> = emptyList(),
    val claimedCaseGrantIds: List<String> = emptyList(),
    val starterGuaranteeClasses: Set<ZombieClass> = emptySet(),
    val bestScore: Int = 0,
    val bestWave: Int = 1,
    val totalKills: Int = 0,
    val audioEnabled: Boolean = true,
    val autoAimEnabled: Boolean = true,
    val deathAnimationEnabled: Boolean = true,
    val cameraZoom: Float = ZOMBIE_CAMERA_ZOOM_DEFAULT
) {
    fun skillRanksFor(cls: ZombieClass): IntArray {
        val list = classSkillRanks[cls] ?: listOf(0, 0, 0, 0)
        return IntArray(4) { i -> (list.getOrElse(i) { 0 }).coerceIn(0, ZOMBIE_MAX_SKILL_RANK) }
    }

    fun toLoadout(cls: ZombieClass = selectedClass): ZombieLoadout = ZombieLoadout(
        selectedClass = cls,
        equippedWeapons = normalizeEquippedSlots(equippedWeapons, unlockedWeapons, cls, autoFillCompatible = false),
        weaponTiers = weaponTiers,
        weaponLevels = weaponLevels,
        equippedArmor = buildMap {
            for (slot in ZombieArmorSlot.entries) {
                val piece = equippedArmor[slot]
                if (piece != null && piece.slot == slot && piece in unlockedArmors) {
                    put(slot, piece)
                }
            }
        },
        armorLevels = armorLevels,
        skillRanks = skillRanksFor(cls),
        needsStarter = needsStarterCase(cls)
    )

    fun needsStarterCase(cls: ZombieClass = selectedClass) =
        cases.isEmpty() && cls !in starterGuaranteeClasses && !hasCompatibleWeapon(cls)

    fun resetProgress() = ZombiePlayerProfile(
        playerName = playerName, selectedClass = selectedClass, audioEnabled = audioEnabled,
        autoAimEnabled = autoAimEnabled, deathAnimationEnabled = deathAnimationEnabled, cameraZoom = cameraZoom
    )

    fun weaponLevel(weapon: ZombieWeaponDef): Int = (weaponLevels[weapon] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)
    fun weaponTier(weapon: ZombieWeaponDef): ZombieItemTier = weaponTiers[weapon] ?: ZombieItemTier.STANDARD
    fun armorLevel(armor: ZombieArmorDef): Int = (armorLevels[armor] ?: 1).coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)

    fun primaryEquippedWeapon(cls: ZombieClass = selectedClass): ZombieWeaponDef? =
        normalizeEquippedSlots(equippedWeapons, unlockedWeapons, cls, autoFillCompatible = false).firstOrNull { it != null }

    fun hasCompatibleWeapon(cls: ZombieClass = selectedClass): Boolean =
        unlockedWeapons.any { it.isCompatibleWith(cls) }

    fun computeStatBreakdown(cls: ZombieClass = selectedClass): ZombieStatBreakdown {
        val ranks = skillRanksFor(cls)
        val vest = equippedArmor[ZombieArmorSlot.VEST]?.takeIf { it in unlockedArmors && it.slot == ZombieArmorSlot.VEST }
        val helm = equippedArmor[ZombieArmorSlot.HELMET]?.takeIf { it in unlockedArmors && it.slot == ZombieArmorSlot.HELMET }
        val boots = equippedArmor[ZombieArmorSlot.BOOTS]?.takeIf { it in unlockedArmors && it.slot == ZombieArmorSlot.BOOTS }

        val vestHp = vest?.effectiveHpBonus(armorLevel(vest)) ?: 0
        val skillHp = (if (cls == ZombieClass.HEAVY) ranks[0] * 10 else 0) + ranks[2] * 8
        val totalHp = (cls.maxHp + vestHp + skillHp).coerceAtLeast(60)

        val vestArmor = vest?.effectiveArmor(armorLevel(vest)) ?: 0f
        val skillArmor = (if (cls == ZombieClass.HEAVY) ranks[0] * 0.04f else 0f) + ranks[2] * 0.02f
        val totalArmorFrac = (cls.armorBonus + vestArmor + skillArmor).coerceIn(0f, 0.78f)
        val vestArmorPct = (vestArmor * 100f).roundToInt()
        val skillArmorPct = (skillArmor * 100f).roundToInt()
        val totalArmorPct = (totalArmorFrac * 100f).roundToInt()
        val effectiveHp = (totalHp / (1f - totalArmorFrac).coerceAtLeast(0.22f)).roundToInt()

        val speedMul = 1f + (boots?.effectiveSpeedBonus(armorLevel(boots)) ?: 0f) + ranks[2] * 0.02f
        val totalSpeed = (cls.baseSpeed * speedMul).roundToInt()
        val critBonusPct = (((helm?.effectiveCrit(armorLevel(helm)) ?: 0f) + ranks[3] * 0.03f) * 100f).roundToInt()

        return ZombieStatBreakdown(
            baseHp = cls.maxHp,
            armorHp = vestHp,
            skillHp = skillHp,
            totalHp = totalHp,
            baseArmorPct = (cls.armorBonus * 100f).roundToInt(),
            gearArmorPct = vestArmorPct,
            skillArmorPct = skillArmorPct,
            totalArmorPct = totalArmorPct,
            effectiveHp = effectiveHp,
            baseSpeed = cls.baseSpeed.roundToInt(),
            totalSpeed = totalSpeed,
            critBonusPct = critBonusPct
        )
    }

    fun xpNeededForNext(): Int = xpForNextLevel(level)

    fun selectClass(cls: ZombieClass): ZombiePlayerProfile {
        if (cls == selectedClass) return this
        // Сохраняем все открытые стволы в инвентаре; активные слоты перестраиваем под новый класс
        val normalized = normalizeEquippedSlots(
            raw = equippedWeapons,
            unlocked = unlockedWeapons,
            cls = cls,
            autoFillCompatible = true
        )
        return copy(selectedClass = cls, equippedWeapons = normalized)
    }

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

    fun grantCase(lootCase: ZombieLootCase): ZombiePlayerProfile {
        val cleanId = lootCase.id.trim()
        if (cleanId.isEmpty()) return this
        if (cleanId in claimedCaseGrantIds || cases.any { it.id == cleanId }) return this
        val nextClaimed = (claimedCaseGrantIds + cleanId).takeLast(MAX_CLAIMED_CASE_GRANT_IDS)
        return copy(
            cases = cases + lootCase.copy(id = cleanId),
            claimedCaseGrantIds = nextClaimed
        )
    }

    fun grantCases(newCases: List<ZombieLootCase>): ZombiePlayerProfile {
        var acc = this
        for (c in newCases) {
            acc = acc.grantCase(c)
        }
        return acc
    }

    /**
     * Бесплатное открытие кейса из хранилища.
     * Сразу удаляет кейс из списка (защита от двойного клика).
     * Первый кейс для класса без совместимого оружия гарантирует подходящий ствол (1 раз на класс).
     */
    fun openCase(
        caseId: String,
        rng: kotlin.random.Random = kotlin.random.Random.Default
    ): Pair<ZombiePlayerProfile, ZombieCaseOpenResult>? {
        val idx = cases.indexOfFirst { it.id == caseId }
        if (idx < 0) return null
        val target = cases[idx]
        val remainingCases = cases.toMutableList().apply { removeAt(idx) }

        val needsStarterWeapon = !hasCompatibleWeapon(selectedClass) && selectedClass !in starterGuaranteeClasses
        if (needsStarterWeapon) {
            val pool = ZombieWeaponDef.starterPoolFor(selectedClass)
            val weapon = pool[rng.nextInt(pool.size)]
            val rolledTier = target.tier.rollItemTier(rng)
            val nextUnlocked = unlockedWeapons + weapon
            val nextTiers = weaponTiers + (weapon to rolledTier)
            val nextLevels = weaponLevels + (weapon to 1)
            val nextGuarantees = starterGuaranteeClasses + selectedClass
            val result = ZombieCaseOpenResult(
                caseId = target.id,
                caseTier = target.tier,
                item = ZombieCaseDropItem.Weapon(weapon, rolledTier),
                isNewUnlock = true,
                isTierUpgrade = false,
                previousTier = null,
                isDuplicate = false,
                isCompatibleWithSelectedClass = true,
                starterGuaranteed = true,
                dismantleMaterials = 0
            )
            val updated = copy(
                unlockedWeapons = nextUnlocked,
                weaponTiers = nextTiers,
                weaponLevels = nextLevels,
                cases = remainingCases,
                starterGuaranteeClasses = nextGuarantees
            )
            return updated to result
        }

        val rollArmor = rng.nextFloat() < 0.32f
        val rolledTier = target.tier.rollItemTier(rng)
        if (rollArmor) {
            val pool = ZombieArmorDef.forTier(rolledTier)
            val armor = pool[rng.nextInt(pool.size)]
            val isNew = armor !in unlockedArmors
            val nextUnlocked = unlockedArmors + armor
            val nextLevels = if (isNew) armorLevels + (armor to 1) else armorLevels
            val result = ZombieCaseOpenResult(
                caseId = target.id,
                caseTier = target.tier,
                item = ZombieCaseDropItem.Armor(armor),
                isNewUnlock = isNew,
                isTierUpgrade = false,
                previousTier = null,
                isDuplicate = !isNew,
                isCompatibleWithSelectedClass = true,
                starterGuaranteed = false,
                dismantleMaterials = if (isNew) 0 else armor.dismantleMaterials
            )
            return copy(
                unlockedArmors = nextUnlocked,
                armorLevels = nextLevels,
                cases = remainingCases
            ) to result
        } else {
            // 75% шанс оружия под текущий класс, 25% — любой класс (для развития других специализаций)
            val classPool = ZombieWeaponDef.forClass(selectedClass)
            val pool = if (rng.nextFloat() < 0.75f && classPool.isNotEmpty()) classPool else ZombieWeaponDef.entries
            val weapon = pool[rng.nextInt(pool.size)]
            val alreadyOwned = weapon in unlockedWeapons
            val existingTier = if (alreadyOwned) weaponTier(weapon) else null
            val isUpgrade = alreadyOwned && existingTier != null && rolledTier.ordinal > existingTier.ordinal
            val isDuplicate = alreadyOwned && !isUpgrade

            val nextUnlocked = unlockedWeapons + weapon
            val nextTiers = when {
                !alreadyOwned -> weaponTiers + (weapon to rolledTier)
                isUpgrade -> weaponTiers + (weapon to rolledTier)
                else -> weaponTiers
            }
            val nextLevels = if (!alreadyOwned) weaponLevels + (weapon to 1) else weaponLevels
            val nextGuarantees = if (weapon.isCompatibleWith(selectedClass)) starterGuaranteeClasses + selectedClass else starterGuaranteeClasses
            val dismantleMat = when {
                isDuplicate -> rolledTier.dismantleMaterials
                isUpgrade -> (existingTier?.dismantleMaterials ?: 10) / 2
                else -> 0
            }
            val result = ZombieCaseOpenResult(
                caseId = target.id,
                caseTier = target.tier,
                item = ZombieCaseDropItem.Weapon(weapon, rolledTier),
                isNewUnlock = !alreadyOwned,
                isTierUpgrade = isUpgrade,
                previousTier = existingTier,
                isDuplicate = isDuplicate,
                isCompatibleWithSelectedClass = weapon.isCompatibleWith(selectedClass),
                starterGuaranteed = false,
                dismantleMaterials = dismantleMat
            )
            return copy(
                unlockedWeapons = nextUnlocked,
                weaponTiers = nextTiers,
                weaponLevels = nextLevels,
                cases = remainingCases,
                starterGuaranteeClasses = nextGuarantees
            ) to result
        }
    }

    /**
     * Однократный разбор дубликата из открытого кейса на материалы (защищено от двойного клика по grantId).
     */
    fun dismantleCaseDuplicate(result: ZombieCaseOpenResult): ZombiePlayerProfile? {
        if (result.dismantleMaterials <= 0) return null
        val dismantleKey = "dism:${result.caseId}"
        if (dismantleKey in claimedCaseGrantIds) return null
        val nextClaimed = (claimedCaseGrantIds + dismantleKey).takeLast(MAX_CLAIMED_CASE_GRANT_IDS)
        return copy(
            materials = (materials + result.dismantleMaterials).coerceAtMost(999_999),
            claimedCaseGrantIds = nextClaimed
        )
    }

    fun dismantleWeapon(weapon: ZombieWeaponDef): ZombiePlayerProfile? {
        if (weapon !in unlockedWeapons) return null
        return copy(
            materials = (materials + weaponTier(weapon).dismantleMaterials).coerceAtMost(999_999),
            unlockedWeapons = unlockedWeapons - weapon,
            equippedWeapons = equippedWeapons.map { if (it == weapon) null else it },
            weaponLevels = weaponLevels - weapon,
            weaponTiers = weaponTiers - weapon,
            // Removing the last gun must not reset the once-per-class field crate.
            starterGuaranteeClasses = starterGuaranteeClasses + weapon.category.allowedClasses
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
        if (credits < nextTier.upgradeCostCredits || materials < nextTier.upgradeCostMaterials) return null
        return copy(
            credits = credits - nextTier.upgradeCostCredits,
            materials = materials - nextTier.upgradeCostMaterials,
            weaponTiers = weaponTiers + (weapon to nextTier)
        )
    }

    fun equipWeaponSlot(slot: Int, weapon: ZombieWeaponDef?): ZombiePlayerProfile {
        if (slot !in 0..2) return this
        if (weapon != null && (weapon !in unlockedWeapons || !weapon.isCompatibleWith(selectedClass))) return this
        val next = normalizeEquippedSlots(equippedWeapons, unlockedWeapons, selectedClass, autoFillCompatible = false).toMutableList()
        if (weapon != null) {
            val existingIdx = next.indexOf(weapon)
            if (existingIdx >= 0 && existingIdx != slot) {
                // Перестановка слотов вместо дублирования одного ствола (и двойного боезапаса)
                next[existingIdx] = next[slot]
            }
        }
        next[slot] = weapon
        return copy(equippedWeapons = normalizeEquippedSlots(next, unlockedWeapons, selectedClass, autoFillCompatible = false))
    }

    fun equipWeaponFirstAvailable(weapon: ZombieWeaponDef): ZombiePlayerProfile {
        if (weapon !in unlockedWeapons || !weapon.isCompatibleWith(selectedClass)) return this
        val cur = normalizeEquippedSlots(equippedWeapons, unlockedWeapons, selectedClass, autoFillCompatible = false)
        if (weapon in cur) return this
        val emptyIdx = cur.indexOfFirst { it == null }
        val targetSlot = if (emptyIdx >= 0) emptyIdx else 0
        return equipWeaponSlot(targetSlot, weapon)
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

    fun unequipArmor(slot: ZombieArmorSlot): ZombiePlayerProfile {
        if (slot !in equippedArmor) return this
        return copy(equippedArmor = equippedArmor - slot)
    }

    companion object {
        fun xpForNextLevel(level: Int): Int {
            val l = level.coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL)
            return 150 + l * 110 + l * l * 15
        }

        fun normalizeEquippedSlots(
            raw: List<ZombieWeaponDef?>,
            unlocked: Set<ZombieWeaponDef>,
            cls: ZombieClass? = null,
            autoFillCompatible: Boolean = false
        ): List<ZombieWeaponDef?> {
            val seen = HashSet<ZombieWeaponDef>(3)
            val result = MutableList<ZombieWeaponDef?>(3) { idx ->
                val candidate = raw.getOrNull(idx)
                val valid = candidate != null &&
                    candidate in unlocked &&
                    (cls == null || candidate.isCompatibleWith(cls)) &&
                    seen.add(candidate)
                if (valid) candidate else null
            }
            if (autoFillCompatible && result.all { it == null }) {
                val compat = unlocked.filter { cls == null || it.isCompatibleWith(cls) }
                for (i in 0 until min(3, compat.size)) {
                    result[i] = compat[i]
                }
            }
            return result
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
            val schemaVersion = root.optInt("profileVersion", 2)
            val isLegacyV2 = schemaVersion < ZOMBIE_PROFILE_SCHEMA_VERSION

            val level = root.optInt("level", 1).coerceIn(1, ZOMBIE_MAX_PLAYER_LEVEL)
            val xp = root.optInt("xp", 0).coerceIn(0, ZombiePlayerProfile.xpForNextLevel(level) * 2)
            val credits = root.optInt("credits", if (isLegacyV2) 350 else 0).coerceIn(0, 99_999_999)
            val materials = root.optInt("materials", 0).coerceIn(0, 999_999)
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
                val arr = root.optJSONArray("unlockedWeapons")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        ZombieWeaponDef.fromNameOrNull(arr.optString(i))?.let(::add)
                    }
                } else if (isLegacyV2) {
                    // Сохраняем стартовый пистолет только при миграции старых профилей v2
                    add(ZombieWeaponDef.HVM_001_PISTOL)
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

            val equippedRaw = ArrayList<ZombieWeaponDef?>(3)
            val eqArr = root.optJSONArray("equippedWeapons")
            if (eqArr != null) {
                for (i in 0 until eqArr.length()) {
                    val rawName = if (eqArr.isNull(i)) null else eqArr.optString(i, "")
                    equippedRaw.add(ZombieWeaponDef.fromNameOrNull(rawName))
                }
            }
            val equippedWeapons = ZombiePlayerProfile.normalizeEquippedSlots(
                raw = equippedRaw,
                unlocked = unlockedWeapons,
                cls = selectedClass,
                autoFillCompatible = isLegacyV2
            )

            val unlockedArmors = LinkedHashSet<ZombieArmorDef>().apply {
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
                if (parsed != null && parsed.slot == slot && parsed in unlockedArmors) {
                    equippedArmor[slot] = parsed
                }
            }

            val cases = ArrayList<ZombieLootCase>()
            val casesArr = root.optJSONArray("cases")
            if (casesArr != null) {
                for (i in 0 until casesArr.length()) {
                    val obj = casesArr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    if (id.isEmpty()) continue
                    cases.add(
                        ZombieLootCase(
                            id = id,
                            tier = ZombieCaseTier.fromName(obj.optString("tier")),
                            sourceBoss = ZombieBossType.fromNameOrNull(obj.optString("sourceBoss")),
                            wave = obj.optInt("wave", 1).coerceAtLeast(1),
                            earnedAtMs = obj.optLong("earnedAtMs", 0L)
                        )
                    )
                }
            }

            val claimedIds = ArrayList<String>()
            val claimedArr = root.optJSONArray("claimedCaseGrantIds")
            if (claimedArr != null) {
                for (i in 0 until claimedArr.length()) {
                    val id = claimedArr.optString(i, "").trim()
                    if (id.isNotEmpty()) claimedIds.add(id)
                }
            }

            val starterClasses = LinkedHashSet<ZombieClass>()
            val starterArr = root.optJSONArray("starterGuaranteeClasses")
            if (starterArr != null) {
                for (i in 0 until starterArr.length()) {
                    ZombieClass.entries.firstOrNull { it.name.equals(starterArr.optString(i), ignoreCase = true) }?.let(starterClasses::add)
                }
            } else if (isLegacyV2) {
                // В мигрированных профилях классы с уже имеющимся совместимым оружием не получают повторную стартовую гарантию
                for (cls in ZombieClass.entries) {
                    if (unlockedWeapons.any { it.isCompatibleWith(cls) }) starterClasses.add(cls)
                }
            }

            val jsonBestScore = root.optInt("bestScore", 0).coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE)
            val jsonBestWave = root.optInt("bestWave", 1).coerceAtLeast(1)
            val jsonTotalKills = root.optInt("totalKills", 0).coerceAtLeast(0)

            ZombiePlayerProfile(
                playerName = root.optString("playerName", "").take(20),
                credits = credits,
                materials = materials,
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
                cases = cases,
                claimedCaseGrantIds = claimedIds.takeLast(MAX_CLAIMED_CASE_GRANT_IDS),
                starterGuaranteeClasses = starterClasses,
                bestScore = max(legacyBestScore, jsonBestScore).coerceIn(0, ZOMBIE_MAX_LEADERBOARD_SCORE),
                bestWave = max(legacyBestWave, jsonBestWave).coerceAtLeast(1),
                totalKills = max(legacyTotalKills, jsonTotalKills).coerceAtLeast(0),
                audioEnabled = root.optBoolean("audioEnabled", true),
                autoAimEnabled = root.optBoolean("autoAimEnabled", true),
                deathAnimationEnabled = root.optBoolean("deathAnimationEnabled", true),
                cameraZoom = root.optDouble("cameraZoom", ZOMBIE_CAMERA_ZOOM_DEFAULT.toDouble())
                    .toFloat()
                    .takeIf { it.isFinite() }
                    ?.coerceIn(ZOMBIE_CAMERA_ZOOM_MIN, ZOMBIE_CAMERA_ZOOM_MAX)
                    ?: ZOMBIE_CAMERA_ZOOM_DEFAULT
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
            put("profileVersion", ZOMBIE_PROFILE_SCHEMA_VERSION)
            put("playerName", profile.playerName.take(20))
            put("credits", profile.credits.coerceAtLeast(0))
            put("materials", profile.materials.coerceAtLeast(0))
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
                profile.unlockedWeapons.forEach { put(it.name) }
            })
            put("weaponTiers", JSONObject().apply {
                profile.weaponTiers.forEach { (k, v) -> if (k in profile.unlockedWeapons) put(k.name, v.name) }
            })
            put("weaponLevels", JSONObject().apply {
                profile.weaponLevels.forEach { (k, v) -> if (k in profile.unlockedWeapons) put(k.name, v.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)) }
            })
            put("equippedWeapons", JSONArray().apply {
                ZombiePlayerProfile.normalizeEquippedSlots(
                    profile.equippedWeapons,
                    profile.unlockedWeapons,
                    profile.selectedClass,
                    autoFillCompatible = false
                ).forEach { put(it?.name ?: "") }
            })
            put("unlockedArmors", JSONArray().apply {
                profile.unlockedArmors.forEach { put(it.name) }
            })
            put("armorLevels", JSONObject().apply {
                profile.armorLevels.forEach { (k, v) -> if (k in profile.unlockedArmors) put(k.name, v.coerceIn(1, ZOMBIE_MAX_ITEM_LEVEL)) }
            })
            put("equippedArmor", JSONObject().apply {
                ZombieArmorSlot.entries.forEach { slot ->
                    val piece = profile.equippedArmor[slot]
                    if (piece != null && piece.slot == slot && piece in profile.unlockedArmors) {
                        put(slot.name, piece.name)
                    }
                }
            })
            put("cases", JSONArray().apply {
                profile.cases.forEach { c ->
                    put(JSONObject().apply {
                        put("id", c.id)
                        put("tier", c.tier.name)
                        put("sourceBoss", c.sourceBoss?.name.orEmpty())
                        put("wave", c.wave)
                        put("earnedAtMs", c.earnedAtMs)
                    })
                }
            })
            put("claimedCaseGrantIds", JSONArray().apply {
                profile.claimedCaseGrantIds.takeLast(MAX_CLAIMED_CASE_GRANT_IDS).forEach { put(it) }
            })
            put("starterGuaranteeClasses", JSONArray().apply {
                profile.starterGuaranteeClasses.forEach { put(it.name) }
            })
            put("bestScore", clampedBestScore)
            put("bestWave", clampedBestWave)
            put("totalKills", clampedKills)
            put("audioEnabled", profile.audioEnabled)
            put("autoAimEnabled", profile.autoAimEnabled)
            put("deathAnimationEnabled", profile.deathAnimationEnabled)
            put("cameraZoom", profile.cameraZoom.coerceIn(ZOMBIE_CAMERA_ZOOM_MIN, ZOMBIE_CAMERA_ZOOM_MAX).toDouble())
        }

        prefs.edit()
            .putInt(KEY_ZOMBIE_BEST_SCORE, clampedBestScore)
            .putInt(KEY_ZOMBIE_BEST_WAVE, clampedBestWave)
            .putInt(KEY_ZOMBIE_TOTAL_KILLS, clampedKills)
            .putString(KEY_ZOMBIE_PROFILE_V2, root.toString())
            .apply()
    }
}
