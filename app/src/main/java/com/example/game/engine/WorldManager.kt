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
    val peaceWarManager = PeaceWarManager(territoryManager)
    val fogOfWarManager = FogOfWarManager()
    val pathfindingManager = PathfindingManager()
    val agricultureManager = AgricultureManager()
    val buildingManager = BuildingManager(resourceManager, territoryManager)
    val unitManager = UnitManager(pathfindingManager, resourceManager, agricultureManager, territoryManager, peaceWarManager)
    val combatManager = CombatManager(peaceWarManager)
    val deploymentManager = DeploymentManager(peaceWarManager, territoryManager)
    val researchManager = ResearchManager(resourceManager)
    val aiManager = AIManager(
        buildingManager = buildingManager,
        resourceManager = resourceManager,
        agricultureManager = agricultureManager,
        deploymentManager = deploymentManager,
        researchManager = researchManager,
        peaceWarManager = peaceWarManager,
        territoryManager = territoryManager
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
        val (landParcels, parcelNodes) = generator.generatePurchasableLandParcels(
            GameConfig.WORLD_WIDTH,
            GameConfig.WORLD_HEIGHT,
            baseNodes
        )
        val nodes = baseNodes + parcelNodes
        var seq = 1

        val playerTCDef = GameConfig.BUILDING_DEFS[BuildingType.TOWN_CENTER]!!
        val playerTC = Building(
            id = "bld_${seq++}",
            faction = Faction.PLAYER,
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
                    type = UnitType.WORKER,
                    x = ex + ox,
                    y = ey + oy,
                    hp = workerDef.maxHp,
                    maxHp = workerDef.maxHp
                )
            )
        }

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
                peaceWarState = PeaceWarState.PEACE,
                populationCap = 14
            ),
            buildings = listOf(playerTC, enemyTC),
            units = initialUnits,
            resourceNodes = nodes,
            landParcels = landParcels,
            playerRoc = RocState(faction = Faction.PLAYER, x = px + 0.5f, y = py - 2.0f),
            enemyRoc = RocState(faction = Faction.ENEMY, x = ex + 0.5f, y = ey - 2.0f),
            aiState = AIState(
                difficulty = difficulty,
                nextAttackAt = GameConfig.AI_DIFFICULTY[difficulty]?.attackIntervalSec ?: 125f
            ),
            nextEntitySeq = seq,
            statusMessageAr = "مملكتك تحت حماية السلام. اجمع الموارد وابنِ مزرعة وثكنة وعش الرخ!"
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
        next = aiManager.updateAI(next, chunkManager, safeDt)
        fogOfWarManager.updateFog(next, chunkManager)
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

    fun purchasePlayerTerritory(state: GameState, centerX: Float, centerY: Float): GameState =
        territoryManager.purchaseTerritory(state, resourceManager, Faction.PLAYER, centerX, centerY)

    fun purchaseRemoteParcel(state: GameState, parcelId: String): GameState =
        territoryManager.purchaseRemoteParcel(state, resourceManager, Faction.PLAYER, parcelId)

    fun expandPlayerSettlement(state: GameState, settlementId: String, centerX: Float, centerY: Float): GameState =
        territoryManager.expandSettlement(state, resourceManager, Faction.PLAYER, settlementId, centerX, centerY)

    fun setBuildingRallyPoint(state: GameState, buildingId: String, worldX: Float, worldY: Float): GameState =
        buildingManager.setRallyPoint(state, chunkManager, Faction.PLAYER, buildingId, worldX, worldY)

    fun clearBuildingRallyPoint(state: GameState, buildingId: String): GameState =
        buildingManager.clearRallyPoint(state, Faction.PLAYER, buildingId)

    fun declareWarAgainst(state: GameState, targetFaction: Faction = Faction.ENEMY): GameState =
        peaceWarManager.declareWar(state, Faction.PLAYER, targetFaction)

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
