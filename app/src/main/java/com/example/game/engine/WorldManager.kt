package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.AIState
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameDifficulty
import com.example.game.model.GameState
import com.example.game.model.KingdomState
import com.example.game.model.MatchOutcome
import com.example.game.model.PeaceWarState
import com.example.game.model.ResearchType
import com.example.game.model.RocState
import com.example.game.model.Territory
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType

class WorldManager {

    val resourceManager = ResourceManager()
    val territoryManager = TerritoryManager()
    val diplomacyManager = DiplomacyManager()
    val warIntelligenceManager = WarIntelligenceManager(diplomacyManager)
    val peaceWarManager = PeaceWarManager(territoryManager, diplomacyManager)
    val fogOfWarManager = FogOfWarManager()
    val pathfindingManager = PathfindingManager()
    val agricultureManager = AgricultureManager()
    val buildingManager = BuildingManager(resourceManager, territoryManager)
    val unitManager = UnitManager(pathfindingManager, resourceManager, agricultureManager, territoryManager, peaceWarManager, diplomacyManager)
    val combatManager = CombatManager(peaceWarManager, diplomacyManager, warIntelligenceManager)
    val deploymentManager = DeploymentManager(peaceWarManager, territoryManager)
    val researchManager = ResearchManager(resourceManager)
    val workerAutomationManager = WorkerAutomationManager(
        resourceManager = resourceManager,
        agricultureManager = agricultureManager,
        territoryManager = territoryManager,
        unitManager = unitManager
    )
    val aiManager = AIManager(
        buildingManager = buildingManager,
        resourceManager = resourceManager,
        agricultureManager = agricultureManager,
        deploymentManager = deploymentManager,
        researchManager = researchManager,
        peaceWarManager = peaceWarManager,
        territoryManager = territoryManager,
        diplomacyManager = diplomacyManager
    )

    var chunkManager: ChunkManager = ChunkManager(
        GameConfig.WORLD_WIDTH,
        GameConfig.WORLD_HEIGHT,
        TerrainGenerator(104729L)
    )
        private set

