package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.MAIN_ENEMY_KINGDOM_ID
import com.example.game.model.PLAYER_KINGDOM_ID
import com.example.game.model.PeaceWarState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitType
import com.example.game.model.areHostile
import kotlin.math.hypot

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
        val params = GameConfig.AI_DIFFICULTY[state.aiState.difficulty] ?: GameConfig.AI_DIFFICULTY.values.first()
        val newTimer = state.aiState.decisionTimer + dt
        if (newTimer < params.decisionIntervalSec) {
            return state.copy(aiState = state.aiState.copy(decisionTimer = newTimer))
        }

        var next = state.copy(aiState = state.aiState.copy(decisionTimer = 0f))
        if (!next.enemyKingdom.defeated) {
            next = updateMainEnemyKingdom(next, chunks, params)
        }
        next = updateEnemyKingdomSettlementsAndWarfare(next, chunks)
        return next
    }

    private fun updateMainEnemyKingdom(
        state: GameState,
        chunks: ChunkManager,
        params: GameConfig.AIDifficultyParams
    ): GameState {
        var next = state
        val income = (14 * params.gatherBonus).toInt()
        val stock = next.enemyKingdom.resources
        next = next.copy(
            enemyKingdom = next.enemyKingdom.copy(
                resources = stock.copy(
                    food = stock.food + income,
                    wood = stock.wood + income,
                    stone = stock.stone + income / 2,
                    iron = stock.iron + income / 2,
                    gold = stock.gold + income / 2
                )
            )
        )
        val home = next.enemyKingdom.territory
        val eBuildings = next.buildings.filter { it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID }
        val eUnits = next.units.filter { it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID }
        val tc = eBuildings.find { it.type == BuildingType.TOWN_CENTER && it.isComplete }

        // 1. Keep idle workers busy gathering all needed resources or working farms
        next = agricultureManager.autoAssignIdleWorkerToUnmannedFarm(next, Faction.ENEMY)
        val idleWorkers = next.units.filter {
            it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID &&
                it.type == UnitType.WORKER &&
                it.activity == UnitActivity.IDLE
        }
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
                val node = resourceManager.nearestNode(next.resourceNodes, wanted, w.x, w.y)
                    ?: resourceManager.nearestNode(next.resourceNodes, null, w.x, w.y)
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

        // 2. Construct core buildings progressively near capital
        val homeBuildings = eBuildings.filter { home.contains(it.centerX, it.centerY) }
        val farms = homeBuildings.count { it.type == BuildingType.FARM }
        val houses = homeBuildings.count { it.type == BuildingType.HOUSE }
        val barracks = homeBuildings.find { it.type == BuildingType.BARRACKS }
        val tower = homeBuildings.count { it.type == BuildingType.TOWER }
        val nest = homeBuildings.find { it.type == BuildingType.ROC_NEST }
        val popUsed = buildingManager.populationUsed(next, Faction.ENEMY)

        fun tryBuildNearHome(type: BuildingType, dx: Int, dy: Int) {
            val tx = (home.centerX + dx).toInt()
            val ty = (home.centerY + dy).toInt()
            for (r in 0..5) {
                for (oy in -r..r step 2) {
                    for (ox in -r..r step 2) {
                        val before = next.buildings.size
                        next = buildingManager.placeBuilding(
                            next, chunks, Faction.ENEMY, type, tx + ox, ty + oy,
                            ownerKingdomId = MAIN_ENEMY_KINGDOM_ID
                        )
                        if (next.buildings.size > before) return
                    }
                }
            }
        }

        if (farms < 1) tryBuildNearHome(BuildingType.FARM, 4, -3)
        else if (popUsed >= next.enemyKingdom.populationCap - 2 && houses < 4) tryBuildNearHome(BuildingType.HOUSE, -5, -4)
        else if (barracks == null) tryBuildNearHome(BuildingType.BARRACKS, -5, 2)
        else if (tower < 1) tryBuildNearHome(BuildingType.TOWER, -8, -1)
        else if (homeBuildings.count { it.type == BuildingType.BARRACKS } < 2) tryBuildNearHome(BuildingType.BARRACKS, -9, 6)
        else if (tower < 2) tryBuildNearHome(BuildingType.TOWER, -10, -7)
        else if (tower < 3) tryBuildNearHome(BuildingType.TOWER, -10, 8)
        else if (nest == null) tryBuildNearHome(BuildingType.ROC_NEST, 4, 4)
        else if (farms < 2) tryBuildNearHome(BuildingType.FARM, 5, 1)

        // 3. Train workers & balanced military army at capital
        val workerCount = eUnits.count { it.type == UnitType.WORKER && home.contains(it.x, it.y) }
        if (tc != null && tc.trainingQueue.isEmpty() && workerCount < params.maxWorkers) {
            next = buildingManager.queueUnitTraining(next, Faction.ENEMY, tc.id, UnitType.WORKER)
        }
        val readyBarracksList = homeBuildings.filter { it.type == BuildingType.BARRACKS && it.isComplete }
        readyBarracksList.forEach { barracksBuilding ->
            val current = next.buildings.find { it.id == barracksBuilding.id } ?: return@forEach
            if (current.trainingQueue.size >= 3) return@forEach
            val mil = next.units.filter { it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID && it.type.isMilitary }
            val pick = when {
                mil.count { it.type == UnitType.DEMOLITION } < mil.size / 6 -> UnitType.DEMOLITION
                mil.count { it.type == UnitType.ARCHER } < mil.count { it.type == UnitType.INFANTRY } -> UnitType.ARCHER
                else -> UnitType.INFANTRY
            }
            next = buildingManager.queueUnitTraining(next, Faction.ENEMY, current.id, pick)
        }

        // 4. Periodic research & Roc upgrades
        if (next.enemyKingdom.resources.gold >= 130 && next.enemyKingdom.resources.wood >= 120) {
            next = researchManager.performResearch(next, Faction.ENEMY, ResearchType.ROC_CAPACITY)
            next = researchManager.performResearch(next, Faction.ENEMY, ResearchType.UNIT_ATTACK)
        }

        // 5. Defend capital territory if any hostile military unit invades inside owned borders
        val invaders = next.units.filter {
            areHostile(it.faction, it.effectiveKingdomId, Faction.ENEMY, MAIN_ENEMY_KINGDOM_ID) &&
                it.type.isMilitary &&
                it.activity != UnitActivity.LOADED_IN_ROC &&
                home.contains(it.x, it.y)
        }
        if (invaders.isNotEmpty()) {
            val threat = invaders.minByOrNull { hypot(it.x - home.centerX, it.y - home.centerY) } ?: invaders.first()
            val defenderIds = next.units.filter {
                it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID &&
                    it.type.isMilitary &&
                    it.activity != UnitActivity.LOADED_IN_ROC &&
                    hypot(it.x - home.centerX, it.y - home.centerY) <= home.radius + 8f
            }.map { it.id }.toSet()
            if (defenderIds.isNotEmpty()) {
                next = next.copy(
                    units = next.units.map { u ->
                        if (u.id in defenderIds) {
                            u.copy(
                                activity = UnitActivity.ATTACKING,
                                targetEntityId = threat.id,
                                targetX = threat.x,
                                targetY = threat.y,
                                path = emptyList()
                            )
                        } else u
                    }
                )
            }
        }

        // 6. Enemy Roc scouting & strategic wave deployment (same protection & exposure rules)
        val enemyMilitary = next.units.filter { it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID && it.type.isMilitary }
        val hasReadyNest = eBuildings.any { it.type == BuildingType.ROC_NEST && it.isComplete }

        if (!next.playerKingdom.defeated &&
            next.playerKingdom.peaceWarState == PeaceWarState.PEACE &&
            next.elapsedTime >= params.attackIntervalSec * 2.5f &&
            next.elapsedTime >= next.aiState.nextAttackAt &&
            !next.aiState.isAttacking &&
            hasReadyNest &&
            enemyMilitary.size >= params.minArmyBeforeWar
        ) {
            next = peaceWarManager.declareWar(next, Faction.ENEMY)
        }

        // Landed raiders pick targets by priority: soldiers, towers, barracks, then the rest
        if (next.playerKingdom.peaceWarState != PeaceWarState.PEACE) {
            val base = next.playerKingdom.territory
            val soldiers = next.units.filter {
                it.faction == Faction.PLAYER && it.type.isMilitary &&
                    it.activity != UnitActivity.LOADED_IN_ROC && base.contains(it.x, it.y)
            }
            val structures = next.buildings.filter {
                it.faction == Faction.PLAYER && base.contains(it.centerX, it.centerY) &&
                    it.type != BuildingType.FARM
            }
            next = next.copy(
                units = next.units.map { u ->
                    val raider = u.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID && u.type.isMilitary &&
                        u.activity == UnitActivity.IDLE && base.contains(u.x, u.y)
                    if (!raider) return@map u
                    val soldier = soldiers.filter { hypot(it.x - u.x, it.y - u.y) < 9f }
                        .minByOrNull { hypot(it.x - u.x, it.y - u.y) }
                    val building = structures.minByOrNull {
                        val rank = when (it.type) {
                            BuildingType.TOWER -> 0f
                            BuildingType.BARRACKS -> 6f
                            else -> 14f
                        }
                        rank + hypot(it.centerX - u.x, it.centerY - u.y)
                    }
                    val id = soldier?.id ?: building?.id ?: return@map u
                    u.copy(
                        activity = UnitActivity.ATTACKING,
                        targetEntityId = id,
                        targetX = soldier?.x ?: building?.centerX,
                        targetY = soldier?.y ?: building?.centerY,
                        path = emptyList()
                    )
                }
            )
        }

        if (next.elapsedTime >= next.aiState.nextAttackAt &&
            enemyMilitary.size >= params.minArmyBeforeWar + (next.aiState.waveCounter * 2).coerceAtMost(14) &&
            hasReadyNest &&
            !next.aiState.isAttacking
        ) {
            next = deploymentManager.loadMilitaryUnitsIntoRoc(next, Faction.ENEMY)
            val pHome = next.playerKingdom.territory
            val playerProtected = next.playerKingdom.peaceWarState == PeaceWarState.PEACE && !next.playerKingdom.defeated
            val targetSettlement = if (playerProtected) {
                next.playerKingdom.settlements.minByOrNull { stl ->
                    next.units.count { it.faction == Faction.PLAYER && it.type.isMilitary && stl.containsPoint(it.x, it.y) }
                }
            } else null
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
            next = RocManager.setAutoExplore(next, Faction.ENEMY, true, chunks)
        }

        return next
    }

    /**
     * Autonomous multi-kingdom AI loop:
     * - Collects resources via settlement workers
     * - Builds houses, warehouses, farms, barracks, towers inside owned square settlements
     * - Recruits workers & soldiers inside settlements
     * - Expands onto unclaimed neutral expansion zones by founding new square settlements (no gold land purchasing)
     * - Defends settlements from intruders
     * - Attacks rival enemy settlements, player settlements, and reclaims previously lost settlements
     */
    private fun updateEnemyKingdomSettlementsAndWarfare(
        state: GameState,
        chunks: ChunkManager
    ): GameState {
        var next = state
        val profiles = next.enemyKingdomProfiles.filter { !it.defeated }
        if (profiles.isEmpty()) return next

        for (profile in profiles) {
            val kId = profile.id
            val ownedSettlements = next.enemyKingdom.settlements.filter { it.effectiveKingdomId == kId }

            // 1. Keep idle workers in this kingdom gathering resources around their nearest settlement
            val idleWorkers = next.units.filter {
                it.effectiveKingdomId == kId &&
                    it.type == UnitType.WORKER &&
                    it.activity == UnitActivity.IDLE
            }
            if (idleWorkers.isNotEmpty()) {
                val unitsMut = next.units.toMutableList()
                idleWorkers.forEachIndexed { idx, w ->
                    val wanted = when (idx % 5) {
                        0 -> ResourceType.WOOD
                        1 -> ResourceType.STONE
                        2 -> ResourceType.GOLD
                        3 -> ResourceType.IRON
                        else -> ResourceType.COAL
                    }
                    val node = resourceManager.nearestNode(next.resourceNodes, wanted, w.x, w.y)
                        ?: resourceManager.nearestNode(next.resourceNodes, null, w.x, w.y)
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

            // 2. Develop & fortify each settlement owned by this kingdom
            for (stl in ownedSettlements) {
                val sx = stl.baseTerritory.centerX.toInt()
                val sy = stl.baseTerritory.centerY.toInt()
                val localBuildings = next.buildings.filter {
                    it.effectiveKingdomId == kId && stl.containsPoint(it.centerX, it.centerY)
                }
                val localCenter = localBuildings.find { it.type == BuildingType.SETTLEMENT_CENTER && it.isComplete }
                val localBarracks = localBuildings.find { it.type == BuildingType.BARRACKS && it.isComplete }
                val localTowers = localBuildings.count { it.type == BuildingType.TOWER }
                val localHouses = localBuildings.count { it.type == BuildingType.HOUSE }
                val localStorage = localBuildings.count { it.type == BuildingType.STORAGE }

                if (localHouses < 2 && next.enemyKingdom.resources.wood >= 50) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.HOUSE, sx - 4, sy - 3, sx, sy)
                } else if (localStorage < 1 && next.enemyKingdom.resources.wood >= 60) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.STORAGE, sx + 3, sy - 3, sx, sy)
                } else if (localTowers < 3 && next.enemyKingdom.resources.stone >= 95 && next.enemyKingdom.resources.wood >= 50) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.TOWER, sx + 4, sy + 2, sx, sy)
                } else if (localBarracks == null && next.enemyKingdom.resources.wood >= 100 && next.enemyKingdom.resources.stone >= 60) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.BARRACKS, sx - 4, sy + 2, sx, sy)
                }

                // Train workers & soldiers inside the settlement
                val localWorkers = next.units.count {
                    it.effectiveKingdomId == kId && it.type == UnitType.WORKER &&
                        hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 3f
                }
                if (localCenter != null && localCenter.trainingQueue.isEmpty() && localWorkers < 3) {
                    next = buildingManager.queueUnitTraining(next, Faction.ENEMY, localCenter.id, UnitType.WORKER)
                }
                val localMil = next.units.count {
                    it.effectiveKingdomId == kId && it.type.isMilitary &&
                        hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 4f
                }
                if (localBarracks != null && localBarracks.trainingQueue.isEmpty() && localMil < 9) {
                    val unitType = if (localMil % 3 == 1) UnitType.ARCHER else UnitType.INFANTRY
                    next = buildingManager.queueUnitTraining(next, Faction.ENEMY, localBarracks.id, unitType)
                }

                // Defend settlement against any hostile intruder (player or rival enemy kingdom)
                val intruder = next.units.firstOrNull {
                    areHostile(it.faction, it.effectiveKingdomId, Faction.ENEMY, kId) &&
                        it.type.isMilitary &&
                        it.activity != UnitActivity.LOADED_IN_ROC &&
                        stl.containsPoint(it.x, it.y)
                }
                if (intruder != null) {
                    val guardIds = next.units.filter {
                        it.effectiveKingdomId == kId &&
                            it.type.isMilitary &&
                            it.activity != UnitActivity.LOADED_IN_ROC &&
                            hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 4f
                    }.map { it.id }.toSet()
                    if (guardIds.isNotEmpty()) {
                        next = next.copy(
                            units = next.units.map { u ->
                                if (u.id in guardIds && u.activity != UnitActivity.ATTACKING) {
                                    u.copy(
                                        activity = UnitActivity.ATTACKING,
                                        targetEntityId = intruder.id,
                                        targetX = intruder.x,
                                        targetY = intruder.y,
                                        path = emptyList()
                                    )
                                } else u
                            }
                        )
                    }
                }
            }

            // 3. Territorial expansion: found a new square settlement on an open neutral zone (no land purchase)
            val stlCount = next.enemyKingdom.settlements.count { it.effectiveKingdomId == kId }
            if (stlCount < GameConfig.AI_MAX_SETTLEMENTS &&
                next.enemyKingdom.resources.wood >= 180 &&
                next.enemyKingdom.resources.stone >= 140 &&
                next.elapsedTime >= 30f
            ) {
                val anchorX = ownedSettlements.firstOrNull()?.baseTerritory?.centerX ?: next.enemyKingdom.territory.centerX
                val anchorY = ownedSettlements.firstOrNull()?.baseTerritory?.centerY ?: next.enemyKingdom.territory.centerY
                val openZone = next.expansionZones.firstOrNull { z ->
                    territoryManager.canPlaceBuilding(
                        next, chunks, Faction.ENEMY, BuildingType.SETTLEMENT_CENTER,
                        z.centerX.toInt() - 1, z.centerY.toInt() - 1
                    )
                } ?: next.expansionZones.minByOrNull { hypot(it.centerX - anchorX, it.centerY - anchorY) }
                if (openZone != null) {
                    val before = next.buildings.size
                    next = buildingManager.placeBuilding(
                        next, chunks, Faction.ENEMY, BuildingType.SETTLEMENT_CENTER,
                        openZone.centerX.toInt() - 1, openZone.centerY.toInt() - 1,
                        ownerKingdomId = kId
                    )
                    if (next.buildings.size > before) {
                        val newestStl = next.enemyKingdom.settlements.lastOrNull { it.effectiveKingdomId == kId }
                        if (newestStl != null) {
                            next = tryPlaceInSettlement(
                                next, chunks, kId, BuildingType.TOWER,
                                newestStl.baseTerritory.centerX.toInt() + 3,
                                newestStl.baseTerritory.centerY.toInt() - 2,
                                newestStl.baseTerritory.centerX.toInt(),
                                newestStl.baseTerritory.centerY.toInt()
                            )
                        }
                    }
                }
            }

            // 4. Warfare, reclaim lost settlements, rival kingdom raids, and player counterattacks
            val refreshedProfile = next.enemyKingdomProfiles.find { it.id == kId } ?: continue
            if (next.elapsedTime >= refreshedProfile.nextAttackAt || refreshedProfile.isCounterAttacking) {
                val readySoldiers = next.units.filter {
                    it.effectiveKingdomId == kId &&
                        it.type.isMilitary &&
                        it.activity != UnitActivity.LOADED_IN_ROC &&
                        it.activity != UnitActivity.ATTACKING
                }
                val minSqSize = if (refreshedProfile.isCounterAttacking) 2 else 3
                if (readySoldiers.size >= minSqSize) {
                    val target = pickAttackTarget(next, kId, refreshedProfile.isCounterAttacking)
                    if (target != null) {
                        val raidSize = (readySoldiers.size * 2 / 3).coerceAtLeast(2).coerceAtMost(5)
                        val raiders = readySoldiers.take(raidSize).map { it.id }.toSet()
                        next = next.copy(
                            units = next.units.map { u ->
                                if (u.id in raiders) {
                                    u.copy(
                                        activity = UnitActivity.ATTACKING,
                                        targetEntityId = target.buildingId,
                                        targetX = target.x,
                                        targetY = target.y,
                                        path = emptyList()
                                    )
                                } else u
                            },
                            enemyKingdomProfiles = next.enemyKingdomProfiles.map { p ->
                                if (p.id == kId) {
                                    p.copy(
                                        nextAttackAt = next.elapsedTime + GameConfig.ENEMY_KINGDOM_RAID_INTERVAL_SEC,
                                        isCounterAttacking = false
                                    )
                                } else p
                            }
                        )
                    } else {
                        next = next.copy(
                            enemyKingdomProfiles = next.enemyKingdomProfiles.map { p ->
                                if (p.id == kId) {
                                    p.copy(
                                        nextAttackAt = next.elapsedTime + 25f,
                                        isCounterAttacking = false
                                    )
                                } else p
                            }
                        )
                    }
                }
            }
        }
        return next
    }

    private data class RaidTarget(val x: Float, val y: Float, val buildingId: String?)

    private fun pickAttackTarget(state: GameState, attackerKingdomId: String, isCounterAttack: Boolean): RaidTarget? {
        val anchor = state.enemyKingdom.settlements
            .firstOrNull { it.effectiveKingdomId == attackerKingdomId }
            ?.baseTerritory
            ?: state.enemyKingdom.territory

        // Priority 1: Reclaim a previously lost settlement that originally belonged to this kingdom
        val lostOwn = state.allSettlements()
            .filter { it.originalKingdomId == attackerKingdomId && it.effectiveKingdomId != attackerKingdomId }
            .minByOrNull { hypot(it.baseTerritory.centerX - anchor.centerX, it.baseTerritory.centerY - anchor.centerY) }
        if (lostOwn != null) {
            return RaidTarget(lostOwn.baseTerritory.centerX, lostOwn.baseTerritory.centerY, lostOwn.centerBuildingId)
        }

        // Priority 2: Counterattack player settlements (or exposed capital) after losing a settlement
        if (isCounterAttack) {
            val pStl = state.playerKingdom.settlements.minByOrNull {
                hypot(it.baseTerritory.centerX - anchor.centerX, it.baseTerritory.centerY - anchor.centerY)
            }
            if (pStl != null) {
                return RaidTarget(pStl.baseTerritory.centerX, pStl.baseTerritory.centerY, pStl.centerBuildingId)
            }
            if (state.playerKingdom.peaceWarState == PeaceWarState.WAR && !state.playerKingdom.defeated) {
                val pTc = state.buildings.find { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
                return RaidTarget(state.playerKingdom.territory.centerX, state.playerKingdom.territory.centerY, pTc?.id)
            }
        }

        // Priority 3: Nearest hostile settlement (rival enemy kingdom OR player unprotected settlement)
        val hostileSettlement = state.allSettlements()
            .filter { stl ->
                val targetFaction = if (stl.effectiveKingdomId == PLAYER_KINGDOM_ID) Faction.PLAYER else Faction.ENEMY
                areHostile(Faction.ENEMY, attackerKingdomId, targetFaction, stl.effectiveKingdomId)
            }
            .minByOrNull { hypot(it.baseTerritory.centerX - anchor.centerX, it.baseTerritory.centerY - anchor.centerY) }
        if (hostileSettlement != null) {
            return RaidTarget(
                hostileSettlement.baseTerritory.centerX,
                hostileSettlement.baseTerritory.centerY,
                hostileSettlement.centerBuildingId
            )
        }

        // Priority 4: Attack player's exposed main kingdom if in WAR
        if (state.playerKingdom.peaceWarState == PeaceWarState.WAR && !state.playerKingdom.defeated) {
            val pTc = state.buildings.find { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
            return RaidTarget(state.playerKingdom.territory.centerX, state.playerKingdom.territory.centerY, pTc?.id)
        }
        return null
    }

    private fun tryPlaceInSettlement(
        state: GameState,
        chunks: ChunkManager,
        ownerKingdomId: String,
        type: BuildingType,
        prefX: Int,
        prefY: Int,
        centerX: Int,
        centerY: Int
    ): GameState {
        val offsets = listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1, 2 to 1, -2 to -1)
        for ((ox, oy) in offsets) {
            val tx = prefX + ox
            val ty = prefY + oy
            if (kotlin.math.abs(tx - centerX) > 6 || kotlin.math.abs(ty - centerY) > 6) continue
            val before = state.buildings.size
            val updated = buildingManager.placeBuilding(state, chunks, Faction.ENEMY, type, tx, ty, ownerKingdomId = ownerKingdomId)
            if (updated.buildings.size > before) return updated
        }
        return state
    }
}
