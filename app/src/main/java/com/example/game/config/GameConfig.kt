package com.example.game.config

import com.example.game.model.BuildingType
import com.example.game.model.GameDifficulty
import com.example.game.model.ResearchType
import com.example.game.model.ResourceAmounts
import com.example.game.model.ResourceType
import com.example.game.model.ResourceZoneType
import com.example.game.model.UnitType

object GameConfig {
    // World & Chunking (192x144 tiles, lazy chunking keeps memory low)
    const val CHUNK_SIZE = 16
    const val WORLD_CHUNKS_X = 12 // 192 tiles wide internally
    const val WORLD_CHUNKS_Y = 9 // 144 tiles tall internally
    const val WORLD_WIDTH = CHUNK_SIZE * WORLD_CHUNKS_X
    const val WORLD_HEIGHT = CHUNK_SIZE * WORLD_CHUNKS_Y
    const val ACTIVE_CHUNK_RADIUS = 2
    const val TILE_PIXEL_SIZE = 44f

    // Territory & Peace/War Rules (expansion occurs via founding & conquering settlements)
    const val INITIAL_TERRITORY_RADIUS = 12.5f
    const val SETTLEMENT_SQUARE_HALF_SIZE = 7.5f
    const val REMOTE_SETTLEMENT_RADIUS = 7.5f

    // Passive Market trade income
    const val MARKET_GOLD_TICK_SEC = 10.0f
    const val MARKET_GOLD_PER_LEVEL = 12

    // Settlement conquest spoils & multi-kingdom AI caps
    const val SETTLEMENT_CONQUEST_LOOT_GOLD = 120
    const val SETTLEMENT_CONQUEST_LOOT_WOOD = 90
    const val SETTLEMENT_CONQUEST_LOOT_STONE = 70
    const val SETTLEMENT_CONQUEST_LOOT_FOOD = 60
    const val AI_MAX_SETTLEMENTS = 4
    const val ENEMY_KINGDOM_AI_INTERVAL_SEC = 4.0f
    const val ENEMY_KINGDOM_RAID_INTERVAL_SEC = 70f
    const val PEACE_COMBAT_COOLDOWN_SEC = 5.0f
    const val MIN_WAR_DURATION_SEC = 10.0f
    const val STORAGE_DESTRUCTION_LOSS_RATIO = 0.25f
    const val GUARD_DEFENSE_RADIUS = 6.5f
    const val ROC_EXPLORE_MARGIN_TILES = 8f
    const val ROC_EXPLORE_GRID_STEP = 18
    const val MAX_POPULATION_BASE = 14
    const val HOUSE_POPULATION_BONUS = 6

    // Strategic warfare, diplomacy, intelligence & early warning rules
    const val ALERT_DEDUP_WINDOW_SEC = 28f
    const val MAX_WAR_ALERTS = 30
    const val MAX_BATTLE_LOG = 40
    const val CEASEFIRE_DURATION_SEC = 90f
    const val ALLIANCE_DURATION_SEC = 120f
    const val TOWER_DETECTION_RADIUS = 11.5f
    const val BORDER_WARNING_BUFFER = 5.5f
    const val SIEGE_ENEMY_THRESHOLD = 3
    const val RETREAT_CASUALTY_RATIO = 0.55f
    const val RESERVE_MIN_RATIO = 0.30f
    const val RECOVERY_DURATION_SEC = 25f
    const val MOBILIZATION_TIMEOUT_SEC = 18f
    const val ENEMY_PREP_FOOD = 140
    const val ENEMY_PREP_WOOD = 140
    const val ENEMY_PREP_STONE = 90
    const val ENEMY_PREP_GOLD = 90
    const val ENEMY_MIN_OFFENSIVE_UNITS = 4
    const val INTEL_STALE_SEC = 35f

    // Storage capacity configuration (per resource type)
    const val BASE_TC_STORAGE_CAPACITY = 750
    val STORAGE_CAPACITY_BY_LEVEL = listOf(600, 1100, 1800, 2700, 3800)
    val STORAGE_UPGRADE_DURATION_SEC = listOf(8f, 12f, 16f, 22f)