    fun createNewGame(
        seed: Long = System.currentTimeMillis() % 1_000_000L,
        difficulty: GameDifficulty = GameDifficulty.NORMAL
    ): GameState {
        val generator = TerrainGenerator(seed)
        chunkManager = ChunkManager(GameConfig.WORLD_WIDTH, GameConfig.WORLD_HEIGHT, generator)
        val (px, py) = generator.playerHomeCenter()
        val (ex, ey) = generator.enemyHomeCenter()

        val baseNodes = generator.generateInitialResources(GameConfig.WORLD_WIDTH, GameConfig.WORLD_HEIGHT)
        val (expansionZones, zoneNodes) = generator.generateExpansionZones(
            GameConfig.WORLD_WIDTH,
            GameConfig.WORLD_HEIGHT,
            baseNodes
        )
        var seq = 1

        val playerTCDef = GameConfig.BUILDING_DEFS[BuildingType.TOWN_CENTER]!!
        val playerTC = Building(
            id = "bld_${seq++}",
            faction = Faction.PLAYER,
            ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            type = BuildingType.TOWN_CENTER,
            tileX = px.toInt() - 1,
            tileY = py.toInt() - 1,
            sizeTiles = playerTCDef.sizeTiles,
            hp = playerTCDef.maxHp,
            maxHp = playerTCDef.maxHp,
            buildProgress = 1f,
            isComplete = true
        )

        val enemyTC = Building(
            id = "bld_${seq++}",
            faction = Faction.ENEMY,
            ownerKingdomId = com.example.game.model.MAIN_ENEMY_KINGDOM_ID,
            type = BuildingType.TOWN_CENTER,
            tileX = ex.toInt() - 1,
            tileY = ey.toInt() - 1,
            sizeTiles = playerTCDef.sizeTiles,
            hp = playerTCDef.maxHp,
            maxHp = playerTCDef.maxHp,
            buildProgress = 1f,
            isComplete = true
        )

        val workerDef = GameConfig.UNIT_DEFS[UnitType.WORKER]!!
        val initialUnits = mutableListOf<UnitEntity>()

        // 4 starting workers for player + 1 scout infantry
        val workerOffsets = listOf(-2.5f to 2.2f, 2.8f to 2.1f, -2.6f to -2.0f, 2.8f to -2.0f)
        workerOffsets.forEach { (ox, oy) ->
            initialUnits.add(
                UnitEntity(
                    id = "u_${seq++}",
                    faction = Faction.PLAYER,
                    ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
                    type = UnitType.WORKER,
                    x = px + ox,
                    y = py + oy,
                    hp = workerDef.maxHp,
                    maxHp = workerDef.maxHp
                )
            )
        }
        val infDef = GameConfig.UNIT_DEFS[UnitType.INFANTRY]!!
        initialUnits.add(
            UnitEntity(
                id = "u_${seq++}",
                faction = Faction.PLAYER,
                ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
                type = UnitType.INFANTRY,
                x = px + 4.2f,
                y = py,
                hp = infDef.maxHp,
                maxHp = infDef.maxHp
            )
        )

        // Enemy starting workers
        workerOffsets.forEach { (ox, oy) ->
            initialUnits.add(
                UnitEntity(
                    id = "u_${seq++}",
                    faction = Faction.ENEMY,
                    ownerKingdomId = com.example.game.model.MAIN_ENEMY_KINGDOM_ID,
                    type = UnitType.WORKER,
                    x = ex + ox,
                    y = ey + oy,
                    hp = workerDef.maxHp,
                    maxHp = workerDef.maxHp
                )
            )
        }

        // Spawn 3 distinct enemy kingdoms with fortified square-bordered settlements
        val enemyWorld = SettlementInitializer.createEnemyKingdomsAndSettlements(
            chunks = chunkManager,
            worldW = GameConfig.WORLD_WIDTH,
            worldH = GameConfig.WORLD_HEIGHT,
            existingNodes = baseNodes + zoneNodes,
            startSeq = seq,
            difficulty = difficulty
        )
        seq = enemyWorld.nextSeq

        val allNodes = enemyWorld.resourceNodes
        val allBuildings = listOf(playerTC, enemyTC) + enemyWorld.buildings
        val allUnits = initialUnits + enemyWorld.units

        val initialState = GameState(
            seed = seed,
            difficulty = difficulty,
            worldWidth = GameConfig.WORLD_WIDTH,
            worldHeight = GameConfig.WORLD_HEIGHT,
            playerKingdom = KingdomState(
                faction = Faction.PLAYER,
                resources = GameConfig.INITIAL_PLAYER_RESOURCES,
                territory = Territory(px + 0.5f, py + 0.5f, GameConfig.INITIAL_TERRITORY_RADIUS),
                peaceWarState = PeaceWarState.PEACE,
                populationCap = 14
            ),
            enemyKingdom = KingdomState(
                faction = Faction.ENEMY,
                resources = GameConfig.INITIAL_ENEMY_RESOURCES,
                territory = Territory(ex + 0.5f, ey + 0.5f, GameConfig.INITIAL_TERRITORY_RADIUS),
                settlements = enemyWorld.settlements,
                peaceWarState = PeaceWarState.PEACE,
                populationCap = 14 + enemyWorld.settlements.size * 12
            ),
            enemyKingdomProfiles = enemyWorld.profiles,
            expansionZones = expansionZones,
            buildings = allBuildings,
            units = allUnits,
            resourceNodes = allNodes,
            playerRoc = RocState(faction = Faction.PLAYER, x = px + 0.5f, y = py - 2.0f),
            enemyRoc = RocState(faction = Faction.ENEMY, x = ex + 0.5f, y = ey - 2.0f),
            aiState = AIState(
                difficulty = difficulty,
                nextAttackAt = GameConfig.AI_DIFFICULTY[difficulty]?.attackIntervalSec ?: 125f
            ),
            nextEntitySeq = seq,
            diplomaticRelations = diplomacyManager.initializeDefaultRelations(0f),
            statusMessageAr = "مملكتك تحت حماية السلام. وسّع نفوذك ببناء مستوطنات جديدة أو غزو مستوطنات الممالك المعادية!"
        )

        // Ensure chunks around both kingdoms & initial fog are loaded
        chunkManager.updateActiveWindow(px, py, GameConfig.ACTIVE_CHUNK_RADIUS + 1)
        chunkManager.updateActiveWindow(ex, ey, 2)
        fogOfWarManager.updateFog(initialState, chunkManager)
        return initialState
    }

