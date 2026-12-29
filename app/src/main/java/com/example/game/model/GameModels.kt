package com.example.game.model

import com.squareup.moshi.JsonClass

enum class Faction {
    PLAYER,
    ENEMY
}

enum class ResourceType(val labelAr: String) {
    FOOD("غذاء"),
    WOOD("خشب"),
    STONE("حجر"),
    IRON("حديد"),
    GOLD("ذهب"),
    COPPER("نحاس"),
    COAL("فحم")
}

/**
 * Expandable registry for future strategic resources not yet in active production.
 */
enum class PlannedResourceType(val labelAr: String, val implemented: Boolean) {
    HORSES("خيول", false)
}

enum class TerrainType(val walkable: Boolean) {
    GRASSLAND(true),
    FOREST(true),
    AGRICULTURAL(true),
    ROCKY(true),
    MOUNTAIN(false),
    RIVER(false),
    LAKE(false)
}

enum class FogState {
    UNEXPLORED,
    EXPLORED,
    VISIBLE
}

enum class HistoricalAge(val labelAr: String, val order: Int, val implementedInPhase1: Boolean) {
    PREHISTORIC("عصر ما قبل التاريخ", 0, false),
    ANCIENT("العصر القديم", 1, true),
    CLASSICAL("العصر الكلاسيكي", 2, false),
    MEDIEVAL("العصور الوسطى", 3, false),
    INDUSTRIAL("العصر الصناعي", 4, false),
    MODERN("العصر الحديث", 5, false),
    FUTURE("عصر المستقبل", 6, false)
}

enum class BuildingType(val labelAr: String) {
    TOWN_CENTER("المركز الرئيسي"),
    SETTLEMENT_CENTER("مركز استيطاني"),
    HOUSE("منزل"),
    STORAGE("مخزن موارد"),
    MARKET("السوق"),
    FARM("مزرعة"),
    BARRACKS("ثكنة عسكرية"),
    TOWER("برج دفاعي"),
    WALL("سور حجري"),
    GATE("بوابة حصينة"),
    ROC_NEST("عش الرخ")
}

enum class ResourceZoneType(val labelAr: String) {
    GOLD_RICH("أرض غنية بالذهب"),
    FOREST_RICH("أرض غنية بالغابات"),
    STONE_RICH("أرض غنية بالحجر"),
    FERTILE_FARM("أرض زراعية خصبة"),
    STANDARD("أرض عادية للبناء")
}

enum class UnitType(val labelAr: String, val isMilitary: Boolean) {
    WORKER("عامل", false),
    INFANTRY("مشاة", true),
    ARCHER("رامي سهام", true),
    DEMOLITION("وحدة هدم", true)
}

enum class CropStage(val labelAr: String) {
    EMPTY("فارغة"),
    PLANTING("زراعة"),
    GROWING_1("نمو مبكر"),
    GROWING_2("نمو متوسط"),
    READY_TO_HARVEST("جاهزة للحصاد")
}

enum class PeaceWarState(val labelAr: String) {
    PEACE("سلام"),
    WAR("حرب"),
    RETURNING_TO_PEACE("عودة للسلام")
}

enum class DiplomaticStance(val labelAr: String) {
    WAR("حرب"),
    NEUTRAL("محايدة"),
    CEASEFIRE("هدنة"),
    ALLY("حليفة")
}

enum class WarPhase(val labelAr: String) {
    PEACE("سلم وبناء"),
    MILITARY_PREPARATION("استعداد عسكري"),
    MOBILIZATION("تعبئة وتجميع"),
    ADVANCE("تقدّم الجيش"),
    ATTACK("هجوم واشتباك"),
    RETREAT("انسحاب تكتيكي"),
    RECOVERY("إعادة بناء وتعافٍ")
}

