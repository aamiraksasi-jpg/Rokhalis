package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FarmState
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.MatchOutcome
import com.example.game.model.RallyPoint
import com.example.game.model.RallyPointTargetType
import com.example.game.model.ResourceType
import com.example.game.model.TerrainType
import com.example.game.model.TrainingOrder
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.game.model.VisualEffect
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class BuildingManager(
    private val resourceManager: ResourceManager,
    private val territoryManager: TerritoryManager
) {

    fun placeBuilding(
        state: GameState,
        chunks: ChunkManager,
        faction: Faction,
        type: BuildingType,
        tileX: Int,
        tileY: Int,
        ownerKingdomId: String = ""
    ): GameState {
        if (!territoryManager.canPlaceBuilding(state, chunks, faction, type, tileX, tileY)) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا يمكن البناء هنا: يجب أن يكون داخل حدود المملكة أو في أرض محايدة صالحة لتأسيس مستوطنة")
            } else state
        }
        val def = GameConfig.BUILDING_DEFS[type] ?: return state
        val spent = resourceManager.trySpend(state, faction, def.cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لبناء ${type.labelAr}")
        } else state

        val resolvedKingdomId = com.example.game.model.effectiveKingdomId(faction, ownerKingdomId)
        val id = "bld_${spent.nextEntitySeq}"
        val newBuilding = Building(
            id = id,
            faction = faction,
            ownerKingdomId = resolvedKingdomId,
            type = type,
            tileX = tileX,
            tileY = tileY,
            sizeTiles = def.sizeTiles,
            hp = def.maxHp * 0.25f,
            maxHp = def.maxHp,
            buildProgress = 0.05f,
            isComplete = false,
            farmState = if (type == BuildingType.FARM) FarmState() else null
        )

        // Automatically dispatch nearest idle/gathering worker to build
        val worker = spent.units
            .filter { it.faction == faction && it.type == UnitType.WORKER && it.activity != UnitActivity.LOADED_IN_ROC }
            .minByOrNull {
                val isIdleBias = if (it.activity == UnitActivity.IDLE) 0f else 12f
                val dx = it.x - newBuilding.centerX
                val dy = it.y - newBuilding.centerY
                dx * dx + dy * dy + isIdleBias * isIdleBias
            }

        val updatedUnits = if (worker != null) {
            spent.units.map { u ->
                if (u.id == worker.id) {
                    u.copy(
                        activity = UnitActivity.BUILDING,
                        targetEntityId = id,
                        targetX = newBuilding.centerX,
                        targetY = newBuilding.centerY,
                        path = emptyList()
                    )
                } else u
            }
        } else spent.units

        val fx = VisualEffect(
            id = "fx_${spent.nextEntitySeq + 1}",
            kind = FxKind.BUILD_DUST,
            x = newBuilding.centerX,
            y = newBuilding.centerY,
            life = 0.7f,
            maxLife = 0.7f
        )

        // Link newly placed Settlement Center to an existing centerless settlement OR found a brand-new square settlement!
        var nextSeqOut = spent.nextEntitySeq + 2
        val updatedKingdom = if (type == BuildingType.SETTLEMENT_CENTER) {
            val k = spent.kingdom(faction)
            val existingMatch = k.settlements.firstOrNull {
                it.centerBuildingId == null && it.containsPoint(newBuilding.centerX, newBuilding.centerY)
            }
            if (existingMatch != null) {
                k.copy(
                    settlements = k.settlements.map { s ->
                        if (s.id == existingMatch.id) s.copy(centerBuildingId = id) else s
                    }
                )
            } else {
                val stlNum = k.settlements.size + 1
                val zoneMatch = spent.expansionZones.firstOrNull { it.contains(newBuilding.centerX, newBuilding.centerY) }
                val newStl = com.example.game.model.Settlement(
                    id = "stl_${resolvedKingdomId}_${nextSeqOut++}",
                    nameAr = if (faction == Faction.PLAYER) {
                        "مستوطنة #$stlNum" + (zoneMatch?.let { " (${it.zoneType.labelAr})" } ?: "")
                    } else {
                        val kName = spent.enemyProfile(resolvedKingdomId)?.nameAr ?: "مملكة معادية"
                        "$kName #$stlNum"
                    },
                    faction = faction,
                    ownerKingdomId = resolvedKingdomId,
                    originalKingdomId = resolvedKingdomId,
                    zoneType = zoneMatch?.zoneType ?: com.example.game.model.ResourceZoneType.STANDARD,
                    centerBuildingId = id,
                    baseTerritory = com.example.game.model.Territory(
                        centerX = newBuilding.centerX,
                        centerY = newBuilding.centerY,
                        radius = GameConfig.SETTLEMENT_SQUARE_HALF_SIZE,
                        isSquare = true
                    )
                )
                k.copy(settlements = k.settlements + newStl)
            }
        } else spent.kingdom(faction)

        val msg = if (faction == Faction.PLAYER) {
            if (type == BuildingType.SETTLEMENT_CENTER) "تم تأسيس مستوطنة جديدة بحدود مربعة!" else "بدأ بناء ${type.labelAr}"
        } else spent.statusMessageAr
        return spent.withKingdom(updatedKingdom).copy(
            buildings = spent.buildings + newBuilding,
            units = updatedUnits,
            effects = spent.effects + fx,
            nextEntitySeq = nextSeqOut,
            statusMessageAr = msg
        )
    }

    fun queueUnitTraining(state: GameState, faction: Faction, buildingId: String, unitType: UnitType): GameState {
        val b = state.buildings.find { it.id == buildingId && it.faction == faction && it.isComplete } ?: return state
        val bDef = GameConfig.BUILDING_DEFS[b.type] ?: return state
        if (unitType !in bDef.canTrain) return state
        if (b.trainingQueue.size >= 6) return state

        val uDef = GameConfig.UNIT_DEFS[unitType] ?: return state
        val currentPop = populationUsed(state, faction)
        val cap = state.kingdom(faction).populationCap
        if (currentPop >= minOf(cap, state.settings.maxPopulationLimit)) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "بلغت الحد السكاني! ابنِ المزيد من المنازل")
            } else state
        }

        val spent = resourceManager.trySpend(state, faction, uDef.cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لتدريب ${unitType.labelAr}")
        } else state

        val order = TrainingOrder(
            unitType = unitType,
            remainingTime = uDef.trainTimeSec,
            totalTime = uDef.trainTimeSec
        )
        val updatedBuildings = spent.buildings.map {
            if (it.id == buildingId) it.copy(trainingQueue = it.trainingQueue + order) else it
        }
        return spent.copy(
            buildings = updatedBuildings,
            statusMessageAr = if (faction == Faction.PLAYER) "جاري تدريب ${unitType.labelAr}" else spent.statusMessageAr
        )
    }

    fun upgradeBuilding(state: GameState, faction: Faction, buildingId: String): GameState {
        val b = state.buildings.find { it.id == buildingId && it.faction == faction && it.isComplete } ?: return state
        val maxLvl = if (b.type == BuildingType.STORAGE) 5 else 3
        if (b.level >= maxLvl || b.isUpgrading) return state
        val def = GameConfig.BUILDING_DEFS[b.type] ?: return state
        val cost = def.upgradeBaseCost.scale(1f + (b.level - 1) * 0.7f)
        val spent = resourceManager.trySpend(state, faction, cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لترقية ${b.type.labelAr}")
        } else state

        if (b.type == BuildingType.STORAGE) {
            val durIdx = (b.level - 1).coerceIn(0, GameConfig.STORAGE_UPGRADE_DURATION_SEC.lastIndex)
            val dur = GameConfig.STORAGE_UPGRADE_DURATION_SEC[durIdx]
            val updated = spent.buildings.map {
                if (it.id == buildingId) it.copy(upgradeRemainingSec = dur, upgradeTotalSec = dur) else it
            }
            return spent.copy(
                buildings = updated,
                statusMessageAr = if (faction == Faction.PLAYER) "بدأت ترقية المخزن للمستوى ${b.level + 1}" else spent.statusMessageAr
            )
        }

        val updated = spent.buildings.map {
            if (it.id == buildingId) {
                val newMaxHp = it.maxHp * 1.28f
                it.copy(level = it.level + 1, maxHp = newMaxHp, hp = minOf(newMaxHp, it.hp + newMaxHp * 0.3f))
            } else it
        }
        return spent.copy(
            buildings = updated,
            statusMessageAr = if (faction == Faction.PLAYER) "تمت ترقية ${b.type.labelAr} للمستوى ${b.level + 1}" else spent.statusMessageAr
        )
    }

    fun setRallyPoint(
        state: GameState,
        chunks: ChunkManager?,
        faction: Faction,
        buildingId: String,
        worldX: Float,
        worldY: Float
    ): GameState {
        val b = state.buildings.find {
            it.id == buildingId && it.faction == faction && it.isComplete &&
                (it.type == BuildingType.TOWN_CENTER || it.type == BuildingType.SETTLEMENT_CENTER || it.type == BuildingType.BARRACKS)
        } ?: return state

        val clampedX = worldX.coerceIn(1.5f, state.worldWidth - 2.5f)
        val clampedY = worldY.coerceIn(1.5f, state.worldHeight - 2.5f)

        val rally: RallyPoint
        val statusAr: String

        if (b.type == BuildingType.TOWN_CENTER || b.type == BuildingType.SETTLEMENT_CENTER) {
            val clickedFarm = state.buildings.find {
                it.faction == faction && it.type == BuildingType.FARM && it.isComplete &&
                    clampedX in (it.tileX - 0.3f)..(it.tileX + it.sizeTiles + 0.3f) &&
                    clampedY in (it.tileY - 0.3f)..(it.tileY + it.sizeTiles + 0.3f)
            }
            val clickedNode = if (clickedFarm == null) {
                state.resourceNodes
                    .filter { !it.isDepleted && it.remaining > 0 && hypot(it.tileX + 0.5f - clampedX, it.tileY + 0.5f - clampedY) <= 1.35f }
                    .minByOrNull { hypot(it.tileX + 0.5f - clampedX, it.tileY + 0.5f - clampedY) }
            } else null

            when {
                clickedFarm != null -> {
                    rally = RallyPoint(
                        x = clickedFarm.centerX,
                        y = clickedFarm.centerY,
                        targetType = RallyPointTargetType.FARM,
                        targetEntityId = clickedFarm.id
                    )
                    statusAr = "تم تعيين نقطة التجمع: ${BuildingType.FARM.labelAr}"
                }
                clickedNode != null -> {
                    val tType = if (clickedNode.type == ResourceType.WOOD) RallyPointTargetType.FOREST else RallyPointTargetType.RESOURCE
                    rally = RallyPoint(
                        x = clickedNode.tileX + 0.5f,
                        y = clickedNode.tileY + 0.5f,
                        targetType = tType,
                        targetEntityId = clickedNode.id
                    )
                    statusAr = "تم تعيين نقطة التجمع: ${resourceManager.siteNameAr(clickedNode.type)}"
                }
                chunks?.getTerrain(clampedX.toInt(), clampedY.toInt()) == TerrainType.FOREST -> {
                    val nearbyWood = state.resourceNodes
                        .filter { it.type == ResourceType.WOOD && !it.isDepleted && it.remaining > 0 && hypot(it.tileX + 0.5f - clampedX, it.tileY + 0.5f - clampedY) <= 4.5f }
                        .minByOrNull { hypot(it.tileX + 0.5f - clampedX, it.tileY + 0.5f - clampedY) }
                    rally = RallyPoint(
                        x = nearbyWood?.let { it.tileX + 0.5f } ?: clampedX,
                        y = nearbyWood?.let { it.tileY + 0.5f } ?: clampedY,
                        targetType = RallyPointTargetType.FOREST,
                        targetEntityId = nearbyWood?.id
                    )
                    statusAr = "تم تعيين نقطة التجمع: غابة لجمع الخشب"
                }
                else -> {
                    val valid = findValidNearbySpot(state, chunks, clampedX, clampedY, emptyList(), state.nextEntitySeq)
                    rally = RallyPoint(x = valid.first, y = valid.second, targetType = RallyPointTargetType.GROUND, targetEntityId = null)
                    statusAr = "تم تعيين نقطة التجمع للعمال"
                }
            }
        } else {
            val valid = findValidNearbySpot(state, chunks, clampedX, clampedY, emptyList(), state.nextEntitySeq)
            rally = RallyPoint(x = valid.first, y = valid.second, targetType = RallyPointTargetType.GROUND, targetEntityId = null)
            statusAr = "تم تعيين نقطة التجمع للثكنة العسكرية"
        }

        val updatedBuildings = state.buildings.map {
            if (it.id == buildingId) it.copy(rallyPoint = rally) else it
        }
        return state.copy(
            buildings = updatedBuildings,
            statusMessageAr = if (faction == Faction.PLAYER) statusAr else state.statusMessageAr
        )
    }

    fun clearRallyPoint(state: GameState, faction: Faction, buildingId: String): GameState {
        val b = state.buildings.find { it.id == buildingId && it.faction == faction } ?: return state
        val updated = state.buildings.map { if (it.id == buildingId) it.copy(rallyPoint = null) else it }
        return state.copy(
            buildings = updated,
            statusMessageAr = if (faction == Faction.PLAYER) "تمت إزالة نقطة تجمع ${b.type.labelAr}" else state.statusMessageAr
        )
    }

    fun updateBuildings(state: GameState, dt: Float, chunks: ChunkManager? = null): GameState {
        var nextSeq = state.nextEntitySeq
        val spawnedUnits = mutableListOf<UnitEntity>()
        val updatedBuildings = mutableListOf<Building>()
        // Track pending farm assignments made when a newly spawned worker rallies to an available farm
        val assignedFarmWorkers = mutableMapOf<String, String>()

        for (b in state.buildings) {
            if (b.hp <= 0f) continue

            // Process training queues for completed buildings
            var queue = b.trainingQueue
            if (b.isComplete && queue.isNotEmpty()) {
                val head = queue.first()
                val speedBonus = 1f + (b.level - 1) * 0.25f
                val rem = head.remainingTime - dt * speedBonus
                if (rem <= 0f) {
                    val uDef = GameConfig.UNIT_DEFS[head.unitType]
                    if (uDef != null) {
                        val rally = b.rallyPoint
                        val preferredAngle = if (rally != null) {
                            atan2(rally.y - b.centerY, rally.x - b.centerX)
                        } else {
                            (nextSeq * 1.1f) % (Math.PI.toFloat() * 2f)
                        }
                        val spawnRadius = b.sizeTiles * 0.65f + 0.9f
                        val rawSx = (b.centerX + cos(preferredAngle) * spawnRadius).coerceIn(1f, state.worldWidth - 2f)
                        val rawSy = (b.centerY + sin(preferredAngle) * spawnRadius).coerceIn(1f, state.worldHeight - 2f)
                        val (sx, sy) = findValidNearbySpot(state, chunks, rawSx, rawSy, spawnedUnits, nextSeq, excludeBuildingId = b.id)

                        val newUnitId = "u_${nextSeq++}"
                        val baseUnit = UnitEntity(
                            id = newUnitId,
                            faction = b.faction,
                            ownerKingdomId = b.effectiveKingdomId,
                            type = head.unitType,
                            x = sx,
                            y = sy,
                            hp = uDef.maxHp,
                            maxHp = uDef.maxHp,
                            activity = UnitActivity.IDLE
                        )
                        val directedUnit = applyRallyOnSpawn(
                            state = state,
                            chunks = chunks,
                            sourceBuilding = b,
                            unit = baseUnit,
                            extraOccupiedUnits = spawnedUnits,
                            assignedFarmWorkers = assignedFarmWorkers,
                            seedIndex = nextSeq
                        )
                        spawnedUnits.add(directedUnit)
                    }
                    queue = queue.drop(1)
                } else {
                    queue = listOf(head.copy(remainingTime = rem)) + queue.drop(1)
                }
            }

            var curB = b
            if (curB.upgradeRemainingSec > 0f) {
                val uRem = (curB.upgradeRemainingSec - dt).coerceAtLeast(0f)
                curB = if (uRem <= 0f) {
                    val newMaxHp = curB.maxHp * 1.22f
                    curB.copy(
                        level = curB.level + 1,
                        maxHp = newMaxHp,
                        hp = minOf(newMaxHp, curB.hp + newMaxHp * 0.3f),
                        upgradeRemainingSec = 0f,
                        upgradeTotalSec = 0f
                    )
                } else {
                    curB.copy(upgradeRemainingSec = uRem)
                }
            }

            updatedBuildings.add(curB.copy(trainingQueue = queue, attackCooldown = (curB.attackCooldown - dt).coerceAtLeast(0f)))
        }

        // Apply any farm assignments created by newly spawned workers rallying to available farms
        val finalBuildings = if (assignedFarmWorkers.isEmpty()) updatedBuildings else {
            updatedBuildings.map { b ->
                val wId = assignedFarmWorkers[b.id]
                if (wId != null && b.type == BuildingType.FARM) {
                    b.copy(farmState = (b.farmState ?: FarmState()).copy(assignedWorkerId = wId))
                } else b
            }
        }

        val playerPop = recalcPopCap(finalBuildings, Faction.PLAYER)
        val enemyPop = recalcPopCap(finalBuildings, Faction.ENEMY)

        val playerHasTC = finalBuildings.any { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        val enemyHasTC = finalBuildings.any { it.faction == Faction.ENEMY && it.type == BuildingType.TOWN_CENTER }

        val outcome = when {
            state.outcome != MatchOutcome.ONGOING -> state.outcome
            !enemyHasTC -> MatchOutcome.VICTORY
            !playerHasTC -> MatchOutcome.DEFEAT
            else -> MatchOutcome.ONGOING
        }

        var nextState = state.copy(
            buildings = finalBuildings,
            units = state.units + spawnedUnits,
            nextEntitySeq = nextSeq,
            playerKingdom = state.playerKingdom.copy(populationCap = playerPop, defeated = !playerHasTC),
            enemyKingdom = state.enemyKingdom.copy(populationCap = enemyPop, defeated = !enemyHasTC),
            outcome = outcome,
            statusMessageAr = when (outcome) {
                MatchOutcome.VICTORY -> "انتصار! تم تدمير المركز المدني للعدو"
                MatchOutcome.DEFEAT -> "هزيمة! سقط المركز المدني لمملكتك"
                MatchOutcome.ONGOING -> state.statusMessageAr
            }
        )

        // Passive historical bazaar/market trade gold income
        val mTimer = nextState.marketGoldTimer + dt
        if (mTimer >= GameConfig.MARKET_GOLD_TICK_SEC) {
            nextState = nextState.copy(marketGoldTimer = 0f)
            val playerGold = finalBuildings
                .filter { it.faction == Faction.PLAYER && it.isComplete && it.type == BuildingType.MARKET }
                .sumOf { GameConfig.MARKET_GOLD_PER_LEVEL * it.level }
            val enemyGold = finalBuildings
                .filter { it.faction == Faction.ENEMY && it.isComplete && it.type == BuildingType.MARKET }
                .sumOf { GameConfig.MARKET_GOLD_PER_LEVEL * it.level }
            if (playerGold > 0) nextState = resourceManager.addResources(nextState, Faction.PLAYER, ResourceType.GOLD, playerGold)
            if (enemyGold > 0) nextState = resourceManager.addResources(nextState, Faction.ENEMY, ResourceType.GOLD, enemyGold)
        } else {
            nextState = nextState.copy(marketGoldTimer = mTimer)
        }
        return nextState
    }

    private fun applyRallyOnSpawn(
        state: GameState,
        chunks: ChunkManager?,
        sourceBuilding: Building,
        unit: UnitEntity,
        extraOccupiedUnits: List<UnitEntity>,
        assignedFarmWorkers: MutableMap<String, String>,
        seedIndex: Int
    ): UnitEntity {
        val rally = sourceBuilding.rallyPoint ?: return unit

        // Soldiers from Barracks simply march to the Barracks rally flag and wait there
        if (unit.type.isMilitary) {
            val (rx, ry) = findValidNearbySpot(state, chunks, rally.x, rally.y, extraOccupiedUnits, seedIndex)
            return unit.copy(
                activity = UnitActivity.MOVING,
                targetX = rx,
                targetY = ry,
                targetEntityId = null,
                path = emptyList()
            )
        }

        // Workers from Town Center react intelligently to the rally target type
        return when (rally.targetType) {
            RallyPointTargetType.FARM -> {
                val farm = state.buildings.find {
                    it.id == rally.targetEntityId && it.faction == unit.faction &&
                        it.type == BuildingType.FARM && it.isComplete
                }
                val currentWorkerId = assignedFarmWorkers[farm?.id] ?: farm?.farmState?.assignedWorkerId
                val currentWorkerStillAlive = currentWorkerId != null &&
                    (state.units.any { it.id == currentWorkerId && it.hp > 0f } ||
                        extraOccupiedUnits.any { it.id == currentWorkerId })

                if (farm != null && !currentWorkerStillAlive) {
                    assignedFarmWorkers[farm.id] = unit.id
                    unit.copy(
                        activity = UnitActivity.FARMING,
                        targetEntityId = farm.id,
                        targetX = farm.centerX,
                        targetY = farm.centerY,
                        path = emptyList()
                    )
                } else {
                    val (rx, ry) = findValidNearbySpot(state, chunks, rally.x, rally.y, extraOccupiedUnits, seedIndex)
                    unit.copy(activity = UnitActivity.MOVING, targetX = rx, targetY = ry, path = emptyList())
                }
            }

            RallyPointTargetType.FOREST -> {
                val targetWood = rally.targetEntityId?.let { id ->
                    state.resourceNodes.find { it.id == id && !it.isDepleted && it.remaining > 0 }
                } ?: resourceManager.nearestNode(state.resourceNodes, ResourceType.WOOD, rally.x, rally.y)
                    ?.takeIf { hypot(it.tileX + 0.5f - rally.x, it.tileY + 0.5f - rally.y) <= 5.5f }

                if (targetWood != null && hasWorkerCapacity(state, extraOccupiedUnits, targetWood.id)) {
                    unit.copy(
                        activity = UnitActivity.GATHERING,
                        targetEntityId = targetWood.id,
                        targetX = targetWood.tileX + 0.5f,
                        targetY = targetWood.tileY + 0.5f,
                        path = emptyList()
                    )
                } else {
                    val (rx, ry) = findValidNearbySpot(state, chunks, rally.x, rally.y, extraOccupiedUnits, seedIndex)
                    unit.copy(activity = UnitActivity.MOVING, targetX = rx, targetY = ry, path = emptyList())
                }
            }

            RallyPointTargetType.RESOURCE -> {
                val node = rally.targetEntityId?.let { id ->
                    state.resourceNodes.find { it.id == id && !it.isDepleted && it.remaining > 0 }
                }
                if (node != null && hasWorkerCapacity(state, extraOccupiedUnits, node.id)) {
                    unit.copy(
                        activity = UnitActivity.GATHERING,
                        targetEntityId = node.id,
                        targetX = node.tileX + 0.5f,
                        targetY = node.tileY + 0.5f,
                        path = emptyList()
                    )
                } else {
                    val (rx, ry) = findValidNearbySpot(state, chunks, rally.x, rally.y, extraOccupiedUnits, seedIndex)
                    unit.copy(activity = UnitActivity.MOVING, targetX = rx, targetY = ry, path = emptyList())
                }
            }

            RallyPointTargetType.GROUND -> {
                val (rx, ry) = findValidNearbySpot(state, chunks, rally.x, rally.y, extraOccupiedUnits, seedIndex)
                unit.copy(activity = UnitActivity.MOVING, targetX = rx, targetY = ry, path = emptyList())
            }
        }
    }

    private fun hasWorkerCapacity(state: GameState, extraSpawned: List<UnitEntity>, nodeId: String): Boolean {
        val node = state.resourceNodes.find { it.id == nodeId } ?: return false
        val cap = resourceManager.workerCapacity(node)
        val existing = resourceManager.assignedWorkersCount(state, nodeId)
        val pending = extraSpawned.count { it.type == UnitType.WORKER && it.targetEntityId == nodeId && it.activity == UnitActivity.GATHERING }
        return (existing + pending) < cap
    }

    /**
     * Finds a valid nearby walkable position free of buildings and spaced away from arriving/existing units.
     */
    fun findValidNearbySpot(
        state: GameState,
        chunks: ChunkManager?,
        goalX: Float,
        goalY: Float,
        extraUnits: List<UnitEntity>,
        seedIndex: Int,
        excludeBuildingId: String? = null
    ): Pair<Float, Float> {
        fun isTileValid(x: Float, y: Float): Boolean {
            if (x < 1f || y < 1f || x > state.worldWidth - 2f || y > state.worldHeight - 2f) return false
            if (chunks != null && !chunks.getTerrain(x.toInt(), y.toInt()).walkable) return false
            val hitsBuilding = state.buildings.any { b ->
                b.id != excludeBuildingId &&
                    x >= b.tileX - 0.35f && x <= b.tileX + b.sizeTiles + 0.35f &&
                    y >= b.tileY - 0.35f && y <= b.tileY + b.sizeTiles + 0.35f
            }
            return !hitsBuilding
        }

        fun isSpotSpaced(x: Float, y: Float, minDist: Float): Boolean {
            val mdSq = minDist * minDist
            val hitsExisting = state.units.any { u ->
                if (u.activity == UnitActivity.LOADED_IN_ROC) return@any false
                val tx = u.targetX ?: u.x
                val ty = u.targetY ?: u.y
                val dx1 = u.x - x
                val dy1 = u.y - y
                val dx2 = tx - x
                val dy2 = ty - y
                (dx1 * dx1 + dy1 * dy1) < mdSq || (dx2 * dx2 + dy2 * dy2) < mdSq
            }
            if (hitsExisting) return false
            return extraUnits.none { u ->
                val tx = u.targetX ?: u.x
                val ty = u.targetY ?: u.y
                val dx1 = u.x - x
                val dy1 = u.y - y
                val dx2 = tx - x
                val dy2 = ty - y
                (dx1 * dx1 + dy1 * dy1) < mdSq || (dx2 * dx2 + dy2 * dy2) < mdSq
            }
        }

        val cx = goalX.coerceIn(1f, state.worldWidth - 2f)
        val cy = goalY.coerceIn(1f, state.worldHeight - 2f)
        if (isTileValid(cx, cy) && isSpotSpaced(cx, cy, 0.72f)) {
            return cx to cy
        }

        // Expanding rings of 8–12 evenly distributed spots around the target position
        val angleOffset = (seedIndex * 0.75f) % (Math.PI.toFloat() * 2f)
        for (ring in 1..4) {
            val radius = ring * 0.9f
            val steps = 6 + ring * 4
            for (s in 0 until steps) {
                val angle = angleOffset + (s.toFloat() / steps) * (Math.PI.toFloat() * 2f)
                val tx = (cx + cos(angle) * radius).coerceIn(1f, state.worldWidth - 2f)
                val ty = (cy + sin(angle) * radius).coerceIn(1f, state.worldHeight - 2f)
                if (isTileValid(tx, ty) && isSpotSpaced(tx, ty, 0.68f)) {
                    return tx to ty
                }
            }
        }
        // Fallback: accept any walkable tile not inside a building
        for (ring in 1..5) {
            val radius = ring * 0.85f
            for (s in 0 until 8) {
                val angle = (s.toFloat() / 8f) * (Math.PI.toFloat() * 2f)
                val tx = (cx + cos(angle) * radius).coerceIn(1f, state.worldWidth - 2f)
                val ty = (cy + sin(angle) * radius).coerceIn(1f, state.worldHeight - 2f)
                if (isTileValid(tx, ty)) return tx to ty
            }
        }
        return cx to cy
    }

    fun recalcPopCap(buildings: List<Building>, faction: Faction): Int {
        val bonus = buildings
            .filter { it.faction == faction && it.isComplete }
            .sumOf { b ->
                val defBonus = GameConfig.BUILDING_DEFS[b.type]?.populationBonus ?: 0
                if (b.type == BuildingType.HOUSE) defBonus + (b.level - 1) * 3 else defBonus
            }
        return (4 + bonus).coerceAtLeast(GameConfig.MAX_POPULATION_BASE - 4)
    }

    fun populationUsed(state: GameState, faction: Faction): Int {
        val activeUnits = state.units.count { it.faction == faction }
        val queued = state.buildings
            .filter { it.faction == faction }
            .sumOf { it.trainingQueue.size }
        return activeUnits + queued
    }
}