    fun restoreFromState(saved: GameState) {
        chunkManager = ChunkManager(saved.worldWidth, saved.worldHeight, TerrainGenerator(saved.seed))
        chunkManager.restoreSnapshots(saved.modifiedChunks)
        chunkManager.updateActiveWindow(saved.playerKingdom.territory.centerX, saved.playerKingdom.territory.centerY)
        chunkManager.updateActiveWindow(saved.playerRoc.x, saved.playerRoc.y, 2)
        fogOfWarManager.updateFog(saved, chunkManager)
    }

    fun exportForSave(state: GameState): GameState =
        state.copy(modifiedChunks = chunkManager.exportAllModifiedOrExplored())

    fun stepSimulation(state: GameState, dt: Float, cameraTileX: Float, cameraTileY: Float): GameState {
        if (state.outcome != MatchOutcome.ONGOING) return state
        val safeDt = dt.coerceIn(0f, 0.1f)

        chunkManager.updateActiveWindow(cameraTileX, cameraTileY, GameConfig.ACTIVE_CHUNK_RADIUS)
        chunkManager.updateActiveWindow(state.playerRoc.x, state.playerRoc.y, 1)

        var next = state.copy(elapsedTime = state.elapsedTime + safeDt)
        next = buildingManager.updateBuildings(next, safeDt, chunkManager)
        next = resourceManager.updateResourceNodes(next, safeDt)
        next = agricultureManager.updateFarms(next, safeDt)
        next = unitManager.updateUnits(next, chunkManager, safeDt)
        next = RocManager.updateRocs(next, safeDt, chunkManager)
        next = deploymentManager.updateDeployments(next, chunkManager, safeDt)
        next = combatManager.updateCombat(next, safeDt)
        next = peaceWarManager.updateStates(next)
        next = diplomacyManager.updateRelations(next)
        if (next.autoWorkEnabled && workerAutomationManager.shouldRunAutoWork(state.elapsedTime, next.elapsedTime)) {
            next = workerAutomationManager.assignIdleWorkersByLowestResource(next, chunkManager)
        }
        next = aiManager.updateAI(next, chunkManager, safeDt)
        fogOfWarManager.updateFog(next, chunkManager)
        next = warIntelligenceManager.updateIntelligence(next, chunkManager)
        return next
    }

    fun performResearch(state: GameState, type: ResearchType): GameState =
        researchManager.performResearch(state, Faction.PLAYER, type)

    fun placePlayerBuilding(state: GameState, type: BuildingType, tx: Int, ty: Int): GameState =
        buildingManager.placeBuilding(state, chunkManager, Faction.PLAYER, type, tx, ty)

    fun trainPlayerUnit(state: GameState, buildingId: String, type: UnitType): GameState =
        buildingManager.queueUnitTraining(state, Faction.PLAYER, buildingId, type)

    fun upgradePlayerBuilding(state: GameState, buildingId: String): GameState =
        buildingManager.upgradeBuilding(state, Faction.PLAYER, buildingId)

    fun startResourceSiteUpgrade(state: GameState, nodeId: String): GameState =
        resourceManager.startSiteUpgrade(state, Faction.PLAYER, nodeId)

    fun plantPlayerTree(state: GameState, tx: Int, ty: Int): GameState =
        resourceManager.plantTree(state, chunkManager, Faction.PLAYER, tx, ty)