enum class WarAlertType(val titleAr: String, val severity: Int) {
    PREPARING_WAR("العدو يستعد للحرب", 2),
    MOBILIZING_FORCES("العدو يجمع قواته العسكرية", 2),
    BORDER_MOVEMENT("تحركات عسكرية بالقرب من حدودك", 2),
    ARMY_ADVANCING("جيش معادٍ يتقدم نحو مستوطنتك", 3),
    SETTLEMENT_UNDER_ATTACK("مستوطنتك تتعرض للهجوم", 3),
    SETTLEMENT_BESIEGED("العدو يحاصر المستوطنة", 3),
    DEFENSES_BREACHED("تم اختراق الدفاعات", 3),
    ENEMY_RETREATING("العدو ينسحب", 1),
    PREPARING_RECLAIM("العدو يستعد لاستعادة مستوطنته المفقودة", 2),
    SETTLEMENT_CONQUERED("تم غزو مستوطنتك", 3)
}

@JsonClass(generateAdapter = true)
data class DiplomaticRelation(
    val kingdomA: String,
    val kingdomB: String,
    val stance: DiplomaticStance,
    val updatedAt: Float = 0f,
    val ceasefireUntil: Float = 0f,
    val allianceUntil: Float = 0f,
    val sharedEnemyId: String? = null
) {
    fun matches(a: String, b: String): Boolean =
        (kingdomA == a && kingdomB == b) || (kingdomA == b && kingdomB == a)
}