    // Timed forest regeneration (woodcutting sites only)
    const val FOREST_REGEN_INTERVAL_SEC = 9.0f
    const val FOREST_REGEN_AMOUNT = 14

    // Fixed kingdom mines (guaranteed permanent deposits inside each kingdom)
    const val FIXED_MINE_BASE_AMOUNT = 600
    const val FIXED_MINE_RESERVE_BONUS_PER_LEVEL = 250

    // Tree planting (ghars al-ashjar) inside owned territory
    val TREE_PLANT_COST = ResourceAmounts(food = 15, gold = 5)
    const val TREE_INITIAL_WOOD = 90
    const val TREE_PLANT_MAX_AMOUNT = 260

    data class ResourceSiteLevelDef(
        val level: Int,
        val productionSpeedMult: Float,
        val workerCapacity: Int,
        val extractionEfficiency: Float,
        val upgradeCost: ResourceAmounts,
        val upgradeDurationSec: Float
    )

    val RESOURCE_SITE_LEVELS: List<ResourceSiteLevelDef> = listOf(
        ResourceSiteLevelDef(1, 1.00f, 2, 1.00f, ResourceAmounts(), 0f),
        ResourceSiteLevelDef(2, 1.30f, 3, 1.25f, ResourceAmounts(wood = 60, stone = 40, gold = 30), 6f),
        ResourceSiteLevelDef(3, 1.65f, 4, 1.55f, ResourceAmounts(wood = 110, stone = 85, iron = 30, gold = 75), 10f),
        ResourceSiteLevelDef(4, 2.05f, 5, 1.90f, ResourceAmounts(wood = 180, stone = 140, iron = 75, gold = 150), 15f),
        ResourceSiteLevelDef(5, 2.50f, 6, 2.30f, ResourceAmounts(wood = 260, stone = 210, iron = 120, gold = 280), 22f)
    )

    fun resourceSiteLevelDef(level: Int): ResourceSiteLevelDef =
        RESOURCE_SITE_LEVELS[(level - 1).coerceIn(0, RESOURCE_SITE_LEVELS.lastIndex)]

    // Starting Resources
    val INITIAL_PLAYER_RESOURCES = ResourceAmounts(
        food = 260,
        wood = 280,
        stone = 180,
        iron = 100,
        gold = 120,
        copper = 40,
        coal = 30
    )

    val INITIAL_ENEMY_RESOURCES = ResourceAmounts(
        food = 240,
        wood = 260,
        stone = 160,
        iron = 90,
        gold = 100,
        copper = 35,
        coal = 25
    )

    data class ResourceDef(
        val type: ResourceType,
        val baseNodeAmount: Int,
        val carryCapacity: Int,
        val gatherDurationSec: Float,
        val renewable: Boolean
    )

    val RESOURCE_DEFS: Map<ResourceType, ResourceDef> = mapOf(
        ResourceType.FOOD to ResourceDef(ResourceType.FOOD, 999, 15, 2.2f, true),
        ResourceType.WOOD to ResourceDef(ResourceType.WOOD, 220, 14, 1.8f, false),
        ResourceType.STONE to ResourceDef(ResourceType.STONE, 260, 12, 2.2f, false),
        ResourceType.IRON to ResourceDef(ResourceType.IRON, 220, 10, 2.5f, false),
        ResourceType.GOLD to ResourceDef(ResourceType.GOLD, 200, 10, 2.7f, false),
        ResourceType.COPPER to ResourceDef(ResourceType.COPPER, 210, 11, 2.3f, false),
        ResourceType.COAL to ResourceDef(ResourceType.COAL, 240, 12, 2.1f, false)
    )

    // Agriculture cycle timing (seconds per stage)
    const val FARM_PLANT_SEC = 2.8f
    const val FARM_GROW_1_SEC = 4.2f
    const val FARM_GROW_2_SEC = 4.2f
    const val FARM_HARVEST_FOOD = 28

    data class BuildingDef(
        val type: BuildingType,
        val sizeTiles: Int,
        val cost: ResourceAmounts,
        val buildTimeSec: Float,
        val maxHp: Float,
        val visionRadius: Float,
        val populationBonus: Int = 0,
        val attackDamage: Float = 0f,
        val attackRange: Float = 0f,
        val attackCooldown: Float = 1.6f,
        val canTrain: List<UnitType> = emptyList(),
        val upgradeBaseCost: ResourceAmounts = ResourceAmounts(wood = 60, stone = 50, gold = 30)
    )

