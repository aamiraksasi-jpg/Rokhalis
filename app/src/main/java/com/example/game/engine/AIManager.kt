package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.PeaceWarState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitType
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class AIManager(
    private val buildingManager: BuildingManager,
    private val resourceManager: ResourceManager,
    private val agricultureManager: AgricultureManager,
    private val deploymentManager: DeploymentManager,
    private val researchManager: ResearchManager,
    private val peaceWarManager: PeaceWarManager,
    private val territoryManager: TerritoryManager = TerritoryManager()
) {

    fun updateAI(state: GameState, chunks: ChunkManager, dt: Float): GameState {
        if (state.enemyKingdom.defeated) return state

        val params = GameConfig.AI_DIFFICULTY[state.aiState.difficulty] ?: GameConfig.AI_DIFFICULTY.values.first()
        val newTimer = state.aiState.decisionTimer + dt
        if (newTimer < params.decisionIntervalSec) {
            return state.copy(aiState = state.aiState.copy(decisionTimer = newTimer))
        }

        var next = state.copy(aiState = state.aiState.copy(decisionTimer = 0f))
        val home = next.enemyKingdom.territory
        val eBuildings = next.buildings.filter { it.faction == Faction.ENEMY }
        val eUnits = next.units.filter { it.faction == Faction.ENEMY }
        val tc = eBuildings.find { it.type == BuildingType.TOWN_CENTER && it.isComplete }

        // 1. Keep idle workers busy gathering all needed resources or working farms
        next = agricultureManager.autoAssignIdleWorkerToUnmannedFarm(next, Faction.ENEMY)
        val idleWorkers = next.units.filter { it.faction == Faction.ENEMY && it.type == UnitType.WORKER && it.activity == UnitActivity.IDLE }
        if (idleWorkers.isNotEmpty()) {
            val needOrder = listOf(
                ResourceType.WOOD,
                ResourceType.STONE,
                ResourceType.IRON,
                ResourceType.GOLD,
                ResourceType.COPPER,
                ResourceType.COAL
            )
            val unitsMut = next.units.toMutableList()
            idleWorkers.forEachIndexed { idx, w ->
                val wanted = needOrder[idx % needOrder.size]
                val node = resourceManager.nearestNode(next.resourceNodes, wanted, home.centerX, home.centerY)
                    ?: resourceManager.nearestNode(next.resourceNodes, null, home.centerX, home.centerY)
                if (node != null) {
                    val uIdx = unitsMut.indexOfFirst { it.id == w.id }
                    if (uIdx >= 0) {
                        unitsMut[uIdx] = w.copy(
                            activity = UnitActivity.GATHERING,
                            targetEntityId = node.id,
                            targetX = node.tileX + 0.5f,
                            targetY = node.tileY + 0.5f,
                            path = emptyList()
                        )
                    }
                }
            }
            next = next.copy(units = unitsMut)
        }

        // 2. Construct core buildings progressively
        val farms = eBuildings.count { it.type == BuildingType.FARM }
        val houses = eBuildings.count { it.type == BuildingType.HOUSE }
        val barracks = eBuildings.find { it.type == BuildingType.BARRACKS }
        val tower = eBuildings.count { it.type == BuildingType.TOWER }
        val nest = eBuildings.find { it.type == BuildingType.ROC_NEST }
        val popUsed = buildingManager.populationUsed(next, Faction.ENEMY)

        fun tryBuildNearHome(type: BuildingType, dx: Int, dy: Int) {
            val tx = (home.centerX + dx).toInt()
            val ty = (home.centerY + dy).toInt()
            for (r in 0..5) {
                for (oy in -r..r step 2) {
                    for (ox in -r..r step 2) {
                        val before = next.buildings.size
                        next = buildingManager.placeBuilding(next, chunks, Faction.ENEMY, type, tx + ox, ty + oy)
                        if (next.buildings.size > before) return
                    }
                }
            }
        }

        if (farms < 1) tryBuildNearHome(BuildingType.FARM, 4, -3)
        else if (popUsed >= next.enemyKingdom.populationCap - 2 && houses < 4) tryBuildNearHome(BuildingType.HOUSE, -5, -4)
        else if (barracks == null) tryBuildNearHome(BuildingType.BARRACKS, -5, 2)
        else if (tower < 1) tryBuildNearHome(BuildingType.TOWER, -8, -1)
        else if (nest == null) tryBuildNearHome(BuildingType.ROC_NEST, 4, 4)
        else if (farms < 2) tryBuildNearHome(BuildingType.FARM, 5, 1)

        // 2.5. Multi-settlement expansion & resource competition (AI fights for rich lands!)
        if (next.enemyKingdom.settlements.size < GameConfig.AI_MAX_SETTLEMENTS &&
            next.enemyKingdom.resources.gold >= 400
        ) {
            val bestNeutral = next.landParcels
                .filter { it.ownerFaction == null && it.priceGold <= next.enemyKingdom.resources.gold }
                .minByOrNull { p ->
                    val d = hypot(p.centerX - home.centerX, p.centerY - home.centerY)
                    val zoneBias = when (p.zoneType) {
                        com.example.game.model.ResourceZoneType.GOLD_RICH -> -12f
                        com.example.game.model.ResourceZoneType.STONE_RICH -> -8f
                        com.example.game.model.ResourceZoneType.FOREST_RICH -> -5f
                        else -> 0f
                    }
                    d + zoneBias
                }
            if (bestNeutral != null) {
                next = territoryManager.purchaseRemoteParcel(next, resourceManager, Faction.ENEMY, bestNeutral.id)
            }
        }
        // Build Settlement Center & defensive Tower inside owned AI settlements
        next.enemyKingdom.settlements.forEach { stl ->
            val sx = stl.baseTerritory.centerX.toInt()
            val sy = stl.baseTerritory.centerY.toInt()
            if (stl.centerBuildingId == null) {
                var placed = false
                for (r in 0..3) {
                    if (placed) break
                    for (oy in -r..r) {
                        if (placed) break
                        for (ox in -r..r) {
                            val before = next.buildings.size
                            next = buildingManager.placeBuilding(next, chunks, Faction.ENEMY, BuildingType.SETTLEMENT_CENTER, sx + ox, sy + oy)
                            if (next.buildings.size > before) {
                                placed = true
                                break
                            }
                        }
                    }
                }
            } else {
                val hasLocalTower = next.buildings.any {
                    it.faction == Faction.ENEMY && it.type == BuildingType.TOWER && stl.containsPoint(it.centerX, it.centerY)
                }
                if (!hasLocalTower && next.enemyKingdom.resources.stone >= 95 && next.enemyKingdom.resources.wood >= 50) {
                    val before = next.buildings.size
                    next = buildingManager.placeBuilding(next, chunks, Faction.ENEMY, BuildingType.TOWER, sx + 3, sy - 2)
                    if (next.buildings.size == before) {
                        next = buildingManager.placeBuilding(next, chunks, Faction.ENEMY, BuildingType.TOWER, sx - 3, sy + 2)
                    }
                }
            }
        }

        // 3. Train workers & balanced military army
        val workerCount = eUnits.count { it.type == UnitType.WORKER }
        if (tc != null && tc.trainingQueue.isEmpty() && workerCount < params.maxWorkers) {
            next = buildingManager.queueUnitTraining(next, Faction.ENEMY, tc.id, UnitType.WORKER)
        }
        val readyBarracks = next.buildings.find { it.faction == Faction.ENEMY && it.type == BuildingType.BARRACKS && it.isComplete }
        if (readyBarracks != null && readyBarracks.trainingQueue.size < 2) {
            val mil = eUnits.filter { it.type.isMilitary }
            val pick = when {
                mil.count { it.type == UnitType.DEMOLITION } < 1 && mil.size >= 3 -> UnitType.DEMOLITION
                mil.count { it.type == UnitType.ARCHER } < mil.count { it.type == UnitType.INFANTRY } -> UnitType.ARCHER
                else -> UnitType.INFANTRY
            }
            next = buildingManager.queueUnitTraining(next, Faction.ENEMY, readyBarracks.id, pick)
        }

        // 4. Periodic research & Roc upgrades
        if (next.enemyKingdom.resources.gold >= 130 && next.enemyKingdom.resources.wood >= 120) {
            next = researchManager.performResearch(next, Faction.ENEMY, ResearchType.ROC_CAPACITY)
            next = researchManager.performResearch(next, Faction.ENEMY, ResearchType.UNIT_ATTACK)
        }

        // 5. Defend own territory if enemy military units invade inside owned borders
        val invaders = next.units.filter {
            it.faction == Faction.PLAYER &&
                it.type.isMilitary &&
                it.activity != UnitActivity.LOADED_IN_ROC &&
                hypot(it.x - home.centerX, it.y - home.centerY) <= home.radius
        }
        if (invaders.isNotEmpty()) {
            val threat = invaders.first()
            val defenders = next.units.filter {
                it.faction == Faction.ENEMY && it.type.isMilitary && it.activity != UnitActivity.LOADED_IN_ROC
            }
            val updated = next.units.map { u ->
                if (u.id in defenders.map { it.id }.toSet()) {
                    u.copy(activity = UnitActivity.ATTACKING, targetEntityId = threat.id, targetX = threat.x, targetY = threat.y, path = emptyList())
                } else u
            }
            next = next.copy(units = updated)
        }

        // 6. Enemy Roc scouting & strategic wave deployment (follows exact same protection & exposure rules)
        val enemyMilitary = next.units.filter { it.faction == Faction.ENEMY && it.type.isMilitary }
        val hasReadyNest = next.buildings.any { it.faction == Faction.ENEMY && it.type == BuildingType.ROC_NEST && it.isComplete }

        if (next.elapsedTime >= next.aiState.nextAttackAt &&
            enemyMilitary.size >= params.minArmyBeforeWar &&
            hasReadyNest &&
            !next.aiState.isAttacking
        ) {
            // Load enemy military into Enemy's UNIQUE Roc.
            // If Player's main kingdom is PEACE-protected, raid an unprotected Player settlement if available,
            // otherwise stage just outside the protected main kingdom border.
            // Launching outside AI's own territory automatically exposes AI's main kingdom to WAR.
            next = deploymentManager.loadMilitaryUnitsIntoRoc(next, Faction.ENEMY)
            val pHome = next.playerKingdom.territory
            val playerProtected = next.playerKingdom.peaceWarState == PeaceWarState.PEACE && !next.playerKingdom.defeated
            val targetSettlement = if (playerProtected) next.playerKingdom.settlements.firstOrNull() else null
            val dropX = when {
                targetSettlement != null -> targetSettlement.baseTerritory.centerX.coerceIn(4f, next.worldWidth - 4f)
                playerProtected -> (pHome.centerX + pHome.radius + 1.5f).coerceIn(4f, next.worldWidth - 4f)
                else -> (pHome.centerX + 8.5f).coerceIn(4f, next.worldWidth - 4f)
            }
            val dropY = when {
                targetSettlement != null -> targetSettlement.baseTerritory.centerY.coerceIn(4f, next.worldHeight - 4f)
                else -> (pHome.centerY - 2f).coerceIn(4f, next.worldHeight - 4f)
            }
            next = deploymentManager.startWaveDeployment(next, Faction.ENEMY, dropX, dropY)
            next = next.copy(
                aiState = next.aiState.copy(
                    isAttacking = true,
                    waveCounter = next.aiState.waveCounter + 1,
                    nextAttackAt = next.elapsedTime + params.attackIntervalSec
                )
            )
        } else if (next.aiState.isAttacking) {
            // Retreat surviving enemy forces if wave is depleted
            val remainingOutside = peaceWarManager.countDeployedUnitsOutside(next, Faction.ENEMY)
            if (remainingOutside <= 1 && next.enemyRoc.loadedUnitIds.isEmpty()) {
                next = deploymentManager.recallAllTroopsAndRoc(next, Faction.ENEMY)
                next = next.copy(aiState = next.aiState.copy(isAttacking = false))
            }
        } else if (!next.enemyRoc.autoExplore &&
            next.enemyRoc.activeDeployment == null &&
            !next.enemyRoc.isRecalling &&
            next.elapsedTime > 15f &&
            next.enemyKingdom.peaceWarState == PeaceWarState.PEACE
        ) {
            // Enable automatic land exploration for the rival kingdom's Eagle/Roc
            next = RocManager.setAutoExplore(next, Faction.ENEMY, true, chunks)
        }

        return next
    }
}