    fun orderInvadeSettlement(
        state: GameState,
        unitIds: Set<String>,
        settlementId: String
    ): GameState {
        val settlement = state.enemyKingdom.settlements.find { it.id == settlementId }
            ?: return state.copy(statusMessageAr = "تعذر العثور على المستوطنة المعادية")
        val targetId = settlement.centerBuildingId
            ?: state.buildings.firstOrNull {
                it.faction == Faction.ENEMY && settlement.containsPoint(it.centerX, it.centerY)
            }?.id
        val tx = settlement.baseTerritory.centerX
        val ty = settlement.baseTerritory.centerY
        val militaryIds = state.units.filter {
            it.id in unitIds &&
                it.faction == Faction.PLAYER &&
                it.type.isMilitary &&
                it.activity != com.example.game.model.UnitActivity.LOADED_IN_ROC
        }.map { it.id }.toSet()
        if (militaryIds.isEmpty()) {
            return state.copy(statusMessageAr = "اختر جنودًا بريين لغزو المستوطنة — الصقر للاستكشاف فقط!")
        }
        val targetKingdomId = settlement.effectiveKingdomId
        var prepared = state
        if (diplomacyManager.isProtectedFromAttacker(prepared, Faction.PLAYER, com.example.game.model.PLAYER_KINGDOM_ID, Faction.ENEMY, targetKingdomId)) {
            prepared = diplomacyManager.declareWar(prepared, com.example.game.model.PLAYER_KINGDOM_ID, targetKingdomId)
        }
        val next = if (targetId != null) {
            unitManager.issueAttackOrder(prepared, militaryIds, targetId, tx, ty)
        } else {
            unitManager.issueAttackMoveOrder(prepared, militaryIds, tx, ty)
        }
        return next.copy(statusMessageAr = "تم إرسال ${militaryIds.size} مقاتل لغزو ${settlement.nameAr}")
    }

    fun setBuildingRallyPoint(state: GameState, buildingId: String, worldX: Float, worldY: Float): GameState =
        buildingManager.setRallyPoint(state, chunkManager, Faction.PLAYER, buildingId, worldX, worldY)

    fun clearBuildingRallyPoint(state: GameState, buildingId: String): GameState =
        buildingManager.clearRallyPoint(state, Faction.PLAYER, buildingId)

    fun declareWarAgainst(state: GameState, targetFaction: Faction = Faction.ENEMY): GameState =
        peaceWarManager.declareWar(state, Faction.PLAYER, targetFaction)

    fun declareWarAgainstKingdom(state: GameState, targetKingdomId: String): GameState =
        diplomacyManager.declareWar(state, com.example.game.model.PLAYER_KINGDOM_ID, targetKingdomId)

    fun negotiatePeaceWithKingdom(state: GameState, targetKingdomId: String): GameState =
        diplomacyManager.negotiatePeace(state, com.example.game.model.PLAYER_KINGDOM_ID, targetKingdomId)

    fun establishCeasefireWithKingdom(state: GameState, targetKingdomId: String): GameState =
        diplomacyManager.establishCeasefire(state, com.example.game.model.PLAYER_KINGDOM_ID, targetKingdomId)

    fun formAllianceWithKingdom(state: GameState, allyKingdomId: String, sharedEnemyId: String): GameState =
        diplomacyManager.formTemporaryAlliance(state, com.example.game.model.PLAYER_KINGDOM_ID, allyKingdomId, sharedEnemyId)

    fun requestReinforcements(state: GameState, destX: Float, destY: Float, excludeIds: Set<String> = emptySet()): GameState =
        unitManager.requestReinforcements(state, Faction.PLAYER, destX, destY, excludeIds)

    fun recallAndReloadIntoRoc(state: GameState, faction: Faction = Faction.PLAYER): GameState {
        val loaded = deploymentManager.loadMilitaryUnitsIntoRoc(state, faction)
        val recalled = deploymentManager.recallAllTroopsAndRoc(loaded, faction)
        val loadedCount = recalled.roc(faction).loadedUnitIds.size
        return if (faction == Faction.PLAYER && loadedCount > 0) {
            recalled.copy(statusMessageAr = "تم استدعاء القوات وتحميل $loadedCount وحدة في طائر الرخ والعودة للوطن")
        } else recalled
    }
}