    val BUILDING_DEFS: Map<BuildingType, BuildingDef> = mapOf(
        BuildingType.TOWN_CENTER to BuildingDef(
            type = BuildingType.TOWN_CENTER,
            sizeTiles = 3,
            cost = ResourceAmounts(wood = 220, stone = 180),
            buildTimeSec = 24f,
            maxHp = 1400f,
            visionRadius = 16.5f,
            populationBonus = 10,
            canTrain = listOf(UnitType.WORKER),
            upgradeBaseCost = ResourceAmounts(wood = 140, stone = 140, gold = 80)
        ),
        BuildingType.HOUSE to BuildingDef(
            type = BuildingType.HOUSE,
            sizeTiles = 2,
            cost = ResourceAmounts(wood = 45, stone = 15),
            buildTimeSec = 6f,
            maxHp = 260f,
            visionRadius = 6f,
            populationBonus = HOUSE_POPULATION_BONUS,
            upgradeBaseCost = ResourceAmounts(wood = 50, stone = 30)
        ),
        BuildingType.STORAGE to BuildingDef(
            type = BuildingType.STORAGE,
            sizeTiles = 2,
            cost = ResourceAmounts(wood = 60, stone = 40),
            buildTimeSec = 8f,
            maxHp = 380f,
            visionRadius = 7f,
            upgradeBaseCost = ResourceAmounts(wood = 70, stone = 55, iron = 25, gold = 35)
        ),
        BuildingType.FARM to BuildingDef(
            type = BuildingType.FARM,
            sizeTiles = 2,
            cost = ResourceAmounts(wood = 50),
            buildTimeSec = 5.5f,
            maxHp = 180f,
            visionRadius = 5f,
            upgradeBaseCost = ResourceAmounts(wood = 50, gold = 25)
        ),
        BuildingType.BARRACKS to BuildingDef(
            type = BuildingType.BARRACKS,
            sizeTiles = 3,
            cost = ResourceAmounts(wood = 95, stone = 60, iron = 20),
            buildTimeSec = 10f,
            maxHp = 540f,
            visionRadius = 8f,
            canTrain = listOf(UnitType.INFANTRY, UnitType.ARCHER, UnitType.DEMOLITION),
            upgradeBaseCost = ResourceAmounts(wood = 80, stone = 70, iron = 45, gold = 40)
        ),
        BuildingType.TOWER to BuildingDef(
            type = BuildingType.TOWER,
            sizeTiles = 2,
            cost = ResourceAmounts(wood = 45, stone = 90, iron = 20),
            buildTimeSec = 9f,
            maxHp = 620f,
            visionRadius = 11f,
            attackDamage = 20f,
            attackRange = 7.8f,
            attackCooldown = 1.35f,
            upgradeBaseCost = ResourceAmounts(stone = 85, iron = 40, gold = 40)
        ),
        BuildingType.WALL to BuildingDef(
            type = BuildingType.WALL,
            sizeTiles = 1,
            cost = ResourceAmounts(wood = 10, stone = 25),
            buildTimeSec = 3.5f,
            maxHp = 520f,
            visionRadius = 3.5f,
            upgradeBaseCost = ResourceAmounts(stone = 35, iron = 10)
        ),
        BuildingType.GATE to BuildingDef(
            type = BuildingType.GATE,
            sizeTiles = 2,
            cost = ResourceAmounts(wood = 35, stone = 45, iron = 10),
            buildTimeSec = 5.5f,
            maxHp = 640f,
            visionRadius = 5.0f,
            upgradeBaseCost = ResourceAmounts(stone = 55, iron = 20, gold = 15)
        ),
        BuildingType.ROC_NEST to BuildingDef(
            type = BuildingType.ROC_NEST,
            sizeTiles = 3,
            cost = ResourceAmounts(wood = 130, stone = 90, gold = 60),
            buildTimeSec = 12f,
            maxHp = 680f,
            visionRadius = 10f,
            upgradeBaseCost = ResourceAmounts(wood = 100, stone = 80, gold = 80)
        ),
        BuildingType.MARKET to BuildingDef(
            type = BuildingType.MARKET,
            sizeTiles = 3,
            cost = ResourceAmounts(wood = 110, stone = 75, gold = 45),
            buildTimeSec = 10f,
            maxHp = 460f,
            visionRadius = 8f,
            upgradeBaseCost = ResourceAmounts(wood = 90, stone = 70, gold = 70)
        ),
        BuildingType.SETTLEMENT_CENTER to BuildingDef(
            type = BuildingType.SETTLEMENT_CENTER,
            sizeTiles = 3,
            cost = ResourceAmounts(wood = 140, stone = 100, gold = 50),
            buildTimeSec = 14f,
            maxHp = 880f,
            visionRadius = 12f,
            populationBonus = 6,
            canTrain = listOf(UnitType.WORKER),
            upgradeBaseCost = ResourceAmounts(wood = 110, stone = 95, gold = 65)
        )
    )

