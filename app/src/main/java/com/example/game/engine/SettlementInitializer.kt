package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.CropStage
import com.example.game.model.EnemyKingdomProfile
import com.example.game.model.Faction
import com.example.game.model.FarmState
import com.example.game.model.MAIN_ENEMY_KINGDOM_ID
import com.example.game.model.ResourceAmounts
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.ResourceZoneType
import com.example.game.model.Settlement
import com.example.game.model.TerrainType
import com.example.game.model.Territory
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitStance
import com.example.game.model.UnitType

/**
 * Generates multiple distinct enemy kingdoms distributed across the world map,
 * each controlling fortified square-bordered settlements complete with town center,
 * houses, warehouse, farm, barracks, walls, gate, defensive towers, resource fields,
 * gathering workers, and stationed defenders.
 */
object SettlementInitializer {

    data class InitResult(
        val profiles: List<EnemyKingdomProfile>,
        val settlements: List<Settlement>,
        val buildings: List<Building>,
        val units: List<UnitEntity>,
        val resourceNodes: List<ResourceNode>,
        val nextSeq: Int
    )

    private data class SettlementSeed(
        val kingdomId: String,
        val nameAr: String,
        val centerX: Int,
        val centerY: Int,
        val zoneType: ResourceZoneType,
        val gateSide: String // "SOUTH", "NORTH", "WEST", "EAST"
    )

