package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.DiplomaticStance
import com.example.game.model.EnemyKingdomProfile
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.MAIN_ENEMY_KINGDOM_ID
import com.example.game.model.PLAYER_KINGDOM_ID
import com.example.game.model.PeaceWarState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.game.model.WarPhase
import kotlin.math.ceil
import kotlin.math.hypot

class AIManager(
    private val buildingManager: BuildingManager,
    private val resourceManager: ResourceManager,
    private val agricultureManager: AgricultureManager,
    private val deploymentManager: DeploymentManager,
    private val researchManager: ResearchManager,
    private val peaceWarManager: PeaceWarManager,
    private val territoryManager: TerritoryManager = TerritoryManager(),
    private val diplomacyManager: DiplomacyManager = DiplomacyManager()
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
        next = updateEnemyKingdomSettlementsAndWarfare(next, chunks, params)
        return next
    }

    private fun updateMainEnemyKingdom(
        state: GameState,
        chunks: ChunkManager,
        params: GameConfig.AIDifficultyParams
    ): GameState {
        var next = state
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

        val storage = homeBuildings.count { it.type == BuildingType.STORAGE }
        if (farms < 1) tryBuildNearHome(BuildingType.FARM, 4, -3)
        else if (popUsed >= next.enemyKingdom.populationCap - 2 && houses < 5) tryBuildNearHome(BuildingType.HOUSE, -5, -4)
        else if (storage < 1) tryBuildNearHome(BuildingType.STORAGE, 2, -5)
        else if (barracks == null) tryBuildNearHome(BuildingType.BARRACKS, -5, 2)
        else if (tower < 2) tryBuildNearHome(BuildingType.TOWER, if (tower == 0) -8 else 7, -1)
        else if (nest == null) tryBuildNearHome(BuildingType.ROC_NEST, 4, 4)
        else if (farms < 2) tryBuildNearHome(BuildingType.FARM, 5, 1)

        // 3. Train workers & balanced military army at capital
        val workerCount = eUnits.count { it.type == UnitType.WORKER && home.contains(it.x, it.y) }
        if (tc != null && tc.trainingQueue.isEmpty() && workerCount < params.maxWorkers) {
            next = buildingManager.queueUnitTraining(next, Faction.ENEMY, tc.id, UnitType.WORKER)
        }
        val readyBarracks = homeBuildings.find { it.type == BuildingType.BARRACKS && it.isComplete }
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

        // 5. Defend capital territory if any hostile military unit invades inside owned borders
        val invaders = next.units.filter {
            diplomacyManager.areHostile(next, it.faction, it.effectiveKingdomId, Faction.ENEMY, MAIN_ENEMY_KINGDOM_ID) &&
                it.type.isMilitary &&
                it.activity != UnitActivity.LOADED_IN_ROC &&
                home.contains(it.x, it.y)
        }
        if (invaders.isNotEmpty()) {
            val threat = invaders.first()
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

        // 6. Proactive scouting during peace grace period, then escalating weakest-point waves
        val graceOver = next.elapsedTime >= params.peaceGracePeriodSec
        val enemyMilitary = next.units.filter { it.effectiveKingdomId == MAIN_ENEMY_KINGDOM_ID && it.type.isMilitary }
        val hasReadyNest = eBuildings.any { it.type == BuildingType.ROC_NEST && it.isComplete }

        // Proactively declare war on player once peace grace period expires and army is ready
        if (graceOver &&
            enemyMilitary.size >= params.minArmyBeforeWar &&
            diplomacyManager.getStance(next, MAIN_ENEMY_KINGDOM_ID, PLAYER_KINGDOM_ID) == DiplomaticStance.NEUTRAL
        ) {
            next = diplomacyManager.declareWar(next, MAIN_ENEMY_KINGDOM_ID, PLAYER_KINGDOM_ID)
        }

        val mainAtWarWithPlayer = diplomacyManager.areHostile(
            next, Faction.ENEMY, MAIN_ENEMY_KINGDOM_ID, Faction.PLAYER, PLAYER_KINGDOM_ID
        )
        val requiredWaveSize = (params.minArmyBeforeWar + (next.aiState.waveCounter / 2) * params.waveGrowthPerWave)
            .coerceAtMost(params.maxWaveSize)

        if (graceOver &&
            mainAtWarWithPlayer &&
            next.elapsedTime >= next.aiState.nextAttackAt &&
            enemyMilitary.size >= requiredWaveSize &&
            hasReadyNest &&
            !next.aiState.isAttacking
        ) {
            next = deploymentManager.loadMilitaryUnitsIntoRoc(next, Faction.ENEMY)
            val weakest = selectWeakestPlayerPoint(next)
            val dropX = weakest.first.coerceIn(4f, next.worldWidth - 4f)
            val dropY = weakest.second.coerceIn(4f, next.worldHeight - 4f)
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
            next.elapsedTime > 12f
        ) {
            // Always scout proactively before launching attacks
            next = RocManager.setAutoExplore(next, Faction.ENEMY, true, chunks)
        }

        return next
    }

    private fun selectWeakestPlayerPoint(state: GameState): Pair<Float, Float> {
        val pStls = state.playerKingdom.settlements
        val weakestStl = pStls.minByOrNull { stl ->
            val sx = stl.baseTerritory.centerX
            val sy = stl.baseTerritory.centerY
            val defenders = state.units.count {
                it.faction == Faction.PLAYER && it.type.isMilitary && it.hp > 0f &&
                    hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 4f
            }
            val towers = state.buildings.count {
                it.faction == Faction.PLAYER && it.type == BuildingType.TOWER && it.hp > 0f &&
                    stl.containsPoint(it.centerX, it.centerY)
            }
            defenders * 2 + towers * 3
        }
        if (weakestStl != null) {
            return weakestStl.baseTerritory.centerX to weakestStl.baseTerritory.centerY
        }
        val pHome = state.playerKingdom.territory
        val playerProtected = state.playerKingdom.peaceWarState == PeaceWarState.PEACE && !state.playerKingdom.defeated
        return if (playerProtected) {
            (pHome.centerX + pHome.radius + 1.5f) to (pHome.centerY - 2f)
        } else {
            (pHome.centerX + 8.5f) to (pHome.centerY - 2f)
        }
    }

    /**
     * Autonomous multi-kingdom strategic AI loop with:
     * - Economy & fortification building inside owned square settlements
     * - Strategic military power & defensive reserve tracking (>= 30% kept home)
     * - 7 logical war phases: PEACE -> MILITARY_PREPARATION -> MOBILIZATION -> ADVANCE -> ATTACK -> RETREAT -> RECOVERY
     * - Opportunistic diplomacy (neutral kingdoms may declare war or ally against an expanding player)
     */
    private fun updateEnemyKingdomSettlementsAndWarfare(
        state: GameState,
        chunks: ChunkManager,
        params: GameConfig.AIDifficultyParams
    ): GameState {
        var next = state
        val profiles = next.enemyKingdomProfiles.filter { !it.defeated }
        if (profiles.isEmpty()) return next
        val graceOver = next.elapsedTime >= params.peaceGracePeriodSec

        // Proactive war declaration without waiting for the player (after peace grace period)
        if (graceOver) {
            for (profile in profiles) {
                val stance = diplomacyManager.getStance(next, PLAYER_KINGDOM_ID, profile.id)
                if (stance == DiplomaticStance.NEUTRAL) {
                    val milCount = next.units.count {
                        it.effectiveKingdomId == profile.id && it.type.isMilitary && it.hp > 0f
                    }
                    val requiredArmy = ceil(params.minArmyBeforeWar * profile.personality.minArmyMult)
                        .toInt()
                        .coerceIn(3, params.maxWaveSize)
                    if (milCount >= requiredArmy && next.elapsedTime >= profile.nextAttackAt) {
                        next = diplomacyManager.declareWar(next, profile.id, PLAYER_KINGDOM_ID)
                    }
                }
            }
        }

        // Opportunistic coalition: if player holds >= 2 conquered enemy settlements, neutral rivals may respond
        val playerConqueredEnemyStls = next.playerKingdom.settlements.count {
            it.originalKingdomId != null && it.originalKingdomId != PLAYER_KINGDOM_ID
        }
        if (graceOver && playerConqueredEnemyStls >= 2) {
            val neutralIds = profiles.map { it.id }.filter {
                diplomacyManager.getStance(next, PLAYER_KINGDOM_ID, it) == DiplomaticStance.NEUTRAL
            }
            if (neutralIds.size >= 2) {
                next = diplomacyManager.formTemporaryAlliance(next, neutralIds[0], neutralIds[1], PLAYER_KINGDOM_ID)
                next = diplomacyManager.declareWar(next, neutralIds[0], PLAYER_KINGDOM_ID)
            }
        }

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
                val localMarket = localBuildings.count { it.type == BuildingType.MARKET }
                val personality = profile.personality

                if (personality.prefersMarket && localMarket < 1 && next.enemyKingdom.resources.wood >= 80 && next.enemyKingdom.resources.gold >= 60) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.MARKET, sx + 2, sy + 3, sx, sy)
                } else if (localHouses < 2 && next.enemyKingdom.resources.wood >= 50) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.HOUSE, sx - 4, sy - 3, sx, sy)
                } else if (localStorage < 1 && next.enemyKingdom.resources.wood >= 60) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.STORAGE, sx + 3, sy - 3, sx, sy)
                } else if (localTowers < personality.towerTargetCount && next.enemyKingdom.resources.stone >= 95 && next.enemyKingdom.resources.wood >= 50) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.TOWER, sx + 4, sy + 2, sx, sy)
                } else if (localBarracks == null && next.enemyKingdom.resources.wood >= 100 && next.enemyKingdom.resources.stone >= 60) {
                    next = tryPlaceInSettlement(next, chunks, kId, BuildingType.BARRACKS, sx - 4, sy + 2, sx, sy)
                }

                // Train workers & soldiers inside the settlement according to personality & difficulty cap
                val localWorkers = next.units.count {
                    it.effectiveKingdomId == kId && it.type == UnitType.WORKER &&
                        hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 3f
                }
                val desiredWorkers = if (personality.prefersMarket) {
                    4.coerceAtMost(params.maxWorkers)
                } else {
                    3.coerceAtMost(params.maxWorkers)
                }
                if (localCenter != null && localCenter.trainingQueue.isEmpty() && localWorkers < desiredWorkers) {
                    next = buildingManager.queueUnitTraining(next, Faction.ENEMY, localCenter.id, UnitType.WORKER)
                }
                val localMil = next.units.count {
                    it.effectiveKingdomId == kId && it.type.isMilitary &&
                        hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 4f
                }
                val baseMil = if (profile.warPhase == WarPhase.MILITARY_PREPARATION) 7 else 5
                val desiredMil = when (personality) {
                    com.example.game.model.EnemyPersonality.AGGRESSIVE -> baseMil + 2
                    com.example.game.model.EnemyPersonality.DEFENSIVE -> baseMil + 1
                    com.example.game.model.EnemyPersonality.MERCHANT -> baseMil - 1
                }.coerceIn(3, params.maxWaveSize)
                if (localBarracks != null && localBarracks.trainingQueue.isEmpty() && localMil < desiredMil) {
                    val unitType = when (personality) {
                        com.example.game.model.EnemyPersonality.AGGRESSIVE -> when {
                            localMil % 3 == 2 -> UnitType.DEMOLITION
                            localMil % 4 == 1 -> UnitType.ARCHER
                            else -> UnitType.INFANTRY
                        }
                        com.example.game.model.EnemyPersonality.DEFENSIVE -> when {
                            localMil % 2 == 0 -> UnitType.ARCHER
                            localMil % 5 == 4 -> UnitType.DEMOLITION
                            else -> UnitType.INFANTRY
                        }
                        com.example.game.model.EnemyPersonality.MERCHANT -> when {
                            localMil % 4 == 3 -> UnitType.DEMOLITION
                            localMil % 3 == 1 -> UnitType.ARCHER
                            else -> UnitType.INFANTRY
                        }
                    }
                    next = buildingManager.queueUnitTraining(next, Faction.ENEMY, localBarracks.id, unitType)
                }

                // Defend settlement against any hostile intruder (respecting diplomacy!)
                val intruder = next.units.firstOrNull {
                    diplomacyManager.areHostile(next, it.faction, it.effectiveKingdomId, Faction.ENEMY, kId) &&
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

            // 3. Territorial expansion: found a new square settlement on an open neutral zone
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

            // 4. Strategic 7-phase warfare state machine driven by actual game conditions
            next = advanceWarPhase(next, kId, params)
        }
        return next
    }

    /**
     * Evaluates military power, economy, reserves, and threats to transition a kingdom through:
     * PEACE -> MILITARY_PREPARATION -> MOBILIZATION -> ADVANCE -> ATTACK -> RETREAT -> RECOVERY.
     */
    fun advanceWarPhase(
        state: GameState,
        kingdomId: String,
        params: GameConfig.AIDifficultyParams = GameConfig.AI_DIFFICULTY[state.aiState.difficulty]
            ?: GameConfig.AI_DIFFICULTY.values.first()
    ): GameState {
        val profile = state.enemyKingdomProfiles.find { it.id == kingdomId } ?: return state
        if (profile.defeated) return state

        val now = state.elapsedTime
        val personality = profile.personality
        val ownedUnits = state.units.filter {
            it.effectiveKingdomId == kingdomId && it.type.isMilitary && it.hp > 0f && it.activity != UnitActivity.LOADED_IN_ROC
        }
        val power = computeMilitaryPower(ownedUnits)
        val minReserve = if (ownedUnits.size >= 2) {
            ceil(ownedUnits.size * personality.reserveRatio).toInt().coerceAtLeast(1)
        } else ownedUnits.size

        val homeStl = state.enemyKingdom.settlements.firstOrNull { it.effectiveKingdomId == kingdomId }
        val homeX = homeStl?.baseTerritory?.centerX ?: profile.capitalCenterX
        val homeY = homeStl?.baseTerritory?.centerY ?: profile.capitalCenterY
        // Strictly use the real spendable enemy resource pool (no phantom resource double-counting)
        val res = state.enemyKingdom.resources
        val hasLostOwnSettlement = state.allSettlements().any {
            it.originalKingdomId == kingdomId && it.effectiveKingdomId != kingdomId
        }
        val hasBarracks = state.buildings.any {
            it.effectiveKingdomId == kingdomId && it.type == BuildingType.BARRACKS && it.isComplete
        }
        val hasResourcesForWar = res.food >= GameConfig.ENEMY_PREP_FOOD &&
            res.wood >= GameConfig.ENEMY_PREP_WOOD &&
            res.stone >= GameConfig.ENEMY_PREP_STONE &&
            res.gold >= GameConfig.ENEMY_PREP_GOLD
        val target = selectStrategicTarget(state, kingdomId, homeX, homeY, profile.isCounterAttacking, personality)
        val phaseAge = now - profile.warPhaseStartedAt
        val scaledRaidCooldown = params.attackIntervalSec * personality.attackIntervalMult

        var next = updateProfile(state, kingdomId) {
            it.copy(militaryPower = power, reserveCount = minReserve)
        }

        return when (profile.warPhase) {
            WarPhase.PEACE -> {
                val graceAllowsPlayerTarget = target?.targetKingdomId != PLAYER_KINGDOM_ID || now >= params.peaceGracePeriodSec
                val shouldPrepare = target != null && graceAllowsPlayerTarget && (
                    profile.isCounterAttacking ||
                        hasLostOwnSettlement ||
                        (hasBarracks && ownedUnits.size >= 2 && res.food >= 100 && res.wood >= 100)
                    )
                if (shouldPrepare) {
                    updateProfile(next, kingdomId) {
                        it.copy(
                            warPhase = WarPhase.MILITARY_PREPARATION,
                            warPhaseStartedAt = now,
                            targetSettlementId = target.settlementId,
                            targetKingdomId = target.targetKingdomId,
                            rallyCompleted = false
                        )
                    }
                } else next
            }

            WarPhase.MILITARY_PREPARATION -> {
                if (target == null) {
                    return updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.PEACE, warPhaseStartedAt = now, targetSettlementId = null, targetKingdomId = null)
                    }
                }
                val offensiveAvailable = (ownedUnits.size - minReserve).coerceAtLeast(0)
                val readyForMobilization = (offensiveAvailable >= GameConfig.ENEMY_MIN_OFFENSIVE_UNITS && hasResourcesForWar) ||
                    (profile.isCounterAttacking && offensiveAvailable >= 2) ||
                    (hasLostOwnSettlement && offensiveAvailable >= 3)

                if (readyForMobilization) {
                    val dirX = target.x - homeX
                    val dirY = target.y - homeY
                    val d = hypot(dirX, dirY).coerceAtLeast(1f)
                    val stagingX = (homeX + (dirX / d) * 6.5f).coerceIn(3f, next.worldWidth - 3f)
                    val stagingY = (homeY + (dirY / d) * 6.5f).coerceIn(3f, next.worldHeight - 3f)

                    // Select offensive wave while keeping >= minReserve defenders at home
                    val waveUnits = ownedUnits.sortedBy { hypot(it.x - target.x, it.y - target.y) }
                        .take(offensiveAvailable.coerceAtLeast(1))
                    val waveIds = waveUnits.map { it.id }.toSet()

                    next = next.copy(
                        units = next.units.map { u ->
                            if (u.id in waveIds) {
                                u.copy(
                                    activity = UnitActivity.MOVING,
                                    targetEntityId = null,
                                    targetX = stagingX,
                                    targetY = stagingY,
                                    path = emptyList()
                                )
                            } else u
                        }
                    )
                    updateProfile(next, kingdomId) {
                        it.copy(
                            warPhase = WarPhase.MOBILIZATION,
                            warPhaseStartedAt = now,
                            targetSettlementId = target.settlementId,
                            targetKingdomId = target.targetKingdomId,
                            stagingX = stagingX,
                            stagingY = stagingY,
                            activeAttackerIds = waveIds.toList(),
                            initialWaveSize = waveIds.size,
                            rallyCompleted = false
                        )
                    }
                } else {
                    updateProfile(next, kingdomId) {
                        it.copy(targetSettlementId = target.settlementId, targetKingdomId = target.targetKingdomId)
                    }
                }
            }

            WarPhase.MOBILIZATION -> {
                if (target == null) {
                    return updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.RECOVERY, warPhaseStartedAt = now, activeAttackerIds = emptyList())
                    }
                }
                val activeWave = ownedUnits.filter { it.id in profile.activeAttackerIds }
                if (activeWave.isEmpty()) {
                    return updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.RECOVERY, warPhaseStartedAt = now, activeAttackerIds = emptyList())
                    }
                }
                val sx = profile.stagingX ?: homeX
                val sy = profile.stagingY ?: homeY
                val ralliedCount = activeWave.count { hypot(it.x - sx, it.y - sy) <= 5.5f }
                val enoughStrength = computeMilitaryPower(activeWave) >= (target.defensePower * personality.minStrengthRatio) ||
                    hasLostOwnSettlement ||
                    profile.isCounterAttacking
                val readyToAdvance = (ralliedCount >= (activeWave.size * 2 / 3).coerceAtLeast(1) || phaseAge >= GameConfig.MOBILIZATION_TIMEOUT_SEC) &&
                    enoughStrength

                if (readyToAdvance) {
                    val waveIds = activeWave.map { it.id }.toSet()
                    next = next.copy(
                        units = next.units.map { u ->
                            if (u.id in waveIds) {
                                u.copy(
                                    activity = UnitActivity.ATTACKING,
                                    targetEntityId = target.buildingId,
                                    targetX = target.x,
                                    targetY = target.y,
                                    path = emptyList()
                                )
                            } else u
                        }
                    )
                    updateProfile(next, kingdomId) {
                        it.copy(
                            warPhase = WarPhase.ADVANCE,
                            warPhaseStartedAt = now,
                            targetSettlementId = target.settlementId,
                            targetKingdomId = target.targetKingdomId,
                            rallyCompleted = true,
                            isCounterAttacking = false
                        )
                    }
                } else if (!enoughStrength && phaseAge >= GameConfig.MOBILIZATION_TIMEOUT_SEC) {
                    updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.MILITARY_PREPARATION, warPhaseStartedAt = now)
                    }
                } else next
            }

            WarPhase.ADVANCE -> {
                if (target == null) {
                    return updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.RETREAT, warPhaseStartedAt = now)
                    }
                }
                val activeWave = ownedUnits.filter { it.id in profile.activeAttackerIds }
                if (activeWave.isEmpty()) {
                    return updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.RECOVERY, warPhaseStartedAt = now, activeAttackerIds = emptyList())
                    }
                }
                val arrived = activeWave.any { hypot(it.x - target.x, it.y - target.y) <= 10.5f }
                if (arrived) {
                    updateProfile(next, kingdomId) {
                        it.copy(warPhase = WarPhase.ATTACK, warPhaseStartedAt = now)
                    }
                } else next
            }

            WarPhase.ATTACK -> {
                val activeWave = ownedUnits.filter { it.id in profile.activeAttackerIds }
                val initial = profile.initialWaveSize.coerceAtLeast(1)
                val casualtiesRatio = 1f - (activeWave.size.toFloat() / initial.toFloat())
                val targetStillHostile = profile.targetSettlementId?.let { tid ->
                    state.allSettlements().find { it.id == tid }?.let { stl ->
                        val tf = if (stl.effectiveKingdomId == PLAYER_KINGDOM_ID) Faction.PLAYER else Faction.ENEMY
                        diplomacyManager.areHostile(state, Faction.ENEMY, kingdomId, tf, stl.effectiveKingdomId)
                    } ?: false
                } ?: (target != null)

                when {
                    !targetStillHostile || target == null -> {
                        updateProfile(next, kingdomId) {
                            it.copy(
                                warPhase = WarPhase.RECOVERY,
                                warPhaseStartedAt = now,
                                activeAttackerIds = emptyList(),
                                targetSettlementId = null,
                                nextAttackAt = now + scaledRaidCooldown
                            )
                        }
                    }
                    activeWave.isEmpty() -> {
                        updateProfile(next, kingdomId) {
                            it.copy(
                                warPhase = WarPhase.RECOVERY,
                                warPhaseStartedAt = now,
                                activeAttackerIds = emptyList(),
                                nextAttackAt = now + scaledRaidCooldown
                            )
                        }
                    }
                    casualtiesRatio >= personality.retreatCasualtyRatio || activeWave.size <= 1 -> {
                        val waveIds = activeWave.map { it.id }.toSet()
                        next = next.copy(
                            units = next.units.map { u ->
                                if (u.id in waveIds) {
                                    u.copy(
                                        activity = UnitActivity.RETREATING,
                                        targetEntityId = null,
                                        targetX = homeX,
                                        targetY = homeY,
                                        path = emptyList()
                                    )
                                } else u
                            }
                        )
                        updateProfile(next, kingdomId) {
                            it.copy(warPhase = WarPhase.RETREAT, warPhaseStartedAt = now)
                        }
                    }
                    else -> next
                }
            }

            WarPhase.RETREAT -> {
                val activeWave = ownedUnits.filter { it.id in profile.activeAttackerIds }
                val allHome = activeWave.all { hypot(it.x - homeX, it.y - homeY) <= 9.5f }
                if (activeWave.isEmpty() || allHome || phaseAge >= 25f) {
                    updateProfile(next, kingdomId) {
                        it.copy(
                            warPhase = WarPhase.RECOVERY,
                            warPhaseStartedAt = now,
                            activeAttackerIds = emptyList(),
                            nextAttackAt = now + scaledRaidCooldown
                        )
                    }
                } else next
            }

            WarPhase.RECOVERY -> {
                if (phaseAge >= GameConfig.RECOVERY_DURATION_SEC) {
                    updateProfile(next, kingdomId) {
                        it.copy(
                            warPhase = WarPhase.PEACE,
                            warPhaseStartedAt = now,
                            targetSettlementId = null,
                            targetKingdomId = null,
                            activeAttackerIds = emptyList(),
                            initialWaveSize = 0,
                            rallyCompleted = false
                        )
                    }
                } else next
            }
        }
    }

    private fun computeMilitaryPower(units: List<UnitEntity>): Int = units.sumOf {
        when (it.type) {
            UnitType.DEMOLITION -> 4
            UnitType.ARCHER -> 2
            UnitType.INFANTRY -> 2
            UnitType.WORKER -> 0
        }
    }

    private data class StrategicTarget(
        val x: Float,
        val y: Float,
        val buildingId: String?,
        val settlementId: String?,
        val targetKingdomId: String,
        val defensePower: Int,
        val score: Float
    )

    private fun selectStrategicTarget(
        state: GameState,
        attackerKingdomId: String,
        anchorX: Float,
        anchorY: Float,
        isCounterAttack: Boolean,
        personality: com.example.game.model.EnemyPersonality = com.example.game.model.EnemyPersonality.AGGRESSIVE
    ): StrategicTarget? {
        val candidates = mutableListOf<StrategicTarget>()

        // Evaluate all hostile settlements based on personality, reclaim priority, value, defense strength, and distance
        state.allSettlements().forEach { stl ->
            val targetFaction = if (stl.effectiveKingdomId == PLAYER_KINGDOM_ID) Faction.PLAYER else Faction.ENEMY
            if (!diplomacyManager.areHostile(state, Faction.ENEMY, attackerKingdomId, targetFaction, stl.effectiveKingdomId)) {
                return@forEach
            }
            val sx = stl.baseTerritory.centerX
            val sy = stl.baseTerritory.centerY
            val dist = hypot(sx - anchorX, sy - anchorY).coerceAtLeast(1f)
            val defenders = state.units.filter {
                it.effectiveKingdomId == stl.effectiveKingdomId &&
                    it.type.isMilitary &&
                    it.hp > 0f &&
                    hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 4f
            }
            val towerCount = state.buildings.count {
                it.effectiveKingdomId == stl.effectiveKingdomId &&
                    it.type == BuildingType.TOWER && it.hp > 0f &&
                    stl.containsPoint(it.centerX, it.centerY)
            }
            val defPower = computeMilitaryPower(defenders) + towerCount * 3
            val resourceValue = ((stl.storedResources.gold + stl.storedResources.wood + stl.storedResources.stone) / 50f) *
                personality.resourceWeightMult
            val reclaimBonus = if (stl.originalKingdomId == attackerKingdomId) {
                if (personality == com.example.game.model.EnemyPersonality.DEFENSIVE) 110f else 80f
            } else 0f
            val counterBonus = if (isCounterAttack && stl.effectiveKingdomId == PLAYER_KINGDOM_ID) 45f else 0f
            // Strongly prefer the weakest defended point (weighted by personality)
            val weaknessBonus = ((18f - defPower * 1.8f).coerceAtLeast(0f)) * personality.weaknessWeightMult
            val score = reclaimBonus + counterBonus + weaknessBonus + resourceValue + 40f - (defPower * 2.5f) - (dist * 0.40f)

            candidates.add(
                StrategicTarget(
                    x = sx,
                    y = sy,
                    buildingId = stl.centerBuildingId,
                    settlementId = stl.id,
                    targetKingdomId = stl.effectiveKingdomId,
                    defensePower = defPower,
                    score = score
                )
            )
        }

        // Consider exposed player capital only if at WAR with player and player kingdom is NOT protected by Peace
        if (diplomacyManager.areHostile(state, Faction.ENEMY, attackerKingdomId, Faction.PLAYER, PLAYER_KINGDOM_ID) &&
            state.playerKingdom.peaceWarState == PeaceWarState.WAR &&
            !state.playerKingdom.defeated
        ) {
            val pTc = state.buildings.find { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
            val px = state.playerKingdom.territory.centerX
            val py = state.playerKingdom.territory.centerY
            val pDef = computeMilitaryPower(state.units.filter { it.faction == Faction.PLAYER && it.type.isMilitary })
            candidates.add(
                StrategicTarget(
                    x = px,
                    y = py,
                    buildingId = pTc?.id,
                    settlementId = null,
                    targetKingdomId = PLAYER_KINGDOM_ID,
                    defensePower = pDef,
                    score = (if (isCounterAttack) 35f else 5f) - hypot(px - anchorX, py - anchorY) * 0.5f
                )
            )
        }

        return candidates.maxByOrNull { it.score }
    }

    private fun updateProfile(
        state: GameState,
        kingdomId: String,
        transform: (EnemyKingdomProfile) -> EnemyKingdomProfile
    ): GameState = state.copy(
        enemyKingdomProfiles = state.enemyKingdomProfiles.map { p ->
            if (p.id == kingdomId) transform(p) else p
        }
    )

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