@JsonClass(generateAdapter = true)
data class WarAlert(
    val id: String,
    val type: WarAlertType,
    val messageAr: String,
    val kingdomId: String? = null,
    val settlementId: String? = null,
    val worldX: Float,
    val worldY: Float,
    val timestamp: Float,
    val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class DetectedEnemyIntel(
    val kingdomId: String,
    val lastSeenAt: Float,
    val lastSeenX: Float,
    val lastSeenY: Float,
    val observedPhase: WarPhase,
    val observedForceCount: Int,
    val targetSettlementId: String? = null,
    val isActiveMovement: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BattleLogEntry(
    val id: String,
    val messageAr: String,
    val timestamp: Float,
    val worldX: Float,
    val worldY: Float,
    val isCritical: Boolean = false
)

enum class GameDifficulty(val labelAr: String) {
    EASY("سهل"),
    NORMAL("عادي"),
    HARD("صعب")
}

enum class EnemyPersonality(
    val labelAr: String,
    val reserveRatio: Float,
    val retreatCasualtyRatio: Float,
    val minStrengthRatio: Float,
    val minArmyMult: Float,
    val attackIntervalMult: Float,
    val resourceWeightMult: Float,
    val weaknessWeightMult: Float,
    val towerTargetCount: Int,
    val prefersMarket: Boolean
) {
    AGGRESSIVE(
        labelAr = "مهاجم",
        reserveRatio = 0.25f,
        retreatCasualtyRatio = 0.62f,
        minStrengthRatio = 0.60f,
        minArmyMult = 0.85f,
        attackIntervalMult = 0.85f,
        resourceWeightMult = 0.8f,
        weaknessWeightMult = 1.45f,
        towerTargetCount = 2,
        prefersMarket = false
    ),
    DEFENSIVE(
        labelAr = "مدافع",
        reserveRatio = 0.50f,
        retreatCasualtyRatio = 0.38f,
        minStrengthRatio = 1.00f,
        minArmyMult = 1.35f,
        attackIntervalMult = 1.30f,
        resourceWeightMult = 0.7f,
        weaknessWeightMult = 1.0f,
        towerTargetCount = 3,
        prefersMarket = false
    ),
    MERCHANT(
        labelAr = "تاجر",
        reserveRatio = 0.40f,
        retreatCasualtyRatio = 0.42f,
        minStrengthRatio = 0.85f,
        minArmyMult = 1.20f,
        attackIntervalMult = 1.15f,
        resourceWeightMult = 2.4f,
        weaknessWeightMult = 1.2f,
        towerTargetCount = 2,
        prefersMarket = true
    )
}

enum class ResearchType(val labelAr: String, val category: ResearchCategory) {
    WORKER_EFFICIENCY("كفاءة العمال", ResearchCategory.ECONOMY),
    AGRICULTURE_YIELD("إنتاجية الزراعة", ResearchCategory.ECONOMY),
    UNIT_ATTACK("هجوم الوحدات", ResearchCategory.MILITARY),
    UNIT_ARMOR("دروع الوحدات", ResearchCategory.MILITARY),
    UNIT_SPEED("سرعة الوحدات", ResearchCategory.MILITARY),
    ROC_FLIGHT_SPEED("سرعة طيران الرخ", ResearchCategory.ROC),
    ROC_CAPACITY("سعة حمل الرخ", ResearchCategory.ROC),
    ROC_VISION("مدى رؤية الرخ", ResearchCategory.ROC),
    ROC_DEPLOY_SPEED("سرعة إنزال الرخ", ResearchCategory.ROC)
}

enum class ResearchCategory {
    ECONOMY,
    MILITARY,
    ROC
}

@JsonClass(generateAdapter = true)
data class ResourceAmounts(
    val food: Int = 0,
    val wood: Int = 0,
    val stone: Int = 0,
    val iron: Int = 0,
    val gold: Int = 0,
    val copper: Int = 0,
    val coal: Int = 0
) {
    operator fun get(type: ResourceType): Int = when (type) {
        ResourceType.FOOD -> food
        ResourceType.WOOD -> wood
        ResourceType.STONE -> stone
        ResourceType.IRON -> iron
        ResourceType.GOLD -> gold
        ResourceType.COPPER -> copper
        ResourceType.COAL -> coal
    }

    fun withAdded(type: ResourceType, delta: Int): ResourceAmounts = when (type) {
        ResourceType.FOOD -> copy(food = (food + delta).coerceAtLeast(0))
        ResourceType.WOOD -> copy(wood = (wood + delta).coerceAtLeast(0))
        ResourceType.STONE -> copy(stone = (stone + delta).coerceAtLeast(0))
        ResourceType.IRON -> copy(iron = (iron + delta).coerceAtLeast(0))
        ResourceType.GOLD -> copy(gold = (gold + delta).coerceAtLeast(0))
        ResourceType.COPPER -> copy(copper = (copper + delta).coerceAtLeast(0))
        ResourceType.COAL -> copy(coal = (coal + delta).coerceAtLeast(0))
    }

    fun canAfford(cost: ResourceAmounts): Boolean =
        food >= cost.food &&
            wood >= cost.wood &&
            stone >= cost.stone &&
            iron >= cost.iron &&
            gold >= cost.gold &&
            copper >= cost.copper &&
            coal >= cost.coal

    fun subtract(cost: ResourceAmounts): ResourceAmounts = ResourceAmounts(
        food = (food - cost.food).coerceAtLeast(0),
        wood = (wood - cost.wood).coerceAtLeast(0),
        stone = (stone - cost.stone).coerceAtLeast(0),
        iron = (iron - cost.iron).coerceAtLeast(0),
        gold = (gold - cost.gold).coerceAtLeast(0),
        copper = (copper - cost.copper).coerceAtLeast(0),
        coal = (coal - cost.coal).coerceAtLeast(0)
    )

    fun plus(other: ResourceAmounts): ResourceAmounts = ResourceAmounts(
        food = food + other.food,
        wood = wood + other.wood,
        stone = stone + other.stone,
        iron = iron + other.iron,
        gold = gold + other.gold,
        copper = copper + other.copper,
        coal = coal + other.coal
    )

    fun scale(factor: Float): ResourceAmounts = ResourceAmounts(
        food = (food * factor).toInt(),
        wood = (wood * factor).toInt(),
        stone = (stone * factor).toInt(),
        iron = (iron * factor).toInt(),
        gold = (gold * factor).toInt(),
        copper = (copper * factor).toInt(),
        coal = (coal * factor).toInt()
    )
}

@JsonClass(generateAdapter = true)
data class Vec2(
    val x: Float = 0f,
    val y: Float = 0f
)

@JsonClass(generateAdapter = true)
data class ResourceNode(
    val id: String,
    val type: ResourceType,
    val tileX: Int,
    val tileY: Int,
    val remaining: Int,
    val maxAmount: Int,
    val level: Int = 1,
    val upgradeRemainingSec: Float = 0f,
    val upgradeTotalSec: Float = 0f,
    val regenerationTimerSec: Float = 0f,
    val isDepleted: Boolean = false,
    val isFixedKingdomMine: Boolean = false,
    val isPlantedTree: Boolean = false
) {
    val isUpgrading: Boolean get() = upgradeRemainingSec > 0f
}

@JsonClass(generateAdapter = true)
data class ChunkCoord(
    val cx: Int,
    val cy: Int
)

@JsonClass(generateAdapter = true)
data class ChunkSnapshot(
    val cx: Int,
    val cy: Int,
    val tiles: List<TerrainType>,
    val fog: List<FogState>,
    val modified: Boolean = false
)

@JsonClass(generateAdapter = true)
data class FarmState(
    val stage: CropStage = CropStage.EMPTY,
    val progress: Float = 0f,
    val assignedWorkerId: String? = null,
    val cyclesCompleted: Int = 0
)

@JsonClass(generateAdapter = true)
data class TrainingOrder(
    val unitType: UnitType,
    val remainingTime: Float,
    val totalTime: Float
)

enum class RallyPointTargetType(val labelAr: String) {
    GROUND("أرض خالية"),
    RESOURCE("موقع موارد"),
    FOREST("غابة"),
    FARM("مزرعة")
}

@JsonClass(generateAdapter = true)
data class RallyPoint(
    val x: Float,
    val y: Float,
    val targetType: RallyPointTargetType = RallyPointTargetType.GROUND,
    val targetEntityId: String? = null
)

@JsonClass(generateAdapter = true)
data class Building(
    val id: String,
    val faction: Faction,
    val type: BuildingType,
    val tileX: Int,
    val tileY: Int,
    val sizeTiles: Int,
    val hp: Float,
    val maxHp: Float,
    val buildProgress: Float,
    val isComplete: Boolean,
    val level: Int = 1,
    val farmState: FarmState? = null,
    val trainingQueue: List<TrainingOrder> = emptyList(),
    val attackCooldown: Float = 0f,
    val lastCombatTime: Float = -999f,
    val upgradeRemainingSec: Float = 0f,
    val upgradeTotalSec: Float = 0f,
    val rallyPoint: RallyPoint? = null,
    val ownerKingdomId: String = ""
) {
    val centerX: Float get() = tileX + sizeTiles * 0.5f
    val centerY: Float get() = tileY + sizeTiles * 0.5f
    val isUpgrading: Boolean get() = upgradeRemainingSec > 0f
    val effectiveKingdomId: String get() = effectiveKingdomId(faction, ownerKingdomId)
}

enum class UnitActivity {
    IDLE,
    MOVING,
    GATHERING,
    RETURNING_RESOURCE,
    BUILDING,
    REPAIRING,
    FARMING,
    ATTACKING,
    HOLDING,
    GUARDING,
    LOADED_IN_ROC,
    RETREATING
}

enum class UnitStance(val labelAr: String) {
    NORMAL("هجومي"),
    HOLD_POSITION("ثبات"),
    GUARD("حراسة")
}

enum class AttackPriority(val labelAr: String) {
    DEFAULT("تلقائي"),
    TOWERS("الأبراج"),
    ECONOMIC("المباني الاقتصادية")
}

@JsonClass(generateAdapter = true)
data class UnitEntity(
    val id: String,
    val faction: Faction,
    val type: UnitType,
    val x: Float,
    val y: Float,
    val hp: Float,
    val maxHp: Float,
    val activity: UnitActivity = UnitActivity.IDLE,
    val targetX: Float? = null,
    val targetY: Float? = null,
    val path: List<Vec2> = emptyList(),
    val targetEntityId: String? = null,
    val carryingType: ResourceType? = null,
    val carryingAmount: Int = 0,
    val attackCooldown: Float = 0f,
    val gatherTimer: Float = 0f,
    val isDeployedOutside: Boolean = false,
    val facingRight: Boolean = true,
    val animPhase: Float = 0f,
    val stance: UnitStance = UnitStance.NORMAL,
    val attackPriority: AttackPriority = AttackPriority.DEFAULT,
    val guardX: Float? = null,
    val guardY: Float? = null,
    val attackMoveX: Float? = null,
    val attackMoveY: Float? = null,
    val isAttackMoving: Boolean = false,
    val ownerKingdomId: String = "",
    val manuallyStopped: Boolean = false
) {
    val effectiveKingdomId: String get() = effectiveKingdomId(faction, ownerKingdomId)
}

@JsonClass(generateAdapter = true)
data class DeploymentQueueItem(
    val unitId: String,
    val unitType: UnitType,
    val priorityOrder: Int
)

@JsonClass(generateAdapter = true)
data class ActiveDeployment(
    val dropX: Float,
    val dropY: Float,
    val attackTargetId: String? = null,
    val targetX: Float? = null,
    val targetY: Float? = null,
    val queue: List<DeploymentQueueItem> = emptyList(),
    val waveSize: Int = 3,
    val timer: Float = 0f,
    val deployedCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class RocState(
    val faction: Faction,
    val x: Float,
    val y: Float,
    val targetX: Float? = null,
    val targetY: Float? = null,
    val speedLevel: Int = 1,
    val capacityLevel: Int = 1,
    val visionLevel: Int = 1,
    val deploySpeedLevel: Int = 1,
    val loadedUnitIds: List<String> = emptyList(),
    val priorityOrder: List<UnitType> = listOf(UnitType.DEMOLITION, UnitType.INFANTRY, UnitType.ARCHER),
    val activeDeployment: ActiveDeployment? = null,
    val waveSize: Int = 3,
    val wingPhase: Float = 0f,
    val facingRight: Boolean = true,
    val isRecalling: Boolean = false,
    val autoExplore: Boolean = false,
    val exploreCursor: Int = 0
)

@JsonClass(generateAdapter = true)
data class Territory(
    val centerX: Float,
    val centerY: Float,
    val radius: Float,
    val isSquare: Boolean = false
) {
    fun contains(x: Float, y: Float): Boolean {
        val dx = x - centerX
        val dy = y - centerY
        return if (isSquare) {
            kotlin.math.abs(dx) <= radius && kotlin.math.abs(dy) <= radius
        } else {
            (dx * dx + dy * dy) <= radius * radius
        }
    }
}

@JsonClass(generateAdapter = true)
data class ExpansionZone(
    val id: String,
    val zoneType: ResourceZoneType = ResourceZoneType.STANDARD,
    val centerX: Float,
    val centerY: Float,
    val radius: Float
) {
    fun contains(x: Float, y: Float): Boolean =
        kotlin.math.abs(x - centerX) <= radius && kotlin.math.abs(y - centerY) <= radius
}

@JsonClass(generateAdapter = true)
data class EnemyKingdomProfile(
    val id: String,
    val nameAr: String,
    val colorHex: Long,
    val glowColorHex: Long,
    val capitalCenterX: Float,
    val capitalCenterY: Float,
    val resources: ResourceAmounts = ResourceAmounts(),
    val isMainEnemy: Boolean = false,
    val aiTimer: Float = 0f,
    val nextAttackAt: Float = 85f,
    val lastRaidedAt: Float = -999f,
    val isCounterAttacking: Boolean = false,
    val defeated: Boolean = false,
    val warPhase: WarPhase = WarPhase.PEACE,
    val warPhaseStartedAt: Float = 0f,
    val targetSettlementId: String? = null,
    val targetKingdomId: String? = null,
    val militaryPower: Int = 0,
    val reserveCount: Int = 0,
    val stagingX: Float? = null,
    val stagingY: Float? = null,
    val initialWaveSize: Int = 0,
    val activeAttackerIds: List<String> = emptyList(),
    val rallyCompleted: Boolean = false,
    val personality: EnemyPersonality = EnemyPersonality.AGGRESSIVE
)

@JsonClass(generateAdapter = true)
data class Settlement(
    val id: String,
    val nameAr: String,
    val faction: Faction,
    val ownerKingdomId: String = "",
    val originalKingdomId: String? = null,
    val zoneType: ResourceZoneType = ResourceZoneType.STANDARD,
    val centerBuildingId: String? = null,
    val baseTerritory: Territory,
    val expandedTerritories: List<Territory> = emptyList(),
    val storedResources: ResourceAmounts = ResourceAmounts(),
    val conqueredCount: Int = 0
) {
    val effectiveKingdomId: String get() = effectiveKingdomId(faction, ownerKingdomId)
    fun allTerritories(): List<Territory> = listOf(baseTerritory) + expandedTerritories
    fun containsPoint(x: Float, y: Float): Boolean =
        baseTerritory.contains(x, y) || expandedTerritories.any { it.contains(x, y) }
}

const val PLAYER_KINGDOM_ID = "player"
const val MAIN_ENEMY_KINGDOM_ID = "kingdom_crimson"

fun effectiveKingdomId(faction: Faction, ownerKingdomId: String): String =
    when {
        ownerKingdomId.isNotEmpty() -> ownerKingdomId
        faction == Faction.PLAYER -> PLAYER_KINGDOM_ID
        else -> MAIN_ENEMY_KINGDOM_ID
    }

fun areHostile(aFaction: Faction, aKingdomId: String, bFaction: Faction, bKingdomId: String): Boolean {
    if (aFaction != bFaction) return true
    if (aFaction == Faction.ENEMY) {
        return effectiveKingdomId(aFaction, aKingdomId) != effectiveKingdomId(bFaction, bKingdomId)
    }
    return false
}

@JsonClass(generateAdapter = true)
data class KingdomState(
    val faction: Faction,
    val age: HistoricalAge = HistoricalAge.ANCIENT,
    val resources: ResourceAmounts,
    val territory: Territory,
    val settlements: List<Settlement> = emptyList(),
    val peaceWarState: PeaceWarState = PeaceWarState.PEACE,
    val warDeclaredBySelf: Boolean = false,
    val warStartedAt: Float = -999f,
    val lastCombatTime: Float = -999f,
    val peaceReturnRequested: Boolean = false,
    val researchLevels: Map<ResearchType, Int> = emptyMap(),
    val populationCap: Int = 15,
    val defeated: Boolean = false
) {
    fun researchLevel(type: ResearchType): Int = researchLevels[type] ?: 0
    fun mainTerritories(): List<Territory> = listOf(territory)
    fun allTerritories(): List<Territory> =
        listOf(territory) + settlements.flatMap { it.allTerritories() }
    fun containsMainKingdomPoint(x: Float, y: Float): Boolean =
        territory.contains(x, y)
    fun containsPoint(x: Float, y: Float): Boolean =
        containsMainKingdomPoint(x, y) || settlements.any { it.containsPoint(x, y) }
}

@JsonClass(generateAdapter = true)
data class Projectile(
    val id: String,
    val faction: Faction,
    val fromX: Float,
    val fromY: Float,
    val toX: Float,
    val toY: Float,
    val progress: Float = 0f,
    val speed: Float = 3.2f,
    val targetId: String? = null,
    val damage: Float = 0f,
    val isTowerShot: Boolean = false,
    val ownerKingdomId: String = ""
)

@JsonClass(generateAdapter = true)
data class VisualEffect(
    val id: String,
    val kind: FxKind,
    val x: Float,
    val y: Float,
    val life: Float,
    val maxLife: Float,
    val label: String = ""
)

enum class FxKind {
    HIT,
    EXPLOSION,
    DROP_RING,
    GATHER_SPARK,
    TEXT_POP,
    BUILD_DUST
}

@JsonClass(generateAdapter = true)
data class AIState(
    val difficulty: GameDifficulty = GameDifficulty.NORMAL,
    val decisionTimer: Float = 0f,
    val waveCounter: Int = 0,
    val lastScoutAngle: Float = 0f,
    val nextAttackAt: Float = 140f,
    val isAttacking: Boolean = false
)

@JsonClass(generateAdapter = true)
data class GraphicsSettings(
    val highQualityTerrain: Boolean = true,
    val showParticles: Boolean = true,
    val showGridLines: Boolean = false,
    val maxPopulationLimit: Int = 120,
    val soundEnabled: Boolean = true
)

@JsonClass(generateAdapter = true)
data class GameState(
    val seed: Long,
    val elapsedTime: Float = 0f,
    val difficulty: GameDifficulty = GameDifficulty.NORMAL,
    val worldWidth: Int,
    val worldHeight: Int,
    val playerKingdom: KingdomState,
    val enemyKingdom: KingdomState,
    val enemyKingdomProfiles: List<EnemyKingdomProfile> = emptyList(),
    val buildings: List<Building> = emptyList(),
    val units: List<UnitEntity> = emptyList(),
    val resourceNodes: List<ResourceNode> = emptyList(),
    val expansionZones: List<ExpansionZone> = emptyList(),
    val playerRoc: RocState,
    val enemyRoc: RocState,
    val projectiles: List<Projectile> = emptyList(),
    val effects: List<VisualEffect> = emptyList(),
    val aiState: AIState = AIState(),
    val modifiedChunks: List<ChunkSnapshot> = emptyList(),
    val nextEntitySeq: Int = 1,
    val marketGoldTimer: Float = 0f,
    val statusMessageAr: String = "ابدأ بتوسيع مملكتك وتطوير طائر الرخ",
    val outcome: MatchOutcome = MatchOutcome.ONGOING,
    val settings: GraphicsSettings = GraphicsSettings(),
    val diplomaticRelations: List<DiplomaticRelation> = emptyList(),
    val warAlerts: List<WarAlert> = emptyList(),
    val detectedIntel: List<DetectedEnemyIntel> = emptyList(),
    val battleLog: List<BattleLogEntry> = emptyList(),
    val threatenedSettlementIds: List<String> = emptyList(),
    val activeBattlePoints: List<Vec2> = emptyList(),
    val autoWorkEnabled: Boolean = true,
    val armyGroups: List<ArmyGroup> = emptyList()
) {
    fun kingdom(faction: Faction): KingdomState =
        if (faction == Faction.PLAYER) playerKingdom else enemyKingdom

    fun roc(faction: Faction): RocState =
        if (faction == Faction.PLAYER) playerRoc else enemyRoc

    fun enemyProfile(kingdomId: String): EnemyKingdomProfile? {
        val eff = kingdomId.ifEmpty { MAIN_ENEMY_KINGDOM_ID }
        return enemyKingdomProfiles.find { it.id == eff }
    }

    fun allSettlements(): List<Settlement> = playerKingdom.settlements + enemyKingdom.settlements
}

enum class MatchOutcome {
    ONGOING,
    VICTORY,
    DEFEAT
}

enum class CommandMode {
    NORMAL,
    PLACE_BUILDING,
    SET_ROC_DESTINATION,
    SET_DEPLOYMENT_POINT,
    ORDER_ATTACK_MOVE,
    ORDER_GROUP_ATTACK,
    ORDER_GUARD_LOCATION,
    SET_RALLY_POINT,
    PLANT_TREE
}

@JsonClass(generateAdapter = true)
data class ArmyGroup(
    val slot: Int,
    val unitIds: List<String> = emptyList()
)