    fun createEnemyKingdomsAndSettlements(
        chunks: ChunkManager,
        worldW: Int,
        worldH: Int,
        existingNodes: List<ResourceNode>,
        startSeq: Int,
        difficulty: com.example.game.model.GameDifficulty = com.example.game.model.GameDifficulty.NORMAL
    ): InitResult {
        var seq = startSeq
        val diffParams = GameConfig.AI_DIFFICULTY[difficulty] ?: GameConfig.AI_DIFFICULTY.values.first()
        val baseAttack = diffParams.attackIntervalSec

        val profiles = listOf(
            EnemyKingdomProfile(
                id = MAIN_ENEMY_KINGDOM_ID,
                nameAr = "المملكة القرمزية",
                colorHex = 0xFFD1453B,
                glowColorHex = 0xFFFF7A70,
                capitalCenterX = worldW * 0.875f,
                capitalCenterY = worldH * 0.5f,
                resources = ResourceAmounts(food = 260, wood = 260, stone = 220, iron = 120, gold = 160, copper = 50, coal = 40),
                isMainEnemy = true,
                nextAttackAt = (diffParams.peaceGracePeriodSec + baseAttack * 0.25f) *
                    com.example.game.model.EnemyPersonality.AGGRESSIVE.attackIntervalMult,
                personality = com.example.game.model.EnemyPersonality.AGGRESSIVE
            ),
            EnemyKingdomProfile(
                id = "kingdom_amber",
                nameAr = "مملكة النحاس",
                colorHex = 0xFFD97724,
                glowColorHex = 0xFFFFB74D,
                capitalCenterX = worldW * 0.49f,
                capitalCenterY = worldH * 0.16f,
                resources = ResourceAmounts(food = 240, wood = 250, stone = 200, iron = 110, gold = 140, copper = 65, coal = 45),
                isMainEnemy = false,
                nextAttackAt = (diffParams.peaceGracePeriodSec + baseAttack * 0.25f) *
                    com.example.game.model.EnemyPersonality.MERCHANT.attackIntervalMult,
                personality = com.example.game.model.EnemyPersonality.MERCHANT
            ),
            EnemyKingdomProfile(
                id = "kingdom_violet",
                nameAr = "مملكة الأرجوان",
                colorHex = 0xFF8E44AD,
                glowColorHex = 0xFFD7A1F2,
                capitalCenterX = worldW * 0.49f,
                capitalCenterY = worldH * 0.84f,
                resources = ResourceAmounts(food = 240, wood = 250, stone = 200, iron = 110, gold = 140, copper = 50, coal = 60),
                isMainEnemy = false,
                nextAttackAt = (diffParams.peaceGracePeriodSec + baseAttack * 0.25f) *
                    com.example.game.model.EnemyPersonality.DEFENSIVE.attackIntervalMult,
                personality = com.example.game.model.EnemyPersonality.DEFENSIVE
            )
        )

        val amberY = (worldH * 0.16f).toInt().coerceIn(11, worldH - 12)
        val violetY = (worldH * 0.84f).toInt().coerceIn(11, worldH - 12)
        val crimsonX = (worldW * 0.76f).toInt().coerceIn(12, worldW - 12)
        val seeds = listOf(
            // Kingdom Amber (North) — 2 fortified settlements balanced on both sides of the northern ford
            SettlementSeed("kingdom_amber", "قلعة الشمال النحاسية", (worldW * 0.35f).toInt(), amberY, ResourceZoneType.GOLD_RICH, "SOUTH"),
            SettlementSeed("kingdom_amber", "حصن الجبل الشمالي", (worldW * 0.63f).toInt(), amberY, ResourceZoneType.STONE_RICH, "SOUTH"),
            // Kingdom Crimson (East) — 2 fortified outposts flanking its capital
            SettlementSeed(MAIN_ENEMY_KINGDOM_ID, "ثغر القرمزية الشمالي", crimsonX, (worldH * 0.27f).toInt(), ResourceZoneType.FOREST_RICH, "WEST"),
            SettlementSeed(MAIN_ENEMY_KINGDOM_ID, "ثغر القرمزية الجنوبي", crimsonX, (worldH * 0.73f).toInt(), ResourceZoneType.GOLD_RICH, "WEST"),
            // Kingdom Violet (South) — 2 fortified settlements balanced on both sides of the southern ford
            SettlementSeed("kingdom_violet", "مستوطنة الجنوب الأرجوانية", (worldW * 0.63f).toInt(), violetY, ResourceZoneType.FERTILE_FARM, "NORTH"),
            SettlementSeed("kingdom_violet", "معقل الوادي الجنوبي", (worldW * 0.35f).toInt(), violetY, ResourceZoneType.STONE_RICH, "NORTH")
        )

        val settlements = mutableListOf<Settlement>()
        val buildings = mutableListOf<Building>()
        val units = mutableListOf<UnitEntity>()
        val nodes = existingNodes.toMutableList()
        val half = GameConfig.SETTLEMENT_SQUARE_HALF_SIZE

        seeds.forEachIndexed { idx, seed ->
            val cx = seed.centerX
            val cy = seed.centerY

            // Ensure chunks are loaded and flatten inner ground so walls/buildings never sit on river/mountain
            chunks.updateActiveWindow(cx.toFloat(), cy.toFloat(), 1)
            for (ty in (cy - 7)..(cy + 7)) {
                for (tx in (cx - 7)..(cx + 7)) {
                    if (tx in 1 until worldW - 1 && ty in 1 until worldH - 1 && !chunks.getTerrain(tx, ty).walkable) {
                        chunks.setTerrain(tx, ty, TerrainType.GRASSLAND)
                    }
                }
            }

            // Clear any conflicting existing resource node directly on building slots
            nodes.removeAll { it.tileX in (cx - 6)..(cx + 6) && it.tileY in (cy - 6)..(cy + 6) && !it.isFixedKingdomMine }

            val stlId = "stl_${seed.kingdomId}_${idx + 1}"

            fun addBld(type: BuildingType, tx: Int, ty: Int, hpRatio: Float = 1f): Building {
                val def = GameConfig.BUILDING_DEFS[type]!!
                val b = Building(
                    id = "bld_${seq++}",
                    faction = Faction.ENEMY,
                    ownerKingdomId = seed.kingdomId,
                    type = type,
                    tileX = tx,
                    tileY = ty,
                    sizeTiles = def.sizeTiles,
                    hp = def.maxHp * hpRatio,
                    maxHp = def.maxHp,
                    buildProgress = 1f,
                    isComplete = true,
                    farmState = if (type == BuildingType.FARM) FarmState(stage = CropStage.GROWING_1, progress = 0.45f) else null
                )
                buildings.add(b)
                return b
            }

            // 1. Core Settlement Center (3x3)
            val centerBld = addBld(BuildingType.SETTLEMENT_CENTER, cx - 1, cy - 1)
            // 2. Houses (2x2 each)
            addBld(BuildingType.HOUSE, cx - 4, cy - 4)
            addBld(BuildingType.HOUSE, cx + 3, cy - 4)
            // 3. Warehouse / Storage (2x2)
            addBld(BuildingType.STORAGE, cx - 4, cy + 2)
            // 4. Farm / resource field (2x2)
            val farmBld = addBld(BuildingType.FARM, cx + 3, cy + 2)
            // 5. Barracks (3x3) — allows recruiting soldiers dynamically
            addBld(BuildingType.BARRACKS, cx - 1, cy - 5)
            // 6. Defensive Towers (2x2) guarding opposite corners
            addBld(BuildingType.TOWER, cx + 4, cy - 1)
            addBld(BuildingType.TOWER, cx - 6, cy - 1)

            // 7. Square perimeter Walls + fortified Gate facing the battlefield
            val wLeft = cx - 7
            val wRight = cx + 6
            val wTop = cy - 7
            val wBot = cy + 6
            for (tx in wLeft..wRight) {
                val skipTopGate = seed.gateSide == "NORTH" && tx in (cx - 1)..cx
                val skipBotGate = seed.gateSide == "SOUTH" && tx in (cx - 1)..cx
                if (!skipTopGate && (tx % 2 == 0 || tx == wLeft || tx == wRight)) {
                    addBld(BuildingType.WALL, tx, wTop)
                }
                if (!skipBotGate && (tx % 2 == 0 || tx == wLeft || tx == wRight)) {
                    addBld(BuildingType.WALL, tx, wBot)
                }
            }
            for (ty in (wTop + 1) until wBot) {
                val skipWestGate = seed.gateSide == "WEST" && ty in (cy - 1)..cy
                val skipEastGate = seed.gateSide == "EAST" && ty in (cy - 1)..cy
                if (!skipWestGate && (ty % 2 == 0)) {
                    addBld(BuildingType.WALL, wLeft, ty)
                }
                if (!skipEastGate && (ty % 2 == 0)) {
                    addBld(BuildingType.WALL, wRight, ty)
                }
            }
            when (seed.gateSide) {
                "NORTH" -> addBld(BuildingType.GATE, cx - 1, wTop)
                "SOUTH" -> addBld(BuildingType.GATE, cx - 1, wBot - 1)
                "WEST" -> addBld(BuildingType.GATE, wLeft, cy - 1)
                else -> addBld(BuildingType.GATE, wRight - 1, cy - 1)
            }

            // 8. Resource fields just inside the square corners (gold, stone, wood, iron, copper/coal)
            val fieldDefs = when (seed.zoneType) {
                ResourceZoneType.GOLD_RICH -> listOf(
                    Triple(ResourceType.GOLD, cx - 5, cy + 4),
                    Triple(ResourceType.GOLD, cx + 5, cy + 4),
                    Triple(ResourceType.WOOD, cx - 2, cy + 4),
                    Triple(ResourceType.STONE, cx + 2, cy - 6)
                )
                ResourceZoneType.STONE_RICH -> listOf(
                    Triple(ResourceType.STONE, cx - 5, cy + 4),
                    Triple(ResourceType.IRON, cx + 5, cy + 4),
                    Triple(ResourceType.COPPER, cx - 2, cy + 4),
                    Triple(ResourceType.WOOD, cx + 2, cy - 6)
                )
                ResourceZoneType.FOREST_RICH -> listOf(
                    Triple(ResourceType.WOOD, cx - 5, cy + 4),
                    Triple(ResourceType.WOOD, cx + 5, cy + 4),
                    Triple(ResourceType.COAL, cx - 2, cy + 4),
                    Triple(ResourceType.GOLD, cx + 2, cy - 6)
                )
                else -> listOf(
                    Triple(ResourceType.WOOD, cx - 5, cy + 4),
                    Triple(ResourceType.GOLD, cx + 5, cy + 4),
                    Triple(ResourceType.IRON, cx - 2, cy + 4),
                    Triple(ResourceType.STONE, cx + 2, cy - 6)
                )
            }
            val settlementNodes = mutableListOf<ResourceNode>()
            fieldDefs.forEach { (rType, ntx, nty) ->
                if (nodes.none { it.tileX == ntx && it.tileY == nty } &&
                    buildings.none { ntx in it.tileX until (it.tileX + it.sizeTiles) && nty in it.tileY until (it.tileY + it.sizeTiles) }
                ) {
                    val amt = GameConfig.RESOURCE_DEFS[rType]?.baseNodeAmount ?: 220
                    val node = ResourceNode(
                        id = "stl_res_${seq++}",
                        type = rType,
                        tileX = ntx,
                        tileY = nty,
                        remaining = amt,
                        maxAmount = amt
                    )
                    nodes.add(node)
                    settlementNodes.add(node)
                }
            }

            // 9. Workers (already gathering local resource field + working farm)
            val workerDef = GameConfig.UNIT_DEFS[UnitType.WORKER]!!
            val firstNode = settlementNodes.firstOrNull()
            units.add(
                UnitEntity(
                    id = "u_${seq++}",
                    faction = Faction.ENEMY,
                    ownerKingdomId = seed.kingdomId,
                    type = UnitType.WORKER,
                    x = cx - 2.2f,
                    y = cy + 2.4f,
                    hp = workerDef.maxHp,
                    maxHp = workerDef.maxHp,
                    activity = if (firstNode != null) UnitActivity.GATHERING else UnitActivity.IDLE,
                    targetEntityId = firstNode?.id,
                    targetX = firstNode?.let { it.tileX + 0.5f },
                    targetY = firstNode?.let { it.tileY + 0.5f }
                )
            )
            units.add(
                UnitEntity(
                    id = "u_${seq++}",
                    faction = Faction.ENEMY,
                    ownerKingdomId = seed.kingdomId,
                    type = UnitType.WORKER,
                    x = farmBld.centerX - 0.5f,
                    y = farmBld.centerY + 0.5f,
                    hp = workerDef.maxHp,
                    maxHp = workerDef.maxHp,
                    activity = UnitActivity.FARMING,
                    targetEntityId = farmBld.id,
                    targetX = farmBld.centerX,
                    targetY = farmBld.centerY
                )
            )

            // 10. Garrisoned defenders (2 Infantry + 1 Archer) guarding the settlement
            val infDef = GameConfig.UNIT_DEFS[UnitType.INFANTRY]!!
            val archDef = GameConfig.UNIT_DEFS[UnitType.ARCHER]!!
            listOf(
                Triple(UnitType.INFANTRY, cx + 2.6f, cy + 0.5f),
                Triple(UnitType.INFANTRY, cx - 2.6f, cy + 0.5f),
                Triple(UnitType.ARCHER, cx + 0.4f, cy + 2.9f)
            ).forEach { (uType, ux, uy) ->
                val def = if (uType == UnitType.ARCHER) archDef else infDef
                units.add(
                    UnitEntity(
                        id = "u_${seq++}",
                        faction = Faction.ENEMY,
                        ownerKingdomId = seed.kingdomId,
                        type = uType,
                        x = ux,
                        y = uy,
                        hp = def.maxHp,
                        maxHp = def.maxHp,
                        activity = UnitActivity.GUARDING,
                        stance = UnitStance.GUARD,
                        guardX = ux,
                        guardY = uy
                    )
                )
            }

            settlements.add(
                Settlement(
                    id = stlId,
                    nameAr = seed.nameAr,
                    faction = Faction.ENEMY,
                    ownerKingdomId = seed.kingdomId,
                    originalKingdomId = seed.kingdomId,
                    zoneType = seed.zoneType,
                    centerBuildingId = centerBld.id,
                    baseTerritory = Territory(cx + 0.5f, cy + 0.5f, half, isSquare = true),
                    storedResources = ResourceAmounts(
                        food = 90,
                        wood = 110,
                        stone = 85,
                        iron = 40,
                        gold = 100,
                        copper = 25,
                        coal = 20
                    )
                )
            )
        }

        return InitResult(
            profiles = profiles,
            settlements = settlements,
            buildings = buildings,
            units = units,
            resourceNodes = nodes,
            nextSeq = seq
        )
    }
}