    data class UnitDef(
        val type: UnitType,
        val cost: ResourceAmounts,
        val trainTimeSec: Float,
        val maxHp: Float,
        val speed: Float,
        val attackDamage: Float,
        val attackRange: Float,
        val attackCooldown: Float,
        val armor: Float,
        val visionRadius: Float,
        val buildingBonusMultiplier: Float = 1f
    )

    val UNIT_DEFS: Map<UnitType, UnitDef> = mapOf(
        UnitType.WORKER to UnitDef(
            type = UnitType.WORKER,
            cost = ResourceAmounts(food = 40),
            trainTimeSec = 4.5f,
            maxHp = 65f,
            speed = 2.65f,
            attackDamage = 4f,
            attackRange = 1.15f,
            attackCooldown = 1.5f,
            armor = 0f,
            visionRadius = 6.5f
        ),
        UnitType.INFANTRY to UnitDef(
            type = UnitType.INFANTRY,
            cost = ResourceAmounts(food = 45, iron = 15, gold = 10),
            trainTimeSec = 5.5f,
            maxHp = 135f,
            speed = 2.75f,
            attackDamage = 15f,
            attackRange = 1.3f,
            attackCooldown = 1.1f,
            armor = 3f,
            visionRadius = 7.5f
        ),
        UnitType.ARCHER to UnitDef(
            type = UnitType.ARCHER,
            cost = ResourceAmounts(food = 40, wood = 35, gold = 15),
            trainTimeSec = 6.0f,
            maxHp = 90f,
            speed = 2.6f,
            attackDamage = 14f,
            attackRange = 5.6f,
            attackCooldown = 1.45f,
            armor = 1f,
            visionRadius = 9.0f
        ),
        UnitType.DEMOLITION to UnitDef(
            type = UnitType.DEMOLITION,
            cost = ResourceAmounts(food = 45, wood = 40, iron = 35, gold = 25),
            trainTimeSec = 8.0f,
            maxHp = 155f,
            speed = 2.15f,
            attackDamage = 24f,
            attackRange = 1.65f,
            attackCooldown = 1.85f,
            armor = 2f,
            visionRadius = 7.0f,
            buildingBonusMultiplier = 3.2f
        )
    )

    // Mythical Roc progression (Levels 1-5) — configurable!
    val ROC_SPEED_BY_LEVEL = listOf(4.2f, 5.4f, 6.8f, 8.4f, 10.2f)
    val ROC_CAPACITY_BY_LEVEL = listOf(20, 50, 100, 200, 500)
    val ROC_VISION_BY_LEVEL = listOf(10.5f, 13.5f, 17.0f, 21.0f, 26.0f)
    val ROC_DEPLOY_INTERVAL_BY_LEVEL = listOf(2.4f, 1.8f, 1.3f, 0.9f, 0.55f)

    data class ResearchDef(
        val type: ResearchType,
        val maxLevel: Int,
        val baseCost: ResourceAmounts,
        val descriptionAr: String
    )

    val RESEARCH_DEFS: Map<ResearchType, ResearchDef> = mapOf(
        ResearchType.WORKER_EFFICIENCY to ResearchDef(
            ResearchType.WORKER_EFFICIENCY, 3,
            ResourceAmounts(food = 70, wood = 50, gold = 35),
            "+20% سرعة جمع وحمل العمال"
        ),
        ResearchType.AGRICULTURE_YIELD to ResearchDef(
            ResearchType.AGRICULTURE_YIELD, 3,
            ResourceAmounts(food = 60, wood = 65, gold = 30),
            "+25% محصول المزارع وسرعة النمو"
        ),
        ResearchType.UNIT_ATTACK to ResearchDef(
            ResearchType.UNIT_ATTACK, 3,
            ResourceAmounts(iron = 55, gold = 45),
            "+20% ضرر الهجوم للوحدات"
        ),
        ResearchType.UNIT_ARMOR to ResearchDef(
            ResearchType.UNIT_ARMOR, 3,
            ResourceAmounts(stone = 50, iron = 60, gold = 40),
            "+2 دروع لكل وحدة عسكرية"
        ),
        ResearchType.UNIT_SPEED to ResearchDef(
            ResearchType.UNIT_SPEED, 3,
            ResourceAmounts(food = 75, gold = 50),
            "+12% سرعة حركة الجيش"
        ),
        ResearchType.ROC_FLIGHT_SPEED to ResearchDef(
            ResearchType.ROC_FLIGHT_SPEED, 4,
            ResourceAmounts(food = 80, wood = 80, gold = 70),
            "يرقي سرعة طيران الرخ (المستوى 1–5)"
        ),
        ResearchType.ROC_CAPACITY to ResearchDef(
            ResearchType.ROC_CAPACITY, 4,
            ResourceAmounts(wood = 110, stone = 60, gold = 90),
            "يرفع سعة حمل الجيش: 20 ← 50 ← 100 ← 200 ← 500"
        ),
        ResearchType.ROC_VISION to ResearchDef(
            ResearchType.ROC_VISION, 4,
            ResourceAmounts(wood = 70, gold = 80),
            "يوسّع مدى الرؤية الجوية للرخ"
        ),
        ResearchType.ROC_DEPLOY_SPEED to ResearchDef(
            ResearchType.ROC_DEPLOY_SPEED, 4,
            ResourceAmounts(iron = 50, gold = 85),
            "يُسرّع وتيرة الإنزال الجوي للأمواج"
        )
    )

    fun researchCost(type: ResearchType, currentLevel: Int): ResourceAmounts {
        val base = RESEARCH_DEFS[type]?.baseCost ?: return ResourceAmounts()
        val mult = 1f + currentLevel * 0.65f
        return base.scale(mult)
    }

    data class AIDifficultyParams(
        val decisionIntervalSec: Float,
        val gatherBonus: Float,
        val minArmyBeforeWar: Int,
        val attackIntervalSec: Float,
        val maxWorkers: Int,
        val peaceGracePeriodSec: Float,
        val waveGrowthPerWave: Int,
        val maxWaveSize: Int
    )

    val AI_DIFFICULTY: Map<GameDifficulty, AIDifficultyParams> = mapOf(
        GameDifficulty.EASY to AIDifficultyParams(
            decisionIntervalSec = 4.5f,
            gatherBonus = 0.8f,
            minArmyBeforeWar = 8,
            attackIntervalSec = 165f,
            maxWorkers = 5,
            peaceGracePeriodSec = 180f,
            waveGrowthPerWave = 1,
            maxWaveSize = 10
        ),
        GameDifficulty.NORMAL to AIDifficultyParams(
            decisionIntervalSec = 3.0f,
            gatherBonus = 1.0f,
            minArmyBeforeWar = 6,
            attackIntervalSec = 120f,
            maxWorkers = 7,
            peaceGracePeriodSec = 120f,
            waveGrowthPerWave = 2,
            maxWaveSize = 14
        ),
        GameDifficulty.HARD to AIDifficultyParams(
            decisionIntervalSec = 2.0f,
            gatherBonus = 1.25f,
            minArmyBeforeWar = 5,
            attackIntervalSec = 85f,
            maxWorkers = 9,
            peaceGracePeriodSec = 75f,
            waveGrowthPerWave = 3,
            maxWaveSize = 20
        )
    )
}
