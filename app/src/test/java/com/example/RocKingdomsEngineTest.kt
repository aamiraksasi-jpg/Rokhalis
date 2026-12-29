package com.example

import com.example.game.config.GameConfig
import com.example.game.engine.RocManager
import com.example.game.engine.WorldManager
import com.example.game.model.BuildingType
import com.example.game.model.CropStage
import com.example.game.model.Faction
import com.example.game.model.PeaceWarState
import com.example.game.model.ResearchType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RocKingdomsEngineTest {

    @Test
    fun newGameCreatesExactlyOneRocPerKingdomAndDeterministicTerrain() {
        val wm1 = WorldManager()
        val s1 = wm1.createNewGame(seed = 424242L)
        val wm2 = WorldManager()
        val s2 = wm2.createNewGame(seed = 424242L)

        assertEquals(Faction.PLAYER, s1.playerRoc.faction)
        assertEquals(Faction.ENEMY, s1.enemyRoc.faction)
        assertEquals(
            wm1.chunkManager.getTerrain(30, 30),
            wm2.chunkManager.getTerrain(30, 30)
        )
        assertEquals(s1.resourceNodes.size, s2.resourceNodes.size)
    }

    @Test
    fun peaceProtectionBlocksDamageAndPreventsPrematurePeaceRestore() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 1234L)
        val playerTC = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }

        // In PEACE, Town Center inside kingdom territory is strictly protected
        assertTrue(wm.peaceWarManager.isBuildingProtected(state, playerTC))

        // Place an enemy infantry right next to player Town Center in PEACE — it MUST NOT damage it!
        val enemyInf = UnitEntity(
            id = "e_test_1",
            faction = Faction.ENEMY,
            type = UnitType.INFANTRY,
            x = playerTC.centerX + 1.1f,
            y = playerTC.centerY,
            hp = 135f,
            maxHp = 135f,
            targetEntityId = playerTC.id
        )
        state = state.copy(units = state.units + enemyInf)
        val afterPeaceTick = wm.combatManager.updateCombat(state, 1.0f)
        val tcAfterPeace = afterPeaceTick.buildings.first { it.id == playerTC.id }
        assertEquals(playerTC.maxHp, tcAfterPeace.hp, 0.001f)

        // Declare WAR -> Town Center becomes vulnerable!
        state = wm.peaceWarManager.declareWar(state, Faction.ENEMY)
        assertEquals(PeaceWarState.WAR, state.playerKingdom.peaceWarState)
        assertFalse(wm.peaceWarManager.isBuildingProtected(state, playerTC))

        val afterWarTick = wm.combatManager.updateCombat(state, 0.5f)
        val tcAfterWar = afterWarTick.buildings.first { it.id == playerTC.id }
        assertTrue("TC should take damage during WAR", tcAfterWar.hp < playerTC.maxHp)

        // Request peace while a player military unit is still OUTSIDE territory -> MUST stay RETURNING_TO_PEACE!
        val outsideUnit = UnitEntity(
            id = "p_outside",
            faction = Faction.PLAYER,
            type = UnitType.INFANTRY,
            x = state.enemyKingdom.territory.centerX,
            y = state.enemyKingdom.territory.centerY,
            hp = 135f,
            maxHp = 135f,
            isDeployedOutside = true
        )
        var sReturn = state.copy(units = state.units + outsideUnit, elapsedTime = 100f)
        sReturn = wm.peaceWarManager.requestReturnToPeace(sReturn, Faction.PLAYER)
        sReturn = wm.peaceWarManager.updateStates(sReturn)
        assertEquals(PeaceWarState.RETURNING_TO_PEACE, sReturn.playerKingdom.peaceWarState)

        // Move unit back inside kingdom, clear enemy invader, & satisfy combat cooldown + minimum war duration -> PEACE restored!
        sReturn = sReturn.copy(
            units = sReturn.units
                .filterNot { it.id == enemyInf.id }
                .map {
                    if (it.id == "p_outside") it.copy(x = state.playerKingdom.territory.centerX, y = state.playerKingdom.territory.centerY) else it
                },
            elapsedTime = maxOf(
                sReturn.playerKingdom.lastCombatTime + GameConfig.PEACE_COMBAT_COOLDOWN_SEC,
                sReturn.playerKingdom.warStartedAt + GameConfig.MIN_WAR_DURATION_SEC
            ) + 2f
        )
        sReturn = wm.peaceWarManager.updateStates(sReturn)
        assertEquals(PeaceWarState.PEACE, sReturn.playerKingdom.peaceWarState)
    }

    @Test
    fun rocUpgradesAndOrderedWaveDeploymentWorkWithDemolitionFirst() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 999L)
        // Grant resources and place a completed Roc Nest
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(food = 1000, wood = 1000, stone = 1000, iron = 1000, gold = 1000)
            )
        )
        val home = state.playerKingdom.territory
        state = wm.placePlayerBuilding(state, BuildingType.ROC_NEST, home.centerX.toInt() + 3, home.centerY.toInt() - 1)
        state = state.copy(
            buildings = state.buildings.map {
                if (it.type == BuildingType.ROC_NEST) it.copy(isComplete = true, buildProgress = 1f, hp = it.maxHp) else it
            }
        )

        val baseCap = RocManager.carryingCapacity(state.playerRoc)
        assertEquals(20, baseCap)
        state = wm.performResearch(state, ResearchType.ROC_CAPACITY)
        assertEquals(50, RocManager.carryingCapacity(state.playerRoc))

        // Add Archer, Infantry, and Demolition units
        val extraUnits = listOf(
            UnitEntity("arch_1", Faction.PLAYER, UnitType.ARCHER, home.centerX, home.centerY, 90f, 90f),
            UnitEntity("inf_1", Faction.PLAYER, UnitType.INFANTRY, home.centerX, home.centerY, 135f, 135f),
            UnitEntity("demo_1", Faction.PLAYER, UnitType.DEMOLITION, home.centerX, home.centerY, 155f, 155f)
        )
        state = state.copy(units = state.units + extraUnits)
        state = wm.deploymentManager.loadMilitaryUnitsIntoRoc(state, Faction.PLAYER, listOf("arch_1", "inf_1", "demo_1"))
        assertEquals(3, state.playerRoc.loadedUnitIds.size)

        // Ensure priority is Demolition first, then Infantry, then Archer
        state = RocManager.setPriorityOrder(state, Faction.PLAYER, listOf(UnitType.DEMOLITION, UnitType.INFANTRY, UnitType.ARCHER))
        state = RocManager.setWaveSize(state, Faction.PLAYER, 1)
        state = wm.deploymentManager.startWaveDeployment(state, Faction.PLAYER, state.playerRoc.x, state.playerRoc.y)

        // First queued unit MUST be DEMOLITION!
        assertEquals(UnitType.DEMOLITION, state.playerRoc.activeDeployment?.queue?.first()?.unitType)
        state = wm.deploymentManager.updateDeployments(state, wm.chunkManager, 1.0f)
        val demoUnit = state.units.first { it.id == "demo_1" }
        assertTrue(demoUnit.activity != UnitActivity.LOADED_IN_ROC)
        assertEquals(2, state.playerRoc.loadedUnitIds.size)
    }

    @Test
    fun agricultureFollowsRealGrowthCycleAndDeliversFoodToStorage() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 555L)
        val initialFood = state.playerKingdom.resources.food
        val home = state.playerKingdom.territory
        state = wm.placePlayerBuilding(state, BuildingType.FARM, home.centerX.toInt() - 4, home.centerY.toInt() + 2)
        val farm = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.FARM }
        val worker = state.units.first { it.faction == Faction.PLAYER && it.type == UnitType.WORKER }

        state = state.copy(
            buildings = state.buildings.map {
                if (it.id == farm.id) it.copy(isComplete = true, buildProgress = 1f, hp = it.maxHp) else it
            },
            units = state.units.map {
                if (it.id == worker.id) it.copy(x = farm.centerX, y = farm.centerY) else it
            }
        )
        state = wm.agricultureManager.assignWorkerToFarm(state, worker.id, farm.id)

        // Step simulation repeatedly through full planting -> growing -> harvest -> delivery cycle
        repeat(320) {
            state = wm.stepSimulation(state, 0.08f, home.centerX, home.centerY)
        }
        val updatedFarm = state.buildings.first { it.id == farm.id }
        assertTrue("Farm should complete at least 1 real crop cycle", (updatedFarm.farmState?.cyclesCompleted ?: 0) >= 1)
        assertTrue("Food should increase after harvest & delivery", state.playerKingdom.resources.food > initialFood)
        assertTrue(updatedFarm.farmState?.stage != null && updatedFarm.farmState.stage in CropStage.entries)
    }

    @Test
    fun gameStateMoshiRoundTripAndSimulationStepsCleanly() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 7777L)
        repeat(10) {
            state = wm.stepSimulation(state, 0.05f, state.playerKingdom.territory.centerX, state.playerKingdom.territory.centerY)
        }
        val exported = wm.exportForSave(state)
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val json = adapter.toJson(exported)
        val restored = adapter.fromJson(json)
        assertTrue("Restored state must not be null", restored != null)
        assertEquals(exported.seed, restored!!.seed)
        assertEquals(exported.buildings.size, restored.buildings.size)
        assertEquals(exported.units.size, restored.units.size)
        wm.restoreFromState(restored)
    }

    @Test
    fun resourceSiteUpgradesDepletionAndForestRegeneration() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 2025L)
        val home = state.playerKingdom.territory

        // Grant ample resources for upgrading
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(food = 1500, wood = 1500, stone = 1500, iron = 1500, gold = 1500)
            )
        )

        // Find or place a gold mine inside player territory and a wood node inside territory
        val insideGold = com.example.game.model.ResourceNode(
            id = "test_gold_inside",
            type = com.example.game.model.ResourceType.GOLD,
            tileX = home.centerX.toInt() + 2,
            tileY = home.centerY.toInt() + 2,
            remaining = 5,
            maxAmount = 200,
            level = 1
        )
        val outsideGold = com.example.game.model.ResourceNode(
            id = "test_gold_outside",
            type = com.example.game.model.ResourceType.GOLD,
            tileX = state.enemyKingdom.territory.centerX.toInt(),
            tileY = state.enemyKingdom.territory.centerY.toInt(),
            remaining = 200,
            maxAmount = 200,
            level = 1
        )
        val insideWood = com.example.game.model.ResourceNode(
            id = "test_wood_inside",
            type = com.example.game.model.ResourceType.WOOD,
            tileX = home.centerX.toInt() - 2,
            tileY = home.centerY.toInt() + 2,
            remaining = 20,
            maxAmount = 220,
            level = 1
        )
        state = state.copy(resourceNodes = state.resourceNodes + listOf(insideGold, outsideGold, insideWood))

        // Reject upgrade outside owned territory
        val afterOutsideAttempt = wm.startResourceSiteUpgrade(state, outsideGold.id)
        assertFalse(afterOutsideAttempt.resourceNodes.first { it.id == outsideGold.id }.isUpgrading)

        // Upgrade gold mine through levels 1 -> 2 -> 3 -> 4 -> 5
        for (expectedNext in 2..5) {
            state = wm.startResourceSiteUpgrade(state, insideGold.id)
            val upgrading = state.resourceNodes.first { it.id == insideGold.id }
            assertTrue(upgrading.isUpgrading)
            val dur = GameConfig.resourceSiteLevelDef(expectedNext).upgradeDurationSec
            state = wm.resourceManager.updateResourceNodes(state, dur + 0.5f)
            val upgraded = state.resourceNodes.first { it.id == insideGold.id }
            assertEquals(expectedNext, upgraded.level)
            assertFalse(upgraded.isUpgrading)
            assertEquals(
                GameConfig.resourceSiteLevelDef(expectedNext).workerCapacity,
                wm.resourceManager.workerCapacity(upgraded)
            )
        }

        // Mineral has finite reserves and becomes depleted when remaining reaches 0
        val (depletedNodes, taken) = wm.resourceManager.depleteNode(state.resourceNodes, insideGold.id, 10)
        assertEquals(5, taken)
        val goldAfter = depletedNodes.first { it.id == insideGold.id }
        assertEquals(0, goldAfter.remaining)
        assertTrue(goldAfter.isDepleted)

        // Forest regenerates over time via timed replanting
        state = state.copy(resourceNodes = depletedNodes)
        val woodBefore = state.resourceNodes.first { it.id == insideWood.id }.remaining
        state = wm.resourceManager.updateResourceNodes(state, GameConfig.FOREST_REGEN_INTERVAL_SEC + 0.2f)
        val woodAfter = state.resourceNodes.first { it.id == insideWood.id }.remaining
        assertTrue("Wood node should regenerate over time", woodAfter > woodBefore)
    }

    @Test
    fun expansionByFoundingNeutralSettlementsWithSquareBorders() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 3030L)
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(gold = 5000, wood = 2000, stone = 2000)
            )
        )

        // Neutral open expansion zones exist with NO land purchasing prices
        assertTrue("Expected at least 4 neutral expansion zones", state.expansionZones.size >= 4)
        val zone = state.expansionZones.first()
        val placePos = (-3..3).flatMap { dy -> (-3..3).map { dx -> (zone.centerX.toInt() - 1 + dx) to (zone.centerY.toInt() - 1 + dy) } }
            .first { (px, py) ->
                wm.territoryManager.canPlaceBuilding(state, wm.chunkManager, Faction.PLAYER, BuildingType.SETTLEMENT_CENTER, px, py)
            }
        val tx = placePos.first
        val ty = placePos.second

        // Cannot found inside enemy main kingdom
        val eHome = state.enemyKingdom.territory
        assertFalse(
            "Cannot found a settlement inside enemy main kingdom",
            wm.territoryManager.canPlaceBuilding(
                state, wm.chunkManager, Faction.PLAYER, BuildingType.SETTLEMENT_CENTER,
                eHome.centerX.toInt() - 1, eHome.centerY.toInt() - 1
            )
        )

        // Founding a SETTLEMENT_CENTER on open neutral ground creates a square-bordered Settlement
        state = wm.placePlayerBuilding(state, BuildingType.SETTLEMENT_CENTER, tx, ty)
        assertEquals(1, state.playerKingdom.settlements.size)
        val stl = state.playerKingdom.settlements.first()
        assertTrue("Settlement border must be square-shaped", stl.baseTerritory.isSquare)
        assertTrue(wm.territoryManager.isInsideKingdom(state, Faction.PLAYER, stl.baseTerritory.centerX, stl.baseTerritory.centerY))

        // Main kingdom buildings retain PEACE protection; external settlements stay exposed
        val pTc = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        val stlCenter = state.buildings.first { it.id == stl.centerBuildingId }
        assertTrue(wm.peaceWarManager.isBuildingProtected(state, pTc))
        assertFalse(wm.peaceWarManager.isBuildingProtected(state, stlCenter))
    }

    @Test
    fun multipleStorageBuildingsExpandCapacityCapDepositsAndSupportTimedUpgrades() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 4040L)
        val tc = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        val baseCap = wm.resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        assertEquals(GameConfig.BASE_TC_STORAGE_CAPACITY, baseCap)

        // Deposit should be capped at baseCap
        state = wm.resourceManager.addResources(state, Faction.PLAYER, com.example.game.model.ResourceType.WOOD, 10000)
        assertEquals(baseCap, state.playerKingdom.resources.wood)

        // Add two completed Storage buildings: capacity grows
        val storageNear = com.example.game.model.Building(
            id = "storage_near",
            faction = Faction.PLAYER,
            type = BuildingType.STORAGE,
            tileX = tc.tileX + 5,
            tileY = tc.tileY,
            sizeTiles = 2,
            hp = 380f,
            maxHp = 380f,
            buildProgress = 1f,
            isComplete = true,
            level = 1
        )
        val storageFar = storageNear.copy(id = "storage_far", tileX = tc.tileX - 6, tileY = tc.tileY)
        state = state.copy(
            buildings = state.buildings + listOf(storageNear, storageFar),
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(wood = 500, stone = 500, iron = 500, gold = 500)
            )
        )
        val withTwoStoragesCap = wm.resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        assertEquals(baseCap + GameConfig.STORAGE_CAPACITY_BY_LEVEL[0] * 2, withTwoStoragesCap)

        // Timed upgrade on storage_near levels 1 -> 2 increases capacity
        state = wm.upgradePlayerBuilding(state, "storage_near")
        val upgradingStorage = state.buildings.first { it.id == "storage_near" }
        assertTrue(upgradingStorage.isUpgrading)
        state = wm.buildingManager.updateBuildings(state, GameConfig.STORAGE_UPGRADE_DURATION_SEC[0] + 0.5f)
        val upgradedStorage = state.buildings.first { it.id == "storage_near" }
        assertEquals(2, upgradedStorage.level)
        assertFalse(upgradedStorage.isUpgrading)
        val upgradedCap = wm.resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        assertEquals(
            baseCap + GameConfig.STORAGE_CAPACITY_BY_LEVEL[1] + GameConfig.STORAGE_CAPACITY_BY_LEVEL[0],
            upgradedCap
        )

        // Worker carrying resource should target the nearest storage (storage_near) rather than distant TC
        val worker = UnitEntity(
            id = "w_carrier",
            faction = Faction.PLAYER,
            type = UnitType.WORKER,
            x = storageNear.centerX + 0.4f,
            y = storageNear.centerY,
            hp = 65f,
            maxHp = 65f,
            activity = UnitActivity.RETURNING_RESOURCE,
            carryingType = com.example.game.model.ResourceType.GOLD,
            carryingAmount = 10
        )
        state = state.copy(units = state.units + worker)
        val goldBefore = state.playerKingdom.resources.gold
        state = wm.unitManager.updateUnits(state, wm.chunkManager, 0.2f)
        assertTrue("Worker should deposit into nearby storage immediately", state.playerKingdom.resources.gold > goldBefore)
    }

    @Test
    fun idleWorkerDetectionExcludesAllActiveAndFarmCycleWorkers() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 5050L)
        val home = state.playerKingdom.territory

        val farm = com.example.game.model.Building(
            id = "farm_active",
            faction = Faction.PLAYER,
            type = BuildingType.FARM,
            tileX = home.centerX.toInt() - 4,
            tileY = home.centerY.toInt(),
            sizeTiles = 2,
            hp = 180f,
            maxHp = 180f,
            buildProgress = 1f,
            isComplete = true,
            farmState = com.example.game.model.FarmState(stage = CropStage.GROWING_1, assignedWorkerId = "w_farm_wait")
        )
        val workers = listOf(
            UnitEntity("w_idle", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.IDLE),
            UnitEntity("w_gather", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.GATHERING, targetEntityId = "n1"),
            UnitEntity("w_build", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.BUILDING, targetEntityId = "b1"),
            UnitEntity("w_repair", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.REPAIRING, targetEntityId = "b1"),
            UnitEntity("w_carry", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.RETURNING_RESOURCE, carryingAmount = 10, carryingType = com.example.game.model.ResourceType.WOOD),
            UnitEntity("w_farm", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.FARMING, targetEntityId = farm.id),
            UnitEntity("w_move", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.MOVING, targetX = home.centerX + 2f, targetY = home.centerY),
            UnitEntity("w_farm_wait", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.IDLE),
            UnitEntity("w_roc", Faction.PLAYER, UnitType.WORKER, home.centerX, home.centerY, 65f, 65f, activity = UnitActivity.LOADED_IN_ROC)
        )
        state = state.copy(buildings = state.buildings + farm, units = workers)

        val idle = wm.unitManager.getIdleWorkers(state, Faction.PLAYER)
        assertEquals(listOf("w_idle"), idle.map { it.id })
    }

    @Test
    fun townCenterRallyPointAutoAssignsWoodResourceFarmAndSpacedGround() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 6060L)
        val tc = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        val home = state.playerKingdom.territory

        val woodNode = com.example.game.model.ResourceNode(
            id = "rally_wood",
            type = com.example.game.model.ResourceType.WOOD,
            tileX = home.centerX.toInt() + 4,
            tileY = home.centerY.toInt(),
            remaining = 200,
            maxAmount = 220
        )
        val goldNode = com.example.game.model.ResourceNode(
            id = "rally_gold",
            type = com.example.game.model.ResourceType.GOLD,
            tileX = home.centerX.toInt() - 4,
            tileY = home.centerY.toInt(),
            remaining = 200,
            maxAmount = 200
        )
        val farm = com.example.game.model.Building(
            id = "rally_farm",
            faction = Faction.PLAYER,
            type = BuildingType.FARM,
            tileX = home.centerX.toInt() + 3,
            tileY = home.centerY.toInt() + 3,
            sizeTiles = 2,
            hp = 180f,
            maxHp = 180f,
            buildProgress = 1f,
            isComplete = true
        )
        state = state.copy(
            buildings = state.buildings + farm,
            resourceNodes = state.resourceNodes + listOf(woodNode, goldNode),
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(food = 900, gold = 500),
                populationCap = 30
            )
        )

        // 1. Forest rally -> new worker starts gathering wood
        state = wm.setBuildingRallyPoint(state, tc.id, woodNode.tileX + 0.5f, woodNode.tileY + 0.5f)
        assertEquals(com.example.game.model.RallyPointTargetType.FOREST, state.buildings.first { it.id == tc.id }.rallyPoint?.targetType)
        state = wm.trainPlayerUnit(state, tc.id, UnitType.WORKER)
        val idsBeforeWood = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val woodWorker = state.units.first { it.id !in idsBeforeWood }
        assertEquals(UnitActivity.GATHERING, woodWorker.activity)
        assertEquals(woodNode.id, woodWorker.targetEntityId)

        // 2. Gold mine rally -> new worker starts gathering gold
        state = wm.setBuildingRallyPoint(state, tc.id, goldNode.tileX + 0.5f, goldNode.tileY + 0.5f)
        assertEquals(com.example.game.model.RallyPointTargetType.RESOURCE, state.buildings.first { it.id == tc.id }.rallyPoint?.targetType)
        state = wm.trainPlayerUnit(state, tc.id, UnitType.WORKER)
        val idsBeforeGold = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val goldWorker = state.units.first { it.id !in idsBeforeGold }
        assertEquals(UnitActivity.GATHERING, goldWorker.activity)
        assertEquals(goldNode.id, goldWorker.targetEntityId)

        // 3. Farm rally -> first worker farms, second worker waits nearby instead of overwriting
        state = wm.setBuildingRallyPoint(state, tc.id, farm.centerX, farm.centerY)
        assertEquals(com.example.game.model.RallyPointTargetType.FARM, state.buildings.first { it.id == tc.id }.rallyPoint?.targetType)
        state = wm.trainPlayerUnit(state, tc.id, UnitType.WORKER)
        val idsBeforeFarm1 = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val farmer1 = state.units.first { it.id !in idsBeforeFarm1 }
        assertEquals(UnitActivity.FARMING, farmer1.activity)
        assertEquals(farm.id, farmer1.targetEntityId)
        assertEquals(farmer1.id, state.buildings.first { it.id == farm.id }.farmState?.assignedWorkerId)

        state = wm.trainPlayerUnit(state, tc.id, UnitType.WORKER)
        val idsBeforeFarm2 = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val farmer2 = state.units.first { it.id !in idsBeforeFarm2 }
        assertEquals(UnitActivity.MOVING, farmer2.activity)
        assertEquals(farmer1.id, state.buildings.first { it.id == farm.id }.farmState?.assignedWorkerId)

        // 4. Empty ground rally -> multiple newly trained workers spread out to distinct nearby spots
        val gx = home.centerX + 5.0f
        val gy = home.centerY - 4.0f
        state = wm.setBuildingRallyPoint(state, tc.id, gx, gy)
        state = wm.trainPlayerUnit(state, tc.id, UnitType.WORKER)
        val idsBeforeG1 = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val gw1 = state.units.first { it.id !in idsBeforeG1 }
        state = wm.trainPlayerUnit(state, tc.id, UnitType.WORKER)
        val idsBeforeG2 = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val gw2 = state.units.first { it.id !in idsBeforeG2 }

        assertEquals(UnitActivity.MOVING, gw1.activity)
        assertEquals(UnitActivity.MOVING, gw2.activity)
        val distBetweenTargets = kotlin.math.hypot((gw1.targetX!! - gw2.targetX!!).toDouble(), (gw1.targetY!! - gw2.targetY!!).toDouble())
        assertTrue("Arriving workers must choose distinct spaced spots near the flag", distBetweenTargets >= 0.5)
    }

    @Test
    fun barracksMaintainIndependentRallyPointsAndPersistThroughSaveRestore() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 7070L)
        val home = state.playerKingdom.territory

        val b1 = com.example.game.model.Building(
            id = "barracks_1",
            faction = Faction.PLAYER,
            type = BuildingType.BARRACKS,
            tileX = home.centerX.toInt() - 6,
            tileY = home.centerY.toInt() + 2,
            sizeTiles = 3,
            hp = 540f,
            maxHp = 540f,
            buildProgress = 1f,
            isComplete = true
        )
        val b2 = b1.copy(
            id = "barracks_2",
            tileX = home.centerX.toInt() + 4,
            tileY = home.centerY.toInt() - 5
        )
        state = state.copy(
            buildings = state.buildings + listOf(b1, b2),
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(food = 800, wood = 500, iron = 500, gold = 500),
                populationCap = 30
            )
        )

        val flag1X = home.centerX - 8f
        val flag1Y = home.centerY + 6f
        val flag2X = home.centerX + 9f
        val flag2Y = home.centerY - 7f

        state = wm.setBuildingRallyPoint(state, "barracks_1", flag1X, flag1Y)
        state = wm.setBuildingRallyPoint(state, "barracks_2", flag2X, flag2Y)

        // Verify save/restore round-trip preserves exact rally flags for both barracks
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        val r1 = restored.buildings.first { it.id == "barracks_1" }.rallyPoint!!
        val r2 = restored.buildings.first { it.id == "barracks_2" }.rallyPoint!!
        assertTrue(kotlin.math.hypot(r1.x - r2.x, r1.y - r2.y) > 10f)

        // Train one soldier at each Barracks and confirm they march to their own Barracks' rally flag
        state = wm.trainPlayerUnit(restored, "barracks_1", UnitType.INFANTRY)
        val idsAfterB1 = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val s1 = state.units.first { it.id !in idsAfterB1 }

        state = wm.trainPlayerUnit(state, "barracks_2", UnitType.ARCHER)
        val idsAfterB2 = state.units.map { it.id }.toSet()
        state = wm.buildingManager.updateBuildings(state, 10f, wm.chunkManager)
        val s2 = state.units.first { it.id !in idsAfterB2 }

        assertEquals(UnitActivity.MOVING, s1.activity)
        assertEquals(UnitActivity.MOVING, s2.activity)
        assertTrue(
            "Soldier from barracks_1 should move near rally flag 1",
            kotlin.math.hypot(s1.targetX!! - r1.x, s1.targetY!! - r1.y) < 3.5f
        )
        assertTrue(
            "Soldier from barracks_2 should move near rally flag 2",
            kotlin.math.hypot(s2.targetX!! - r2.x, s2.targetY!! - r2.y) < 3.5f
        )
    }

    @Test
    fun copperAndCoalGenerateExtractStoreAndUpgradeToLevel5() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 8080L)
        val home = state.playerKingdom.territory

        val copperNodes = state.resourceNodes.filter { it.type == com.example.game.model.ResourceType.COPPER }
        val coalNodes = state.resourceNodes.filter { it.type == com.example.game.model.ResourceType.COAL }
        assertTrue("Procedural world should contain Copper deposits", copperNodes.isNotEmpty())
        assertTrue("Procedural world should contain Coal deposits", coalNodes.isNotEmpty())
        assertEquals("خيول", com.example.game.model.PlannedResourceType.HORSES.labelAr)
        assertFalse(com.example.game.model.PlannedResourceType.HORSES.implemented)

        // Add explicit inside-territory Copper & Coal sites for deterministic 1->5 upgrade & depletion test
        val copperInside = com.example.game.model.ResourceNode(
            id = "test_copper",
            type = com.example.game.model.ResourceType.COPPER,
            tileX = home.centerX.toInt() + 2,
            tileY = home.centerY.toInt() - 2,
            remaining = 10,
            maxAmount = 210
        )
        val coalInside = com.example.game.model.ResourceNode(
            id = "test_coal",
            type = com.example.game.model.ResourceType.COAL,
            tileX = home.centerX.toInt() - 2,
            tileY = home.centerY.toInt() - 2,
            remaining = 15,
            maxAmount = 240
        )
        state = state.copy(
            resourceNodes = state.resourceNodes + listOf(copperInside, coalInside),
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(
                    food = 1500, wood = 1500, stone = 1500, iron = 1500, gold = 1500, copper = 40, coal = 30
                )
            )
        )

        for (nextLvl in 2..5) {
            state = wm.startResourceSiteUpgrade(state, copperInside.id)
            assertTrue(state.resourceNodes.first { it.id == copperInside.id }.isUpgrading)
            state = wm.resourceManager.updateResourceNodes(state, GameConfig.resourceSiteLevelDef(nextLvl).upgradeDurationSec + 0.5f)
            assertEquals(nextLvl, state.resourceNodes.first { it.id == copperInside.id }.level)
        }

        // Finite depletion for Copper & Coal
        val (afterCopper, takenCopper) = wm.resourceManager.depleteNode(state.resourceNodes, copperInside.id, 25)
        assertEquals(10, takenCopper)
        assertTrue(afterCopper.first { it.id == copperInside.id }.isDepleted)

        val (afterCoal, takenCoal) = wm.resourceManager.depleteNode(afterCopper, coalInside.id, 20)
        assertEquals(15, takenCoal)
        assertTrue(afterCoal.first { it.id == coalInside.id }.isDepleted)

        // Storage caps Copper & Coal deposits correctly
        val cap = wm.resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        state = wm.resourceManager.addResources(state, Faction.PLAYER, com.example.game.model.ResourceType.COPPER, 10000)
        state = wm.resourceManager.addResources(state, Faction.PLAYER, com.example.game.model.ResourceType.COAL, 10000)
        assertEquals(cap, state.playerKingdom.resources.copper)
        assertEquals(cap, state.playerKingdom.resources.coal)
    }

    @Test
    fun warMinimumDurationPreventsInstantPeaceProtectionExploitation() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 8181L)

        // Declare war explicitly at elapsedTime = 50f
        state = state.copy(elapsedTime = 50f)
        state = wm.declareWarAgainst(state, Faction.ENEMY)
        assertEquals(PeaceWarState.WAR, state.playerKingdom.peaceWarState)
        assertEquals(PeaceWarState.WAR, state.enemyKingdom.peaceWarState)

        // Immediately request peace with 0 outside units & no combat -> MUST stay RETURNING_TO_PEACE!
        state = wm.peaceWarManager.requestReturnToPeace(state, Faction.PLAYER)
        state = wm.peaceWarManager.updateStates(state)
        assertEquals(PeaceWarState.RETURNING_TO_PEACE, state.playerKingdom.peaceWarState)
        assertTrue(wm.peaceWarManager.remainingPeaceCooldownSec(state, Faction.PLAYER) > 0f)

        // Advance past MIN_WAR_DURATION_SEC and PEACE_COMBAT_COOLDOWN_SEC -> PEACE restored
        state = state.copy(
            elapsedTime = state.elapsedTime + maxOf(GameConfig.MIN_WAR_DURATION_SEC, GameConfig.PEACE_COMBAT_COOLDOWN_SEC) + 1f
        )
        state = wm.peaceWarManager.updateStates(state)
        assertEquals(PeaceWarState.PEACE, state.playerKingdom.peaceWarState)
        assertEquals(PeaceWarState.PEACE, state.enemyKingdom.peaceWarState)
    }

    @Test
    fun kingdomDestructionRulesAndRocRemainsNonCombat() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 8282L)
        val enemyHome = state.enemyKingdom.territory
        val enemyTC = state.buildings.first { it.faction == Faction.ENEMY && it.type == BuildingType.TOWN_CENTER }

        // Add Enemy House & Storage + excess units (so we verify House destruction reduces popCap WITHOUT deleting existing units)
        val enemyHouse = com.example.game.model.Building(
            id = "e_house",
            faction = Faction.ENEMY,
            type = BuildingType.HOUSE,
            tileX = enemyHome.centerX.toInt() - 4,
            tileY = enemyHome.centerY.toInt(),
            sizeTiles = 2,
            hp = 5f,
            maxHp = 220f,
            buildProgress = 1f,
            isComplete = true
        )
        val enemyStorage = com.example.game.model.Building(
            id = "e_storage",
            faction = Faction.ENEMY,
            type = BuildingType.STORAGE,
            tileX = enemyHome.centerX.toInt() + 3,
            tileY = enemyHome.centerY.toInt(),
            sizeTiles = 2,
            hp = 5f,
            maxHp = 380f,
            buildProgress = 1f,
            isComplete = true
        )
        val attackerHouse = UnitEntity(
            id = "p_atk_house",
            faction = Faction.PLAYER,
            type = UnitType.INFANTRY,
            x = enemyHouse.centerX + 0.8f,
            y = enemyHouse.centerY,
            hp = 135f,
            maxHp = 135f,
            targetEntityId = enemyHouse.id
        )
        val attackerStorage = UnitEntity(
            id = "p_atk_storage",
            faction = Faction.PLAYER,
            type = UnitType.INFANTRY,
            x = enemyStorage.centerX + 0.8f,
            y = enemyStorage.centerY,
            hp = 135f,
            maxHp = 135f,
            targetEntityId = enemyStorage.id
        )

        state = state.copy(
            buildings = state.buildings + listOf(enemyHouse, enemyStorage),
            units = state.units + listOf(attackerHouse, attackerStorage),
            enemyKingdom = state.enemyKingdom.copy(
                resources = state.enemyKingdom.resources.copy(gold = 400, wood = 400, copper = 100, coal = 100),
                populationCap = 20
            )
        )
        val enemyUnitsBefore = state.units.count { it.faction == Faction.ENEMY }
        state = wm.declareWarAgainst(state, Faction.ENEMY)

        // Position player's Roc right over enemy TC -> Roc must remain strictly non-combat
        state = state.copy(playerRoc = state.playerRoc.copy(x = enemyTC.centerX, y = enemyTC.centerY))
        val enemyPopCapWithHouse = wm.combatManager.updateCombat(
            state.copy(units = emptyList()),
            0.01f
        ).enemyKingdom.populationCap
        state = wm.combatManager.updateCombat(state, 0.5f)

        // House & Storage destroyed; enemy units preserved; storage resource loss applied; enemy popCap reduced
        assertTrue(state.buildings.none { it.id == enemyHouse.id })
        assertTrue(state.buildings.none { it.id == enemyStorage.id })
        assertEquals(enemyUnitsBefore, state.units.count { it.faction == Faction.ENEMY })
        assertTrue("Enemy popCap should drop after House destruction", state.enemyKingdom.populationCap < enemyPopCapWithHouse)
        assertEquals(300, state.enemyKingdom.resources.gold)
        assertEquals(75, state.enemyKingdom.resources.copper)

        // Destroyed House/Storage did NOT let the non-combat Roc scratch the enemy Town Center
        val tcAfterRoc = state.buildings.first { it.id == enemyTC.id }
        assertEquals(enemyTC.maxHp, tcAfterRoc.hp, 0.001f)

        // Now destroy Enemy Town Center -> enemy defeated immediately & protection disabled
        val killer = UnitEntity(
            id = "p_tc_killer",
            faction = Faction.PLAYER,
            type = UnitType.DEMOLITION,
            x = enemyTC.centerX + 0.9f,
            y = enemyTC.centerY,
            hp = 155f,
            maxHp = 155f,
            targetEntityId = enemyTC.id
        )
        state = state.copy(
            buildings = state.buildings.map { if (it.id == enemyTC.id) it.copy(hp = 5f) else it },
            units = state.units + killer
        )
        state = wm.combatManager.updateCombat(state, 0.5f)
        assertTrue(state.enemyKingdom.defeated)
        assertEquals(com.example.game.model.MatchOutcome.VICTORY, state.outcome)
        // Verify protection is disabled for defeated kingdom even if its state were PEACE
        val defeatedDummyBld = enemyHouse.copy(id = "e_after_defeat", hp = 100f)
        val defeatedPeaceState = state.copy(enemyKingdom = state.enemyKingdom.copy(peaceWarState = PeaceWarState.PEACE, defeated = true))
        assertFalse(wm.peaceWarManager.isBuildingProtected(defeatedPeaceState, defeatedDummyBld))
    }

    @Test
    fun militaryCommandsAndStancesOperateProperlyAndPersist() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 8383L)
        val home = state.playerKingdom.territory
        val enemyHome = state.enemyKingdom.territory

        // Add completed Roc Nest so reload-into-Roc works
        val nest = com.example.game.model.Building(
            id = "p_nest_cmd",
            faction = Faction.PLAYER,
            type = BuildingType.ROC_NEST,
            tileX = home.centerX.toInt() + 4,
            tileY = home.centerY.toInt() - 4,
            sizeTiles = 3,
            hp = 400f,
            maxHp = 400f,
            buildProgress = 1f,
            isComplete = true
        )
        val enemyTower = com.example.game.model.Building(
            id = "e_tower",
            faction = Faction.ENEMY,
            type = BuildingType.TOWER,
            tileX = enemyHome.centerX.toInt() - 2,
            tileY = enemyHome.centerY.toInt() - 3,
            sizeTiles = 2,
            hp = 450f,
            maxHp = 450f,
            buildProgress = 1f,
            isComplete = true
        )
        val enemyFarm = com.example.game.model.Building(
            id = "e_farm",
            faction = Faction.ENEMY,
            type = BuildingType.FARM,
            tileX = enemyHome.centerX.toInt() - 1,
            tileY = enemyHome.centerY.toInt() + 1,
            sizeTiles = 2,
            hp = 180f,
            maxHp = 180f,
            buildProgress = 1f,
            isComplete = true
        )
        val inf1 = UnitEntity("p_inf1", Faction.PLAYER, UnitType.INFANTRY, enemyHome.centerX - 3f, enemyHome.centerY - 1f, 135f, 135f)
        val inf2 = UnitEntity("p_inf2", Faction.PLAYER, UnitType.INFANTRY, enemyHome.centerX - 3.5f, enemyHome.centerY, 135f, 135f)
        val reserve = UnitEntity("p_res", Faction.PLAYER, UnitType.INFANTRY, home.centerX + 1f, home.centerY + 1f, 135f, 135f)

        state = state.copy(
            buildings = state.buildings + listOf(nest, enemyTower, enemyFarm),
            units = state.units + listOf(inf1, inf2, reserve)
        )
        state = wm.declareWarAgainst(state, Faction.ENEMY)

        // 1. Prioritize Towers vs Prioritize Economic Buildings
        state = wm.unitManager.issuePriorityOrder(state, setOf("p_inf1"), com.example.game.model.AttackPriority.TOWERS)
        state = wm.unitManager.issuePriorityOrder(state, setOf("p_inf2"), com.example.game.model.AttackPriority.ECONOMIC)
        state = wm.combatManager.updateCombat(state, 0.2f)
        assertEquals("e_tower", state.units.first { it.id == "p_inf1" }.targetEntityId)
        assertEquals("e_farm", state.units.first { it.id == "p_inf2" }.targetEntityId)

        // 2. Group Target Attack focuses both units on one target
        state = wm.unitManager.issueGroupTargetAttackOrder(state, setOf("p_inf1", "p_inf2"), "e_tower", enemyTower.centerX, enemyTower.centerY)
        assertEquals("e_tower", state.units.first { it.id == "p_inf1" }.targetEntityId)
        assertEquals("e_tower", state.units.first { it.id == "p_inf2" }.targetEntityId)

        // 3. Hold Position keeps unit stationary and won't chase out-of-range enemies
        state = wm.unitManager.issueHoldPositionOrder(state, setOf("p_inf1"))
        val uHold = state.units.first { it.id == "p_inf1" }
        assertEquals(UnitActivity.HOLDING, uHold.activity)
        assertEquals(com.example.game.model.UnitStance.HOLD_POSITION, uHold.stance)
        state = wm.unitManager.updateUnits(state, wm.chunkManager, 0.5f)
        assertEquals(uHold.x, state.units.first { it.id == "p_inf1" }.x, 0.05f)

        // 4. Stop resets activity & target
        state = wm.unitManager.issueStopOrder(state, setOf("p_inf1"))
        assertEquals(UnitActivity.IDLE, state.units.first { it.id == "p_inf1" }.activity)
        assertEquals(com.example.game.model.UnitStance.NORMAL, state.units.first { it.id == "p_inf1" }.stance)

        // 5. Guard Location sets GUARD stance & anchor coords
        state = wm.unitManager.issueGuardLocationOrder(state, setOf("p_inf1"), home.centerX + 3f, home.centerY)
        val uGuard = state.units.first { it.id == "p_inf1" }
        assertEquals(UnitActivity.GUARDING, uGuard.activity)
        assertEquals(com.example.game.model.UnitStance.GUARD, uGuard.stance)
        assertTrue(uGuard.guardX != null && uGuard.guardY != null)

        // 6. Attack Move marks isAttackMoving and stores destination
        state = wm.unitManager.issueAttackMoveOrder(state, setOf("p_inf2"), enemyHome.centerX, enemyHome.centerY)
        val uAM = state.units.first { it.id == "p_inf2" }
        assertTrue(uAM.isAttackMoving)
        assertTrue(uAM.attackMoveX != null && uAM.attackMoveY != null)

        // 7. Request Reinforcements dispatches idle reserve soldier inside kingdom
        state = wm.requestReinforcements(state, enemyHome.centerX, enemyHome.centerY, setOf("p_inf1", "p_inf2"))
        assertTrue(state.units.first { it.id == "p_res" }.isAttackMoving)

        // 8. Retreat sends unit back toward home territory
        state = wm.unitManager.issueRetreatOrder(state, setOf("p_inf2"))
        assertEquals(UnitActivity.RETREATING, state.units.first { it.id == "p_inf2" }.activity)

        // 9. Moshi round-trip preserves new fields (copper, coal, warStartedAt, stance, attackPriority, guardX/Y, isAttackMoving)
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        assertEquals(state.playerKingdom.resources.copper, restored.playerKingdom.resources.copper)
        assertEquals(state.playerKingdom.resources.coal, restored.playerKingdom.resources.coal)
        assertEquals(state.playerKingdom.warStartedAt, restored.playerKingdom.warStartedAt, 0.01f)
        assertEquals(com.example.game.model.UnitStance.GUARD, restored.units.first { it.id == "p_inf1" }.stance)
        assertEquals(com.example.game.model.AttackPriority.TOWERS, restored.units.first { it.id == "p_inf1" }.attackPriority)
        assertTrue(restored.units.first { it.id == "p_res" }.isAttackMoving)

        // 10. Recall and reload surviving troops into Roc
        val reloaded = wm.recallAndReloadIntoRoc(state, Faction.PLAYER)
        assertTrue("Surviving military troops should be loaded into Roc", reloaded.playerRoc.loadedUnitIds.isNotEmpty())
        assertTrue(reloaded.playerRoc.isRecalling)
        assertEquals(PeaceWarState.RETURNING_TO_PEACE, reloaded.playerKingdom.peaceWarState)
    }

    @Test
    fun rocAndEagleAutoExploreRevealsFogChainsWaypointsAndPersists() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 9090L)
        val home = state.playerKingdom.territory

        // 1. Toggle player Roc auto-explore ON -> selects an unexplored waypoint
        state = RocManager.toggleAutoExplore(state, Faction.PLAYER, wm.chunkManager)
        assertTrue(state.playerRoc.autoExplore)
        val firstTx = state.playerRoc.targetX
        val firstTy = state.playerRoc.targetY
        assertTrue("Auto-explore must pick an initial waypoint", firstTx != null && firstTy != null)
        assertEquals(
            com.example.game.model.FogState.UNEXPLORED,
            wm.chunkManager.peekFog(firstTx!!.toInt(), firstTy!!.toInt())
        )

        val startX = state.playerRoc.x
        val startY = state.playerRoc.y

        // 2. Step simulation until player Roc flies over and arrives at the first waypoint
        var chained = false
        for (i in 0 until 260) {
            state = wm.stepSimulation(state, 0.08f, home.centerX, home.centerY)
            if (state.playerRoc.targetX != firstTx || state.playerRoc.targetY != firstTy) {
                chained = true
                break
            }
        }
        assertTrue(
            "Player Roc should have moved from its starting position",
            kotlin.math.hypot(state.playerRoc.x - startX, state.playerRoc.y - startY) > 1.0f
        )
        assertTrue("Player Roc should seamlessly chain to a next waypoint on arrival", chained)
        assertTrue("Auto-explore must remain active after arrival", state.playerRoc.autoExplore)
        assertTrue("Next waypoint must be assigned immediately", state.playerRoc.targetX != null && state.playerRoc.targetY != null)
        assertTrue(
            "Arrived tile should now be explored or visible in fog-of-war",
            wm.chunkManager.peekFog(firstTx.toInt(), firstTy.toInt()) != com.example.game.model.FogState.UNEXPLORED
        )

        // 3. Moshi round-trip preserves autoExplore & exploreCursor
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        assertEquals(state.playerRoc.autoExplore, restored.playerRoc.autoExplore)
        assertEquals(state.playerRoc.exploreCursor, restored.playerRoc.exploreCursor)

        // 4. Manual sendRocTo disables autoExplore
        val sent = RocManager.sendRocTo(state, Faction.PLAYER, home.centerX + 5f, home.centerY + 5f)
        assertFalse(sent.playerRoc.autoExplore)

        // 5. startWaveDeployment disables autoExplore when troops are loaded
        val withAuto = RocManager.setAutoExplore(state, Faction.PLAYER, true, wm.chunkManager).let { s ->
            val soldier = UnitEntity("deploy_test_inf", Faction.PLAYER, UnitType.INFANTRY, s.playerRoc.x, s.playerRoc.y, 135f, 135f, activity = UnitActivity.LOADED_IN_ROC)
            s.copy(
                units = s.units + soldier,
                playerRoc = s.playerRoc.copy(loadedUnitIds = s.playerRoc.loadedUnitIds + soldier.id)
            )
        }
        val deployed = wm.deploymentManager.startWaveDeployment(withAuto, Faction.PLAYER, home.centerX + 4f, home.centerY)
        assertFalse(deployed.playerRoc.autoExplore)

        // 6. recallAllTroopsAndRoc disables autoExplore
        val withAuto2 = RocManager.setAutoExplore(state, Faction.PLAYER, true, wm.chunkManager)
        val recalled = wm.deploymentManager.recallAllTroopsAndRoc(withAuto2, Faction.PLAYER)
        assertFalse(recalled.playerRoc.autoExplore)

        // 7. Enemy Eagle/Roc auto-explore activates via AIManager when in PEACE and elapsedTime > 15f
        var aiState = wm.createNewGame(seed = 9191L)
        assertFalse(aiState.enemyRoc.autoExplore)
        aiState = aiState.copy(
            elapsedTime = 20f,
            aiState = aiState.aiState.copy(decisionTimer = 99f, isAttacking = false, nextAttackAt = 999f),
            enemyKingdom = aiState.enemyKingdom.copy(peaceWarState = PeaceWarState.PEACE)
        )
        aiState = wm.aiManager.updateAI(aiState, wm.chunkManager, 0.1f)
        assertTrue("Enemy Eagle/Roc should enable auto-explore during peaceful scouting", aiState.enemyRoc.autoExplore)
        val enemyFirstTx = aiState.enemyRoc.targetX
        val enemyFirstTy = aiState.enemyRoc.targetY
        assertTrue("Enemy Eagle/Roc should select an exploration waypoint", enemyFirstTx != null && enemyFirstTy != null)

        var enemyMoved = false
        val ex0 = aiState.enemyRoc.x
        val ey0 = aiState.enemyRoc.y
        repeat(60) {
            aiState = RocManager.updateRocs(aiState, 0.1f, wm.chunkManager)
        }
        if (kotlin.math.hypot(aiState.enemyRoc.x - ex0, aiState.enemyRoc.y - ey0) > 2f) {
            enemyMoved = true
        }
        assertTrue("Enemy Eagle/Roc should actively patrol/sweep across the map", enemyMoved)
    }

    @Test
    fun fixedKingdomMinesUpgradeDeepVeinsAndTreePlantingWorks() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 9595L)
        val pHome = state.playerKingdom.territory
        val eHome = state.enemyKingdom.territory

        // 1. Both kingdoms must have all 5 fixed mines strictly inside starting territory
        val expectedTypes = setOf(
            com.example.game.model.ResourceType.GOLD,
            com.example.game.model.ResourceType.IRON,
            com.example.game.model.ResourceType.STONE,
            com.example.game.model.ResourceType.COPPER,
            com.example.game.model.ResourceType.COAL
        )
        val playerFixed = state.resourceNodes.filter {
            it.isFixedKingdomMine && state.playerKingdom.containsPoint(it.tileX + 0.5f, it.tileY + 0.5f)
        }
        val enemyFixed = state.resourceNodes.filter {
            it.isFixedKingdomMine && state.enemyKingdom.containsPoint(it.tileX + 0.5f, it.tileY + 0.5f)
        }
        assertEquals(expectedTypes, playerFixed.map { it.type }.toSet())
        assertEquals(expectedTypes, enemyFixed.map { it.type }.toSet())
        assertTrue(playerFixed.all { it.remaining == GameConfig.FIXED_MINE_BASE_AMOUNT && it.maxAmount == GameConfig.FIXED_MINE_BASE_AMOUNT })

        // Verify richer world resources count
        assertTrue("World should contain abundant resource deposits", state.resourceNodes.size >= 100)

        // 2. Fixed kingdom mine NEVER depletes even under huge extraction
        val fixedGold = playerFixed.first { it.type == com.example.game.model.ResourceType.GOLD }
        val (afterHeavyMine, takenHeavy) = wm.resourceManager.depleteNode(state.resourceNodes, fixedGold.id, 9999)
        assertEquals(9999, takenHeavy)
        val goldAfterHeavy = afterHeavyMine.first { it.id == fixedGold.id }
        assertFalse("Fixed kingdom mine must never be depleted", goldAfterHeavy.isDepleted)
        assertEquals(GameConfig.FIXED_MINE_BASE_AMOUNT, goldAfterHeavy.remaining)

        // Upgrading a fixed mine boosts level & keeps reserves permanently full at new maxAmount
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(food = 1000, wood = 1000, stone = 1000, iron = 1000, gold = 1000)
            ),
            resourceNodes = afterHeavyMine
        )
        state = wm.startResourceSiteUpgrade(state, fixedGold.id)
        assertTrue(state.resourceNodes.first { it.id == fixedGold.id }.isUpgrading)
        val dur2 = GameConfig.resourceSiteLevelDef(2).upgradeDurationSec
        state = wm.resourceManager.updateResourceNodes(state, dur2 + 0.5f)
        val upgradedGold = state.resourceNodes.first { it.id == fixedGold.id }
        assertEquals(2, upgradedGold.level)
        assertFalse(upgradedGold.isDepleted)
        assertEquals(GameConfig.FIXED_MINE_BASE_AMOUNT + GameConfig.FIXED_MINE_RESERVE_BONUS_PER_LEVEL, upgradedGold.maxAmount)
        assertEquals(upgradedGold.maxAmount, upgradedGold.remaining)
        assertEquals("منجم ذهب ثابت", wm.resourceManager.siteNameAr(upgradedGold))

        // 3. Tree planting validation: reject outside territory and on top of Town Center
        val beforeInvalid = state.resourceNodes.size
        val outsideTry = wm.plantPlayerTree(state, eHome.centerX.toInt(), eHome.centerY.toInt())
        assertEquals(beforeInvalid, outsideTry.resourceNodes.size)
        val tcTry = wm.plantPlayerTree(state, pHome.centerX.toInt(), pHome.centerY.toInt())
        assertEquals(beforeInvalid, tcTry.resourceNodes.size)

        // 4. Find an empty walkable tile inside player territory and plant a tree
        val plantTile = (-5..5).flatMap { dy -> (-5..5).map { dx -> (pHome.centerX.toInt() + dx) to (pHome.centerY.toInt() + dy) } }
            .first { (tx, ty) ->
                wm.chunkManager.getTerrain(tx, ty).walkable &&
                    state.playerKingdom.containsPoint(tx + 0.5f, ty + 0.5f) &&
                    state.buildings.none { b -> tx in b.tileX until (b.tileX + b.sizeTiles) && ty in b.tileY until (b.tileY + b.sizeTiles) } &&
                    state.resourceNodes.none { it.tileX == tx && it.tileY == ty }
            }
        val foodBefore = state.playerKingdom.resources.food
        val goldBefore = state.playerKingdom.resources.gold
        state = wm.plantPlayerTree(state, plantTile.first, plantTile.second)
        assertEquals(foodBefore - GameConfig.TREE_PLANT_COST.food, state.playerKingdom.resources.food)
        assertEquals(goldBefore - GameConfig.TREE_PLANT_COST.gold, state.playerKingdom.resources.gold)

        val planted = state.resourceNodes.first { it.isPlantedTree }
        assertEquals(com.example.game.model.ResourceType.WOOD, planted.type)
        assertEquals(GameConfig.TREE_INITIAL_WOOD, planted.remaining)
        assertEquals(GameConfig.TREE_PLANT_MAX_AMOUNT, planted.maxAmount)
        assertEquals("شجرة مغروسة", wm.resourceManager.siteNameAr(planted))

        // Reject planting on the same occupied tile
        val countAfterPlant = state.resourceNodes.size
        val dupTry = wm.plantPlayerTree(state, plantTile.first, plantTile.second)
        assertEquals(countAfterPlant, dupTry.resourceNodes.size)

        // Planted tree grows automatically via timed forest regeneration
        state = wm.resourceManager.updateResourceNodes(state, GameConfig.FOREST_REGEN_INTERVAL_SEC + 0.5f)
        val grownTree = state.resourceNodes.first { it.id == planted.id }
        assertTrue("Planted tree should regenerate/grow over time", grownTree.remaining > GameConfig.TREE_INITIAL_WOOD)

        // 5. Moshi round-trip preserves isFixedKingdomMine & isPlantedTree
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        assertTrue(restored.resourceNodes.first { it.id == fixedGold.id }.isFixedKingdomMine)
        assertTrue(restored.resourceNodes.first { it.id == planted.id }.isPlantedTree)
    }

    @Test
    fun externalSettlementsResourceParcelsAndMarketWork() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 4242L)

        // 1. Neutral open expansion zones are generated with natural resource deposits
        assertTrue("Expected at least 4 neutral expansion zones", state.expansionZones.size >= 4)
        val goldZone = state.expansionZones.firstOrNull { it.zoneType == com.example.game.model.ResourceZoneType.GOLD_RICH }
            ?: state.expansionZones.first()
        assertTrue(
            "Rich zone should contain natural resource deposits inside its square border",
            state.resourceNodes.any { goldZone.contains(it.tileX + 0.5f, it.tileY + 0.5f) }
        )

        // Give player abundant materials for founding & developing the settlement
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = com.example.game.model.ResourceAmounts(
                    food = 4000, wood = 4000, stone = 4000, iron = 2000, gold = 6000, copper = 1000, coal = 1000
                )
            )
        )

        // 2. Place SETTLEMENT_CENTER on open neutral zone -> auto-creates square-bordered Settlement
        val cx = goldZone.centerX.toInt() - 1
        val cy = goldZone.centerY.toInt() - 1
        val centerPos = (-3..3).flatMap { dy -> (-3..3).map { dx -> (cx + dx) to (cy + dy) } }
            .firstOrNull { (tx, ty) ->
                wm.territoryManager.canPlaceBuilding(state, wm.chunkManager, Faction.PLAYER, BuildingType.SETTLEMENT_CENTER, tx, ty)
            }
        assertTrue("Should find valid tile for Settlement Center inside neutral zone", centerPos != null)
        state = wm.placePlayerBuilding(state, BuildingType.SETTLEMENT_CENTER, centerPos!!.first, centerPos.second)
        assertEquals(1, state.playerKingdom.settlements.size)
        val settlement = state.playerKingdom.settlements.first()
        assertTrue("Founded settlement must use square border", settlement.baseTerritory.isSquare)
        val stlCenter = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.SETTLEMENT_CENTER }
        assertEquals(stlCenter.id, settlement.centerBuildingId)
        assertTrue(state.playerKingdom.containsPoint(stlCenter.centerX, stlCenter.centerY))

        // Complete the settlement center immediately & verify settlements do NOT receive absolute PEACE protection
        state = state.copy(
            buildings = state.buildings.map {
                if (it.id == stlCenter.id) it.copy(buildProgress = 1f, isComplete = true) else it
            }
        )
        assertFalse("Remote settlement building must NOT receive absolute kingdom protection during PEACE", wm.peaceWarManager.isBuildingProtected(state, stlCenter))

        // 3. Settlement Center contributes to total storage capacity
        val storageCap = wm.resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        assertTrue(
            "Settlement Center must contribute to total storage capacity",
            storageCap > GameConfig.BASE_TC_STORAGE_CAPACITY
        )

        // 4. Place MARKET inside main kingdom and verify passive gold income tick
        val home = state.playerKingdom.territory
        val mktPos = (-6..6).flatMap { dy -> (-6..6).map { dx -> (home.centerX.toInt() + dx) to (home.centerY.toInt() + dy) } }
            .first { (tx, ty) ->
                wm.territoryManager.canPlaceBuilding(state, wm.chunkManager, Faction.PLAYER, BuildingType.MARKET, tx, ty)
            }
        state = wm.placePlayerBuilding(state, BuildingType.MARKET, mktPos.first, mktPos.second)
        val mkt = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.MARKET }
        state = state.copy(
            buildings = state.buildings.map { if (it.id == mkt.id) it.copy(buildProgress = 1f, isComplete = true) else it },
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(gold = 500)
            )
        )
        val goldBeforeMarket = state.playerKingdom.resources.gold
        state = wm.buildingManager.updateBuildings(state, GameConfig.MARKET_GOLD_TICK_SEC + 0.5f, wm.chunkManager)
        assertEquals(goldBeforeMarket + GameConfig.MARKET_GOLD_PER_LEVEL, state.playerKingdom.resources.gold)

        // 5. Moshi save/restore preserves expansionZones, settlements, MARKET, and SETTLEMENT_CENTER
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        assertEquals(state.expansionZones.size, restored.expansionZones.size)
        assertEquals(1, restored.playerKingdom.settlements.size)
        assertTrue(restored.playerKingdom.settlements.first().baseTerritory.isSquare)
        assertTrue(restored.buildings.any { it.type == BuildingType.SETTLEMENT_CENTER })
        assertTrue(restored.buildings.any { it.type == BuildingType.MARKET })

        // 6. Destroying SETTLEMENT_CENTER without nearby conqueror releases the settlement WITHOUT defeating the main kingdom
        val afterCenterKilled = wm.combatManager.updateCombat(
            state.copy(
                buildings = state.buildings.map { if (it.id == stlCenter.id) it.copy(hp = 0f) else it }
            ),
            0.1f
        )
        assertFalse("Losing a Settlement Center must NOT defeat the main kingdom", afterCenterKilled.playerKingdom.defeated)
        assertEquals(com.example.game.model.MatchOutcome.ONGOING, afterCenterKilled.outcome)
        assertTrue(afterCenterKilled.playerKingdom.settlements.isEmpty())
    }

    @Test
    fun fundamentalKingdomProtectionExposureAndSettlementRules() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 4242L)
        val pHome = state.playerKingdom.territory
        val eHome = state.enemyKingdom.territory
        val pTC = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        val eTC = state.buildings.first { it.faction == Faction.ENEMY && it.type == BuildingType.TOWN_CENTER }
        val pWorker = state.units.first { it.faction == Faction.PLAYER && it.type == UnitType.WORKER }

        // 1. Default PEACE protects main kingdom buildings and workers
        assertEquals(PeaceWarState.PEACE, state.playerKingdom.peaceWarState)
        assertEquals(PeaceWarState.PEACE, state.enemyKingdom.peaceWarState)
        assertTrue(wm.peaceWarManager.isBuildingProtected(state, pTC))
        assertTrue(wm.peaceWarManager.isBuildingProtected(state, eTC))
        assertTrue(wm.peaceWarManager.isUnitProtected(state, pWorker))

        // 2. Attacking a protected enemy main kingdom building is refused & does NOT invade
        val pInf = UnitEntity(
            id = "p_inf_test",
            faction = Faction.PLAYER,
            type = UnitType.INFANTRY,
            x = eHome.centerX - eHome.radius - 0.3f,
            y = eHome.centerY,
            hp = 135f,
            maxHp = 135f
        )
        state = state.copy(units = state.units + pInf)
        val refusedAttack = wm.unitManager.issueAttackOrder(state, setOf(pInf.id), eTC.id, eTC.centerX, eTC.centerY)
        assertEquals(UnitActivity.IDLE, refusedAttack.units.first { it.id == pInf.id }.activity)
        assertTrue("Refusal message should mention peace protection", refusedAttack.statusMessageAr.contains("محمية"))

        // Move order into protected enemy main kingdom clamps outside border AND ground step cannot cross in
        val clampedMove = wm.unitManager.issueMoveOrder(state, setOf(pInf.id), eHome.centerX, eHome.centerY)
        val mUnit = clampedMove.units.first { it.id == pInf.id }
        assertFalse(
            "Target inside protected enemy main kingdom must be clamped outside",
            wm.territoryManager.isInsideMainKingdom(clampedMove, Faction.ENEMY, mUnit.targetX!!, mUnit.targetY!!)
        )
        // Moving outside own territory automatically exposes ONLY the offending kingdom (player) to WAR
        assertEquals(PeaceWarState.WAR, clampedMove.playerKingdom.peaceWarState)
        assertEquals("Peaceful enemy main kingdom must remain protected", PeaceWarState.PEACE, clampedMove.enemyKingdom.peaceWarState)

        // Direct step enforcement: place enemy unit just outside protected player main kingdom aiming inward
        val invaderOutside = UnitEntity(
            id = "e_invader",
            faction = Faction.ENEMY,
            type = UnitType.INFANTRY,
            x = pHome.centerX + pHome.radius + 0.15f,
            y = pHome.centerY,
            hp = 135f,
            maxHp = 135f,
            activity = UnitActivity.MOVING,
            targetX = pHome.centerX,
            targetY = pHome.centerY
        )
        val blockedStepState = wm.unitManager.updateUnits(
            state.copy(
                playerKingdom = state.playerKingdom.copy(peaceWarState = PeaceWarState.PEACE),
                units = state.units + invaderOutside
            ),
            wm.chunkManager,
            0.25f
        )
        val invaderAfter = blockedStepState.units.first { it.id == invaderOutside.id }
        assertFalse(
            "Enemy army must NOT step inside a PEACE-protected player main kingdom",
            wm.territoryManager.isInsideMainKingdom(blockedStepState, Faction.PLAYER, invaderAfter.x, invaderAfter.y)
        )

        // 3. Settlements do NOT receive absolute protection during PEACE and can be attacked/damaged
        val zone = state.expansionZones.first()
        val baseStlState = state.copy(
            playerKingdom = state.playerKingdom.copy(resources = state.playerKingdom.resources.copy(gold = 10000, wood = 2000, stone = 2000))
        )
        val stlSpot = (-3..3).flatMap { dy -> (-3..3).map { dx -> (zone.centerX.toInt() - 1 + dx) to (zone.centerY.toInt() - 1 + dy) } }
            .first { (px, py) ->
                wm.territoryManager.canPlaceBuilding(baseStlState, wm.chunkManager, Faction.PLAYER, BuildingType.SETTLEMENT_CENTER, px, py)
            }
        var stlState = wm.placePlayerBuilding(
            baseStlState,
            BuildingType.SETTLEMENT_CENTER,
            stlSpot.first,
            stlSpot.second
        )
        val sCenter = stlState.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.SETTLEMENT_CENTER }
            .copy(hp = 500f, maxHp = 500f, buildProgress = 1f, isComplete = true)
        stlState = stlState.copy(buildings = stlState.buildings.map { if (it.id == sCenter.id) sCenter else it })
        val eRaider = UnitEntity(
            id = "e_raider",
            faction = Faction.ENEMY,
            type = UnitType.INFANTRY,
            x = sCenter.centerX + 0.5f,
            y = sCenter.centerY + 0.5f,
            hp = 135f,
            maxHp = 135f,
            activity = UnitActivity.ATTACKING,
            targetEntityId = sCenter.id,
            targetX = sCenter.centerX,
            targetY = sCenter.centerY
        )
        stlState = stlState.copy(
            playerKingdom = stlState.playerKingdom.copy(peaceWarState = PeaceWarState.PEACE),
            buildings = stlState.buildings + sCenter,
            units = stlState.units + eRaider
        )
        assertFalse("Settlement Center must NOT be protected during PEACE", wm.peaceWarManager.isBuildingProtected(stlState, sCenter))
        assertTrue("Main Town Center stays protected during PEACE", wm.peaceWarManager.isBuildingProtected(stlState, pTC))
        val afterRaid = wm.combatManager.updateCombat(stlState, 0.5f)
        val damagedCenter = afterRaid.buildings.first { it.id == sCenter.id }
        assertTrue("Enemy raider must be able to damage unprotected settlement during PEACE", damagedCenter.hp < sCenter.hp)

        // 4. Roc deployment outside enemy AI territory exposes ONLY the AI main kingdom
        val eNest = com.example.game.model.Building(
            id = "e_nest_test",
            faction = Faction.ENEMY,
            type = BuildingType.ROC_NEST,
            tileX = eHome.centerX.toInt() + 2,
            tileY = eHome.centerY.toInt(),
            sizeTiles = 2,
            hp = 400f,
            maxHp = 400f,
            buildProgress = 1f,
            isComplete = true
        )
        val eArmy = UnitEntity("e_army_1", Faction.ENEMY, UnitType.INFANTRY, eHome.centerX, eHome.centerY, 135f, 135f)
        var depState = state.copy(
            playerKingdom = state.playerKingdom.copy(peaceWarState = PeaceWarState.PEACE),
            enemyKingdom = state.enemyKingdom.copy(peaceWarState = PeaceWarState.PEACE),
            buildings = state.buildings + eNest,
            units = state.units + eArmy
        )
        depState = wm.deploymentManager.loadMilitaryUnitsIntoRoc(depState, Faction.ENEMY)
        depState = wm.deploymentManager.startWaveDeployment(depState, Faction.ENEMY, pHome.centerX, pHome.centerY)
        assertEquals("Enemy deploying outside its territory must enter WAR", PeaceWarState.WAR, depState.enemyKingdom.peaceWarState)
        assertEquals("Defending player main kingdom remains PEACE-protected", PeaceWarState.PEACE, depState.playerKingdom.peaceWarState)
        val depTarget = depState.enemyRoc.activeDeployment!!
        assertFalse(
            "Enemy Roc drop must be clamped outside protected player main kingdom",
            wm.territoryManager.isInsideMainKingdom(depState, Faction.PLAYER, depTarget.targetX!!, depTarget.targetY!!)
        )

        // 5. RETURNING_TO_PEACE anti-exploit: blocked while troops outside, active projectiles, or cooldown running;
        //    combat during RETURNING_TO_PEACE reverts back to WAR and resets lastCombatTime
        val pSoldierOutside = UnitEntity("p_out", Faction.PLAYER, UnitType.INFANTRY, pHome.centerX + pHome.radius + 5f, pHome.centerY, 135f, 135f)
        var expState = state.copy(
            elapsedTime = 100f,
            playerKingdom = state.playerKingdom.copy(peaceWarState = PeaceWarState.WAR, warStartedAt = 10f, lastCombatTime = 95f),
            units = state.units + pSoldierOutside
        )
        expState = wm.peaceWarManager.requestReturnToPeace(expState, Faction.PLAYER)
        assertEquals(PeaceWarState.RETURNING_TO_PEACE, expState.playerKingdom.peaceWarState)

        // Active combat reverts RETURNING_TO_PEACE -> WAR
        val combatDuringReturn = wm.peaceWarManager.recordCombat(expState.copy(elapsedTime = 120f), Faction.PLAYER)
        assertEquals(PeaceWarState.WAR, combatDuringReturn.playerKingdom.peaceWarState)
        assertEquals(120f, combatDuringReturn.playerKingdom.lastCombatTime, 0.01f)

        // With all troops returned (remove both pSoldierOutside and earlier pInf) but cooldown still active -> cannot restore yet
        var cooldownState = combatDuringReturn.copy(
            elapsedTime = 122f,
            units = combatDuringReturn.units.filterNot { it.id == pSoldierOutside.id || it.id == pInf.id }
        )
        cooldownState = wm.peaceWarManager.requestReturnToPeace(cooldownState, Faction.PLAYER)
        cooldownState = wm.peaceWarManager.updateStates(cooldownState)
        assertEquals(PeaceWarState.RETURNING_TO_PEACE, cooldownState.playerKingdom.peaceWarState)

        // With troops returned, cooldown expired, BUT in-flight projectile still active -> cannot restore yet
        val projState = cooldownState.copy(
            elapsedTime = 120f + GameConfig.PEACE_COMBAT_COOLDOWN_SEC + 5f,
            projectiles = listOf(com.example.game.model.Projectile(id = "p_live", faction = Faction.PLAYER, fromX = 10f, fromY = 10f, toX = 12f, toY = 12f, speed = 2f, targetId = "t1", damage = 10f))
        )
        assertEquals(PeaceWarState.RETURNING_TO_PEACE, wm.peaceWarManager.updateStates(projState).playerKingdom.peaceWarState)

        // Once troops returned, NO combat/projectiles, and cooldown expired -> PEACE restored!
        val clearState = wm.peaceWarManager.updateStates(projState.copy(projectiles = emptyList()))
        assertEquals(PeaceWarState.PEACE, clearState.playerKingdom.peaceWarState)

        // 6. Moshi save/restore preserves war/peace/exposure cleanly
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(depState)))!!
        assertEquals(PeaceWarState.WAR, restored.enemyKingdom.peaceWarState)
        assertEquals(PeaceWarState.PEACE, restored.playerKingdom.peaceWarState)
    }

    @Test
    fun settlementsFortificationsWallsGatesAndGarrisonDefense() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 7777L)
        val pHome = state.playerKingdom.territory
        val eHome = state.enemyKingdom.territory

        // Grant gold & materials to establish and fortify a settlement
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(gold = 10000, wood = 2000, stone = 2000, iron = 1000)
            )
        )
        val zone = state.expansionZones.first()
        state = wm.placePlayerBuilding(state, BuildingType.SETTLEMENT_CENTER, zone.centerX.toInt() - 1, zone.centerY.toInt() - 1)
        val stl = state.playerKingdom.settlements.first()

        // 1. Find valid spots inside settlement and build WALL, GATE, and TOWER
        fun findSpot(type: BuildingType): Pair<Int, Int> {
            val cx = stl.baseTerritory.centerX.toInt()
            val cy = stl.baseTerritory.centerY.toInt()
            return (-4..4).flatMap { dy -> (-4..4).map { dx -> (cx + dx) to (cy + dy) } }
                .first { (tx, ty) ->
                    wm.territoryManager.canPlaceBuilding(state, wm.chunkManager, Faction.PLAYER, type, tx, ty)
                }
        }
        val wallPos = findSpot(BuildingType.WALL)
        state = wm.placePlayerBuilding(state, BuildingType.WALL, wallPos.first, wallPos.second)
        val wallId = state.buildings.last().id

        val gatePos = findSpot(BuildingType.GATE)
        state = wm.placePlayerBuilding(state, BuildingType.GATE, gatePos.first, gatePos.second)
        val gateId = state.buildings.last().id

        val towerPos = findSpot(BuildingType.TOWER)
        state = wm.placePlayerBuilding(state, BuildingType.TOWER, towerPos.first, towerPos.second)
        val towerId = state.buildings.last().id

        // Complete all three fortifications
        state = state.copy(
            buildings = state.buildings.map {
                if (it.id in setOf(wallId, gateId, towerId)) it.copy(buildProgress = 1f, isComplete = true) else it
            }
        )
        val wall = state.buildings.first { it.id == wallId }
        val gate = state.buildings.first { it.id == gateId }
        val tower = state.buildings.first { it.id == towerId }
        assertEquals(BuildingType.WALL, wall.type)
        assertEquals(BuildingType.GATE, gate.type)
        assertEquals(BuildingType.TOWER, tower.type)
        assertFalse("Settlement fortifications must remain raidable during PEACE", wm.peaceWarManager.isBuildingProtected(state, wall))
        assertFalse("Settlement tower must remain raidable during PEACE", wm.peaceWarManager.isBuildingProtected(state, tower))

        // 2. WALL blocks BOTH friendly and enemy ground units; GATE blocks ENEMY but lets FRIENDLY pass freely
        assertTrue(wm.unitManager.isBlockedByFortification(state, Faction.PLAYER, wall.centerX, wall.centerY))
        assertTrue(wm.unitManager.isBlockedByFortification(state, Faction.ENEMY, wall.centerX, wall.centerY))
        assertFalse("Friendly troops must pass through own GATE", wm.unitManager.isBlockedByFortification(state, Faction.PLAYER, gate.centerX, gate.centerY))
        assertTrue("Enemy troops must be blocked by player GATE", wm.unitManager.isBlockedByFortification(state, Faction.ENEMY, gate.centerX, gate.centerY))

        // 3. Garrisoning soldiers INSIDE own settlement does NOT break main kingdom PEACE protection!
        val garrison = UnitEntity(
            id = "p_garrison",
            faction = Faction.PLAYER,
            type = UnitType.INFANTRY,
            x = stl.baseTerritory.centerX,
            y = stl.baseTerritory.centerY,
            hp = 135f,
            maxHp = 135f
        )
        state = state.copy(units = state.units + garrison)
        state = wm.unitManager.issueGuardLocationOrder(state, setOf(garrison.id), stl.baseTerritory.centerX, stl.baseTerritory.centerY)
        assertEquals("Garrisoned soldier inside own settlement must count as 0 outside", 0, wm.peaceWarManager.countDeployedUnitsOutside(state, Faction.PLAYER))
        state = wm.peaceWarManager.updateStates(state)
        assertEquals("Main kingdom must remain PEACE-protected with troops garrisoned in settlement", PeaceWarState.PEACE, state.playerKingdom.peaceWarState)

        // 4. Sending a single military unit outside kingdom (for BOTH player and AI) automatically triggers WAR for ONLY that kingdom
        val eScoutMil = UnitEntity(
            id = "e_single_out",
            faction = Faction.ENEMY,
            type = UnitType.INFANTRY,
            x = eHome.centerX + eHome.radius + 2f,
            y = eHome.centerY,
            hp = 135f,
            maxHp = 135f
        )
        val afterEnemyOut = wm.peaceWarManager.updateStates(state.copy(units = state.units + eScoutMil))
        assertEquals("AI kingdom must switch to WAR when a single military unit exits", PeaceWarState.WAR, afterEnemyOut.enemyKingdom.peaceWarState)
        assertEquals("Player main kingdom must stay PEACE-protected", PeaceWarState.PEACE, afterEnemyOut.playerKingdom.peaceWarState)

        // 5. Scouting around protected kingdom borders works without crossing inside
        val safeScoutPoint = wm.territoryManager.findSafePointOutsideProtectedKingdom(state, Faction.ENEMY, pHome.centerX, pHome.centerY)
        assertFalse(wm.territoryManager.isInsideMainKingdom(state, Faction.PLAYER, safeScoutPoint.first, safeScoutPoint.second))

        // 6. Combat resuming during RETURNING_TO_PEACE switches kingdom back to WAR
        val returning = state.copy(
            elapsedTime = 50f,
            playerKingdom = state.playerKingdom.copy(peaceWarState = PeaceWarState.RETURNING_TO_PEACE, peaceReturnRequested = true, warStartedAt = 10f)
        )
        val reverted = wm.peaceWarManager.recordCombat(returning, Faction.PLAYER)
        assertEquals(PeaceWarState.WAR, reverted.playerKingdom.peaceWarState)

        // 7. Moshi save/restore preserves WALL and GATE fortifications cleanly
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        assertTrue(restored.buildings.any { it.type == BuildingType.WALL })
        assertTrue(restored.buildings.any { it.type == BuildingType.GATE })
        assertTrue(restored.buildings.any { it.type == BuildingType.TOWER })
    }

    @Test
    fun multipleSettlementsConquestLootAndAiExpansion() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 8888L)

        // 1. Multiple distinct enemy kingdoms distributed across the world with square-bordered fortified settlements
        assertEquals(3, state.enemyKingdomProfiles.size)
        val distinctColors = state.enemyKingdomProfiles.map { it.colorHex }.toSet()
        assertEquals("Each enemy kingdom must have a visibly distinct color", 3, distinctColors.size)
        assertTrue("Expected at least 6 initial enemy settlements", state.enemyKingdom.settlements.size >= 6)
        assertTrue(
            "All enemy settlements must have square territorial borders",
            state.enemyKingdom.settlements.all { it.baseTerritory.isSquare }
        )

        // Verify every enemy settlement has town center, houses, storage, farm, barracks, walls, gate, towers, workers, and soldiers
        state.enemyKingdom.settlements.forEach { stl ->
            val localBlds = state.buildings.filter { it.faction == Faction.ENEMY && stl.containsPoint(it.centerX, it.centerY) }
            assertTrue("${stl.nameAr} missing SETTLEMENT_CENTER", localBlds.any { it.type == BuildingType.SETTLEMENT_CENTER })
            assertTrue("${stl.nameAr} missing HOUSE", localBlds.any { it.type == BuildingType.HOUSE })
            assertTrue("${stl.nameAr} missing STORAGE", localBlds.any { it.type == BuildingType.STORAGE })
            assertTrue("${stl.nameAr} missing FARM", localBlds.any { it.type == BuildingType.FARM })
            assertTrue("${stl.nameAr} missing BARRACKS", localBlds.any { it.type == BuildingType.BARRACKS })
            assertTrue("${stl.nameAr} missing TOWER", localBlds.any { it.type == BuildingType.TOWER })
            assertTrue("${stl.nameAr} missing WALL", localBlds.any { it.type == BuildingType.WALL })
            assertTrue("${stl.nameAr} missing GATE", localBlds.any { it.type == BuildingType.GATE })
            val localUnits = state.units.filter { it.effectiveKingdomId == stl.effectiveKingdomId && stl.containsPoint(it.x, it.y) }
            assertTrue("${stl.nameAr} missing workers", localUnits.any { it.type == UnitType.WORKER })
            assertTrue("${stl.nameAr} missing soldiers", localUnits.any { it.type.isMilitary })
        }

        // 2. Rival enemy kingdoms are mutually hostile (enemy-vs-enemy combat and gate blocking)
        val amberStl = state.enemyKingdom.settlements.first { it.ownerKingdomId == "kingdom_amber" }
        val violetStl = state.enemyKingdom.settlements.first { it.ownerKingdomId == "kingdom_violet" }
        assertTrue(
            "Rival enemy kingdoms must be hostile to each other",
            com.example.game.model.areHostile(Faction.ENEMY, "kingdom_amber", Faction.ENEMY, "kingdom_violet")
        )
        assertFalse(
            "Units from the same enemy kingdom are allied",
            com.example.game.model.areHostile(Faction.ENEMY, "kingdom_amber", Faction.ENEMY, "kingdom_amber")
        )
        val violetGate = state.buildings.first {
            it.ownerKingdomId == "kingdom_violet" && it.type == BuildingType.GATE && violetStl.containsPoint(it.centerX, it.centerY)
        }
        assertTrue(
            "Rival enemy unit must be blocked by another enemy kingdom's gate",
            wm.unitManager.isBlockedByFortification(state, Faction.ENEMY, violetGate.centerX, violetGate.centerY, ownerKingdomId = "kingdom_amber")
        )

        // 3. Eagle/Roc CANNOT conquer an enemy settlement even hovering over destroyed center with no ground troops
        val amberCenter = state.buildings.first { it.id == amberStl.centerBuildingId }
        val eagleHoverState = state.copy(
            playerRoc = state.playerRoc.copy(x = amberStl.baseTerritory.centerX, y = amberStl.baseTerritory.centerY),
            units = state.units.filterNot { it.faction == Faction.PLAYER && it.type.isMilitary },
            buildings = state.buildings.map { if (it.id == amberCenter.id) it.copy(hp = 0f) else it }
        )
        val afterEagleOnly = wm.combatManager.updateCombat(eagleHoverState, 0.1f)
        assertTrue(
            "Player must NOT conquer a settlement with only the Eagle/Roc",
            afterEagleOnly.playerKingdom.settlements.none { it.id == amberStl.id }
        )

        // 4. Neutral Protection + Ground Army Conquest:
        // Amber starts NEUTRAL to player, so attacking it without declaring war MUST be blocked by Laws of War.
        val amberStorage = state.buildings.first {
            it.ownerKingdomId == "kingdom_amber" && it.type == BuildingType.STORAGE && amberStl.containsPoint(it.centerX, it.centerY)
        }
        assertTrue(
            "Neutral kingdom settlement must be protected before declaring war",
            wm.peaceWarManager.isBuildingProtectedByDiplomacy(state, Faction.PLAYER, com.example.game.model.PLAYER_KINGDOM_ID, amberStorage)
        )
        val warState = wm.declareWarAgainstKingdom(state, "kingdom_amber")
        assertFalse(
            "Once war is declared, enemy settlement is no longer protected by diplomacy",
            wm.peaceWarManager.isBuildingProtectedByDiplomacy(warState, Faction.PLAYER, com.example.game.model.PLAYER_KINGDOM_ID, amberStorage)
        )

        val conqueror = UnitEntity(
            id = "p_conqueror",
            faction = Faction.PLAYER,
            ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            type = UnitType.INFANTRY,
            x = amberStl.baseTerritory.centerX + 2f,
            y = amberStl.baseTerritory.centerY,
            hp = 135f,
            maxHp = 135f
        )
        val playerResBefore = warState.playerKingdom.resources
        val afterConquest = wm.combatManager.updateCombat(
            warState.copy(
                units = warState.units + conqueror,
                buildings = warState.buildings.map { if (it.id == amberCenter.id) it.copy(hp = 0f) else it }
            ),
            0.1f
        )

        // Settlement and surviving buildings/warehouses transfer to PLAYER
        assertTrue("Enemy should lose conquered settlement", afterConquest.enemyKingdom.settlements.none { it.id == amberStl.id })
        val playerStl = afterConquest.playerKingdom.settlements.first { it.id == amberStl.id }
        assertEquals("kingdom_amber", playerStl.originalKingdomId)
        assertEquals(com.example.game.model.PLAYER_KINGDOM_ID, playerStl.ownerKingdomId)
        val capturedStorage = afterConquest.buildings.first { it.id == amberStorage.id }
        assertEquals("Surviving warehouse inside settlement must transfer to player", Faction.PLAYER, capturedStorage.faction)
        val capturedCenter = afterConquest.buildings.first {
            it.faction == Faction.PLAYER && it.type == BuildingType.SETTLEMENT_CENTER && amberStl.containsPoint(it.centerX, it.centerY)
        }
        assertEquals(capturedCenter.maxHp * 0.45f, capturedCenter.hp, 1.0f)

        // Stored resources + conquest loot awarded to player
        assertTrue(afterConquest.playerKingdom.resources.gold >= playerResBefore.gold + GameConfig.SETTLEMENT_CONQUEST_LOOT_GOLD)
        assertTrue(afterConquest.playerKingdom.resources.wood >= playerResBefore.wood + GameConfig.SETTLEMENT_CONQUEST_LOOT_WOOD)

        // Losing enemy kingdom triggers counterattack posture
        assertTrue(
            "Enemy kingdom must flag counterattack after losing a settlement",
            afterConquest.enemyKingdomProfiles.first { it.id == "kingdom_amber" }.isCounterAttacking
        )

        // 5. Reclaim: Original enemy kingdom retakes its previously lost settlement with surviving ground units
        val reclaimer = UnitEntity(
            id = "amber_reclaimer",
            faction = Faction.ENEMY,
            ownerKingdomId = "kingdom_amber",
            type = UnitType.INFANTRY,
            x = amberStl.baseTerritory.centerX + 1.5f,
            y = amberStl.baseTerritory.centerY,
            hp = 135f,
            maxHp = 135f
        )
        val afterReclaim = wm.combatManager.updateCombat(
            afterConquest.copy(
                units = afterConquest.units.filterNot { it.id == conqueror.id } + reclaimer,
                buildings = afterConquest.buildings.map { if (it.id == capturedCenter.id) it.copy(hp = 0f) else it }
            ),
            0.1f
        )
        assertTrue("Player should lose reclaimed settlement", afterReclaim.playerKingdom.settlements.none { it.id == amberStl.id })
        val reclaimedStl = afterReclaim.enemyKingdom.settlements.first { it.id == amberStl.id }
        assertEquals("kingdom_amber", reclaimedStl.ownerKingdomId)

        // 6. AI expands dynamically by founding a new settlement on an open zone (no land purchase)
        val expandReady = afterReclaim.copy(
            elapsedTime = 45f,
            enemyKingdom = afterReclaim.enemyKingdom.copy(
                resources = afterReclaim.enemyKingdom.resources.copy(gold = 2000, wood = 1500, stone = 1500, iron = 500, food = 1000)
            )
        )
        val afterAi = wm.aiManager.updateAI(expandReady, wm.chunkManager, 10f)
        assertTrue(
            "Enemy AI should found new square settlement on open expansion zone",
            afterAi.enemyKingdom.settlements.size >= afterReclaim.enemyKingdom.settlements.size
        )

        // 7. Moshi save/restore preserves enemyKingdomProfiles, expansionZones, square borders, and soundEnabled
        assertTrue(afterConquest.settings.soundEnabled)
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val muted = afterConquest.copy(settings = afterConquest.settings.copy(soundEnabled = false))
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(muted)))!!
        assertFalse(restored.settings.soundEnabled)
        assertEquals(3, restored.enemyKingdomProfiles.size)
        assertEquals(state.expansionZones.size, restored.expansionZones.size)
        assertEquals(1, restored.playerKingdom.settlements.size)
        assertTrue(restored.playerKingdom.settlements.first().baseTerritory.isSquare)
        assertEquals("kingdom_amber", restored.playerKingdom.settlements.first().originalKingdomId)
    }

    @Test
    fun strategicWarfareDiplomacyPhasesAndEarlyWarnings() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 7777L)

        // 1. Default diplomacy: Crimson=WAR, Amber & Violet=NEUTRAL
        assertEquals(
            com.example.game.model.DiplomaticStance.WAR,
            wm.diplomacyManager.getStance(state, com.example.game.model.PLAYER_KINGDOM_ID, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        )
        assertEquals(
            com.example.game.model.DiplomaticStance.NEUTRAL,
            wm.diplomacyManager.getStance(state, com.example.game.model.PLAYER_KINGDOM_ID, "kingdom_amber")
        )
        assertEquals(
            com.example.game.model.DiplomaticStance.NEUTRAL,
            wm.diplomacyManager.getStance(state, com.example.game.model.PLAYER_KINGDOM_ID, "kingdom_violet")
        )

        // 2. Neutral & allied protection + gate passage for allies
        val violetStl = state.enemyKingdom.settlements.first { it.ownerKingdomId == "kingdom_violet" }
        val violetGate = state.buildings.first {
            it.ownerKingdomId == "kingdom_violet" && it.type == BuildingType.GATE && violetStl.containsPoint(it.centerX, it.centerY)
        }
        val pSoldiers = UnitEntity("p_test_mil", Faction.PLAYER, UnitType.INFANTRY, violetGate.centerX, violetGate.centerY, 135f, 135f, ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID)
        state = state.copy(units = state.units + pSoldiers)
        val blockedAttack = wm.unitManager.issueAttackOrder(state, setOf(pSoldiers.id), violetGate.id, violetGate.centerX, violetGate.centerY)
        assertTrue(
            "Player attack on neutral kingdom gate must be blocked",
            blockedAttack.statusMessageAr.contains("محايدة") || blockedAttack.statusMessageAr.contains("حليفة")
        )

        // Form temporary alliance with Violet against Crimson
        state = wm.formAllianceWithKingdom(state, "kingdom_violet", com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        assertTrue(wm.diplomacyManager.areAllied(state, com.example.game.model.PLAYER_KINGDOM_ID, "kingdom_violet"))
        assertFalse(
            "Allied player units must be allowed to pass through ally's gate",
            wm.unitManager.isBlockedByFortification(state, Faction.PLAYER, violetGate.centerX, violetGate.centerY, com.example.game.model.PLAYER_KINGDOM_ID)
        )

        // Expire temporary alliance
        val expiredAlliance = wm.diplomacyManager.updateRelations(
            state.copy(elapsedTime = state.elapsedTime + GameConfig.ALLIANCE_DURATION_SEC + 5f)
        )
        assertEquals(
            com.example.game.model.DiplomaticStance.NEUTRAL,
            wm.diplomacyManager.getStance(expiredAlliance, com.example.game.model.PLAYER_KINGDOM_ID, "kingdom_violet")
        )

        // 3. Ceasefire protects player against Crimson until expiry
        var cfState = wm.establishCeasefireWithKingdom(state, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        assertFalse(
            wm.diplomacyManager.areHostile(cfState, Faction.PLAYER, com.example.game.model.PLAYER_KINGDOM_ID, Faction.ENEMY, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        )
        cfState = wm.diplomacyManager.updateRelations(
            cfState.copy(elapsedTime = cfState.elapsedTime + GameConfig.CEASEFIRE_DURATION_SEC + 2f)
        )
        assertEquals(
            com.example.game.model.DiplomaticStance.NEUTRAL,
            wm.diplomacyManager.getStance(cfState, com.example.game.model.PLAYER_KINGDOM_ID, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        )

        // 4. 7-Phase Strategic War State Machine for kingdom_crimson (with defensive reserve kept home!)
        val crimsonStl = state.enemyKingdom.settlements.first { it.ownerKingdomId == com.example.game.model.MAIN_ENEMY_KINGDOM_ID }
        val cx = crimsonStl.baseTerritory.centerX
        val cy = crimsonStl.baseTerritory.centerY
        val extraCrimsonArmy = (1..6).map { idx ->
            UnitEntity("c_extra_$idx", Faction.ENEMY, UnitType.INFANTRY, cx + idx * 0.4f, cy, 135f, 135f, ownerKingdomId = com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        }
        var aiSt = state.copy(
            elapsedTime = 10f,
            units = state.units + extraCrimsonArmy,
            enemyKingdom = state.enemyKingdom.copy(
                resources = state.enemyKingdom.resources.copy(food = 600, wood = 600, stone = 400, gold = 400)
            )
        )
        // PEACE -> MILITARY_PREPARATION
        aiSt = wm.aiManager.advanceWarPhase(aiSt, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        assertEquals(com.example.game.model.WarPhase.MILITARY_PREPARATION, aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)

        // MILITARY_PREPARATION -> MOBILIZATION (must keep >= 30% defensive reserve!)
        aiSt = wm.aiManager.advanceWarPhase(aiSt, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        val mobProfile = aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!
        assertEquals(com.example.game.model.WarPhase.MOBILIZATION, mobProfile.warPhase)
        val totalCrimsonMil = aiSt.units.count { it.effectiveKingdomId == com.example.game.model.MAIN_ENEMY_KINGDOM_ID && it.type.isMilitary }
        assertTrue("AI must keep at least 30% defensive reserve", mobProfile.reserveCount >= 2)
        assertTrue("Offensive wave must be strictly smaller than total army", mobProfile.activeAttackerIds.size < totalCrimsonMil)

        // 5. Realistic Fog-of-War Intelligence: hidden mobilization MUST NOT emit alerts!
        wm.chunkManager.updateActiveWindow(cx, cy, 1)
        val hiddenFog = aiSt.copy(
            playerRoc = aiSt.playerRoc.copy(x = 5f, y = 5f),
            units = aiSt.units.filterNot { it.faction == Faction.PLAYER && it.id == pSoldiers.id }
        )
        wm.fogOfWarManager.updateFog(hiddenFog, wm.chunkManager)
        val intelBeforeReveal = wm.warIntelligenceManager.updateIntelligence(hiddenFog, wm.chunkManager)
        assertTrue(
            "Hidden enemy mobilization under fog of war must NOT leak alerts",
            intelBeforeReveal.warAlerts.none { it.type == com.example.game.model.WarAlertType.MOBILIZING_FORCES }
        )

        // Move player's Eagle/Roc directly over Crimson's mobilized army -> reveals fog & emits MOBILIZING_FORCES alert!
        val revealedByEagle = hiddenFog.copy(
            playerRoc = hiddenFog.playerRoc.copy(x = cx, y = cy)
        )
        wm.fogOfWarManager.updateFog(revealedByEagle, wm.chunkManager)
        val intelAfterReveal = wm.warIntelligenceManager.updateIntelligence(revealedByEagle, wm.chunkManager)
        assertTrue(
            "Revealing enemy mobilization with Eagle must emit MOBILIZING_FORCES alert",
            intelAfterReveal.warAlerts.any { it.type == com.example.game.model.WarAlertType.MOBILIZING_FORCES }
        )
        // Alert deduplication: running again immediately must NOT duplicate the alert
        val intelRepeat = wm.warIntelligenceManager.updateIntelligence(intelAfterReveal, wm.chunkManager)
        assertEquals(intelAfterReveal.warAlerts.size, intelRepeat.warAlerts.size)

        // MOBILIZATION -> ADVANCE (after staging timeout)
        aiSt = wm.aiManager.advanceWarPhase(
            aiSt.copy(elapsedTime = aiSt.elapsedTime + GameConfig.MOBILIZATION_TIMEOUT_SEC + 1f),
            com.example.game.model.MAIN_ENEMY_KINGDOM_ID
        )
        assertEquals(com.example.game.model.WarPhase.ADVANCE, aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)

        // ADVANCE -> ATTACK (when wave nears target)
        val tgtStl = aiSt.enemyKingdom.settlements.first { it.id == aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.targetSettlementId }
        aiSt = aiSt.copy(
            units = aiSt.units.map { u ->
                if (u.id in aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.activeAttackerIds) {
                    u.copy(x = tgtStl.baseTerritory.centerX + 3f, y = tgtStl.baseTerritory.centerY)
                } else u
            }
        )
        aiSt = wm.aiManager.advanceWarPhase(aiSt, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        assertEquals(com.example.game.model.WarPhase.ATTACK, aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)

        // ATTACK -> RETREAT (high casualties leave only 1 surviving attacker)
        val firstAttackerId = aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.activeAttackerIds.first()
        val dropIds = aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.activeAttackerIds.drop(1).toSet()
        aiSt = aiSt.copy(units = aiSt.units.filterNot { it.id in dropIds })
        aiSt = wm.aiManager.advanceWarPhase(aiSt, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        assertEquals(com.example.game.model.WarPhase.RETREAT, aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)
        assertEquals(UnitActivity.RETREATING, aiSt.units.first { it.id == firstAttackerId }.activity)

        // RETREAT -> RECOVERY -> PEACE
        aiSt = wm.aiManager.advanceWarPhase(
            aiSt.copy(elapsedTime = aiSt.elapsedTime + 30f),
            com.example.game.model.MAIN_ENEMY_KINGDOM_ID
        )
        assertEquals(com.example.game.model.WarPhase.RECOVERY, aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)
        aiSt = wm.aiManager.advanceWarPhase(
            aiSt.copy(elapsedTime = aiSt.elapsedTime + GameConfig.RECOVERY_DURATION_SEC + 2f),
            com.example.game.model.MAIN_ENEMY_KINGDOM_ID
        )
        assertEquals(com.example.game.model.WarPhase.PEACE, aiSt.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)

        // 6. Defensive alerts: DEFENSES_BREACHED, SETTLEMENT_CONQUERED, threatenedSettlementIds
        val pZone = state.expansionZones.first()
        val pStlCenter = com.example.game.model.Building(
            id = "p_stl_c", faction = Faction.PLAYER, ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            type = BuildingType.SETTLEMENT_CENTER, tileX = pZone.centerX.toInt() - 1, tileY = pZone.centerY.toInt() - 1,
            sizeTiles = 3, hp = 0f, maxHp = 900f, buildProgress = 1f, isComplete = true
        )
        val pStlWall = com.example.game.model.Building(
            id = "p_stl_w", faction = Faction.PLAYER, ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            type = BuildingType.WALL, tileX = pZone.centerX.toInt() + 2, tileY = pZone.centerY.toInt(),
            sizeTiles = 1, hp = 0f, maxHp = 500f, buildProgress = 1f, isComplete = true
        )
        val pStl = com.example.game.model.Settlement(
            id = "p_stl_1", nameAr = "مستوطنة الاختبار", faction = Faction.PLAYER,
            ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID, originalKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            centerBuildingId = pStlCenter.id,
            baseTerritory = com.example.game.model.Territory(pZone.centerX, pZone.centerY, GameConfig.SETTLEMENT_SQUARE_HALF_SIZE, isSquare = true)
        )
        val crimsonInvader = UnitEntity(
            "c_inv", Faction.ENEMY, UnitType.INFANTRY, pZone.centerX + 1f, pZone.centerY, 135f, 135f,
            ownerKingdomId = com.example.game.model.MAIN_ENEMY_KINGDOM_ID
        )
        val defenseState = wm.combatManager.updateCombat(
            state.copy(
                playerKingdom = state.playerKingdom.copy(settlements = listOf(pStl)),
                buildings = state.buildings + pStlCenter + pStlWall,
                units = state.units + crimsonInvader
            ),
            0.1f
        )
        assertTrue(defenseState.warAlerts.any { it.type == com.example.game.model.WarAlertType.DEFENSES_BREACHED })
        assertTrue(defenseState.warAlerts.any { it.type == com.example.game.model.WarAlertType.SETTLEMENT_CONQUERED })

        // 7. Moshi save/restore preserves diplomaticRelations, warAlerts, detectedIntel, battleLog, and warPhase
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val saveSrc = intelAfterReveal.copy(
            warAlerts = (intelAfterReveal.warAlerts + defenseState.warAlerts).distinctBy { it.id },
            battleLog = defenseState.battleLog
        )
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(saveSrc)))!!
        assertEquals(saveSrc.diplomaticRelations.size, restored.diplomaticRelations.size)
        assertTrue(restored.warAlerts.isNotEmpty())
        assertTrue(restored.detectedIntel.isNotEmpty())
        assertTrue(restored.battleLog.isNotEmpty())
        assertEquals(
            saveSrc.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase,
            restored.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase
        )
    }

    @Test
    fun farmFreesAssignmentWhenWorkerLeavesAndAcceptsNewWorker() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 8080L)
        val home = state.playerKingdom.territory

        val farm = com.example.game.model.Building(
            id = "farm_reassign_test",
            faction = Faction.PLAYER,
            type = BuildingType.FARM,
            tileX = home.centerX.toInt() + 2,
            tileY = home.centerY.toInt() + 2,
            sizeTiles = 2,
            hp = 180f,
            maxHp = 180f,
            buildProgress = 1f,
            isComplete = true,
            farmState = com.example.game.model.FarmState(stage = CropStage.EMPTY)
        )
        val w1 = UnitEntity("w_farm_1", Faction.PLAYER, UnitType.WORKER, farm.centerX, farm.centerY, 65f, 65f, activity = UnitActivity.IDLE)
        val w2 = UnitEntity("w_farm_2", Faction.PLAYER, UnitType.WORKER, farm.centerX + 1f, farm.centerY, 65f, 65f, activity = UnitActivity.IDLE)
        state = state.copy(buildings = state.buildings + farm, units = listOf(w1, w2))

        // 1. Assign first worker -> farm is reserved for w1
        state = wm.agricultureManager.assignWorkerToFarm(state, w1.id, farm.id)
        assertEquals(w1.id, state.buildings.first { it.id == farm.id }.farmState?.assignedWorkerId)

        // 2. While returning harvest for this same farm, assignment stays intact
        val returningState = state.copy(
            units = state.units.map {
                if (it.id == w1.id) it.copy(activity = UnitActivity.RETURNING_RESOURCE, targetEntityId = farm.id) else it
            }
        )
        val afterReturnTick = wm.agricultureManager.updateFarms(returningState, 0.2f)
        assertEquals(w1.id, afterReturnTick.buildings.first { it.id == farm.id }.farmState?.assignedWorkerId)

        // 3. First worker switches activity away from farming while standing on an EMPTY farm
        //    -> farm is freed and worker cannot plant
        val movedAwayState = state.copy(
            units = state.units.map {
                if (it.id == w1.id) it.copy(activity = UnitActivity.GATHERING, targetEntityId = "some_tree") else it
            }
        )
        state = wm.agricultureManager.updateFarms(movedAwayState, 0.5f)
        val freedEmptyFarm = state.buildings.first { it.id == farm.id }.farmState!!
        assertNull(freedEmptyFarm.assignedWorkerId)
        assertEquals(CropStage.EMPTY, freedEmptyFarm.stage)

        // 4. First worker keeps FARMING activity but targets another farm while standing on a READY_TO_HARVEST farm
        //    -> farm is freed and worker cannot harvest
        val readyFarmState = wm.agricultureManager.assignWorkerToFarm(state, w1.id, farm.id).let { assigned ->
            assigned.copy(
                buildings = assigned.buildings.map { b ->
                    if (b.id == farm.id) b.copy(farmState = b.farmState!!.copy(stage = CropStage.READY_TO_HARVEST, progress = 1f))
                    else b
                },
                units = assigned.units.map { u ->
                    if (u.id == w1.id) u.copy(activity = UnitActivity.FARMING, targetEntityId = "other_farm", carryingAmount = 0)
                    else u
                }
            )
        }
        val afterTargetChange = wm.agricultureManager.updateFarms(readyFarmState, 0.5f)
        val freedReadyFarm = afterTargetChange.buildings.first { it.id == farm.id }.farmState!!
        assertNull(freedReadyFarm.assignedWorkerId)
        assertEquals(CropStage.READY_TO_HARVEST, freedReadyFarm.stage)
        assertEquals(0, freedReadyFarm.cyclesCompleted)
        assertEquals(0, afterTargetChange.units.first { it.id == w1.id }.carryingAmount)

        // 5. Another idle worker can now be assigned to the freed farm
        state = wm.agricultureManager.autoAssignIdleWorkerToUnmannedFarm(afterTargetChange, Faction.PLAYER)
        assertEquals(w2.id, state.buildings.first { it.id == farm.id }.farmState?.assignedWorkerId)
        assertEquals(UnitActivity.FARMING, state.units.first { it.id == w2.id }.activity)
        assertEquals(farm.id, state.units.first { it.id == w2.id }.targetEntityId)
    }

    @Test
    fun autoWorkAssignsIdleWorkersToLowestResourceAndRespectsToggleAndManualStop() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 9090L)
        val home = state.playerKingdom.territory

        val w1 = UnitEntity("auto_w1", Faction.PLAYER, UnitType.WORKER, home.centerX + 1f, home.centerY + 1f, 65f, 65f, activity = UnitActivity.IDLE)
        val w2 = UnitEntity("auto_w2", Faction.PLAYER, UnitType.WORKER, home.centerX + 1.5f, home.centerY + 1f, 65f, 65f, activity = UnitActivity.IDLE)
        val stoneNode = com.example.game.model.ResourceNode(
            id = "auto_stone_node",
            type = com.example.game.model.ResourceType.STONE,
            tileX = home.centerX.toInt() + 2,
            tileY = home.centerY.toInt(),
            remaining = 500,
            maxAmount = 500
        )
        val woodNode = com.example.game.model.ResourceNode(
            id = "auto_wood_node",
            type = com.example.game.model.ResourceType.WOOD,
            tileX = home.centerX.toInt() - 2,
            tileY = home.centerY.toInt(),
            remaining = 500,
            maxAmount = 500
        )

        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = com.example.game.model.ResourceAmounts(
                    food = 400, wood = 400, stone = 5, iron = 400, gold = 400, copper = 400, coal = 400
                )
            ),
            units = listOf(w1, w2),
            resourceNodes = listOf(stoneNode, woodNode),
            autoWorkEnabled = true
        )

        // Manually stop w2 -> auto-work must NOT override it
        state = wm.unitManager.issueStopOrder(state, setOf(w2.id))
        assertTrue(state.units.first { it.id == w2.id }.manuallyStopped)

        // Auto-work assigns w1 to lowest resource (STONE), leaves manually stopped w2 idle
        val assigned = wm.workerAutomationManager.assignIdleWorkersByLowestResource(state, wm.chunkManager)
        val afterW1 = assigned.units.first { it.id == w1.id }
        val afterW2 = assigned.units.first { it.id == w2.id }
        assertEquals(UnitActivity.GATHERING, afterW1.activity)
        assertEquals(stoneNode.id, afterW1.targetEntityId)
        assertEquals(UnitActivity.IDLE, afterW2.activity)

        // Disabling autoWorkEnabled prevents any idle worker from being assigned
        val disabledState = state.copy(autoWorkEnabled = false)
        val afterDisabled = wm.workerAutomationManager.assignIdleWorkersByLowestResource(disabledState, wm.chunkManager)
        assertEquals(UnitActivity.IDLE, afterDisabled.units.first { it.id == w1.id }.activity)

        // Issuing a manual gather order clears manuallyStopped
        val manualMove = wm.unitManager.issueGatherOrder(assigned, setOf(w2.id), woodNode.id)
        assertFalse(manualMove.units.first { it.id == w2.id }.manuallyStopped)
        assertEquals(UnitActivity.GATHERING, manualMove.units.first { it.id == w2.id }.activity)
    }

    @Test
    fun combatAlertsMainKingdomAttackAndArmyGroupsPersistInSave() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 9191L)
        val playerTC = state.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }

        val pInf = UnitEntity("grp_inf_1", Faction.PLAYER, UnitType.INFANTRY, playerTC.centerX + 5f, playerTC.centerY, 135f, 135f)
        val enemyAttacker = UnitEntity(
            "raid_e1",
            Faction.ENEMY,
            UnitType.INFANTRY,
            playerTC.centerX + 1.4f,
            playerTC.centerY,
            135f,
            135f,
            activity = UnitActivity.ATTACKING,
            targetEntityId = playerTC.id,
            targetX = playerTC.centerX,
            targetY = playerTC.centerY,
            ownerKingdomId = com.example.game.model.MAIN_ENEMY_KINGDOM_ID
        )
        state = state.copy(
            units = listOf(pInf, enemyAttacker),
            armyGroups = listOf(com.example.game.model.ArmyGroup(slot = 1, unitIds = listOf(pInf.id))),
            autoWorkEnabled = false
        )
        state = wm.declareWarAgainst(state, Faction.ENEMY)
        state = wm.combatManager.updateCombat(state, 0.25f)

        // Enemy hitting player main kingdom emits an active attack alert with exact coordinates
        val attackAlert = state.warAlerts.firstOrNull {
            it.type == com.example.game.model.WarAlertType.SETTLEMENT_UNDER_ATTACK && it.isActive
        }
        assertTrue(attackAlert != null)
        assertEquals(playerTC.centerX, attackAlert!!.worldX, 0.5f)
        assertEquals(playerTC.centerY, attackAlert.worldY, 0.5f)

        // Army groups and autoWorkEnabled persist through Moshi JSON round-trip
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(state)))!!
        assertFalse(restored.autoWorkEnabled)
        assertEquals(1, restored.armyGroups.size)
        assertEquals(listOf(pInf.id), restored.armyGroups.first().unitIds)
    }

    @Test
    fun enemyPersonalitiesDriveReserveRetreatDifficultyScalingAndPersist() {
        val wm = WorldManager()
        val easy = wm.createNewGame(seed = 5050L, difficulty = com.example.game.model.GameDifficulty.EASY)
        val normal = wm.createNewGame(seed = 5050L, difficulty = com.example.game.model.GameDifficulty.NORMAL)
        val hard = wm.createNewGame(seed = 5050L, difficulty = com.example.game.model.GameDifficulty.HARD)

        // 1. All three personalities are assigned to the three enemy kingdoms
        val crimson = normal.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!
        val amber = normal.enemyProfile("kingdom_amber")!!
        val violet = normal.enemyProfile("kingdom_violet")!!
        assertEquals(com.example.game.model.EnemyPersonality.AGGRESSIVE, crimson.personality)
        assertEquals(com.example.game.model.EnemyPersonality.MERCHANT, amber.personality)
        assertEquals(com.example.game.model.EnemyPersonality.DEFENSIVE, violet.personality)

        // 2. Attack timers scale strictly with difficulty (no cheating across difficulty levels)
        val easyCrimson = easy.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!
        val hardCrimson = hard.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!
        assertTrue(easyCrimson.nextAttackAt > crimson.nextAttackAt)
        assertTrue(crimson.nextAttackAt > hardCrimson.nextAttackAt)

        // 3. Defensive kingdom retreats at 40% losses (threshold 38%) while Aggressive keeps fighting (threshold 62%)
        val playerStl = com.example.game.model.Settlement(
            id = "p_stl_phase3",
            nameAr = "مستوطنة اختبار",
            faction = Faction.PLAYER,
            ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            baseTerritory = com.example.game.model.Territory(35f, 35f, 8f, isSquare = true)
        )
        val violetSurvivors = (1..3).map {
            UnitEntity("v_att_$it", Faction.ENEMY, UnitType.INFANTRY, 35f, 35f, 135f, 135f, ownerKingdomId = "kingdom_violet")
        }
        val crimsonSurvivors = (1..3).map {
            UnitEntity("c_att_$it", Faction.ENEMY, UnitType.INFANTRY, 35f, 35f, 135f, 135f, ownerKingdomId = com.example.game.model.MAIN_ENEMY_KINGDOM_ID)
        }
        var warState = normal.copy(
            playerKingdom = normal.playerKingdom.copy(settlements = listOf(playerStl)),
            units = violetSurvivors + crimsonSurvivors,
            enemyKingdomProfiles = normal.enemyKingdomProfiles.map { p ->
                when (p.id) {
                    "kingdom_violet" -> p.copy(
                        warPhase = com.example.game.model.WarPhase.ATTACK,
                        initialWaveSize = 5, // 2/5 = 40% losses -> exceeds DEFENSIVE 38%
                        activeAttackerIds = violetSurvivors.map { it.id },
                        targetSettlementId = playerStl.id,
                        targetKingdomId = com.example.game.model.PLAYER_KINGDOM_ID
                    )
                    com.example.game.model.MAIN_ENEMY_KINGDOM_ID -> p.copy(
                        warPhase = com.example.game.model.WarPhase.ATTACK,
                        initialWaveSize = 5, // 2/5 = 40% losses -> below AGGRESSIVE 62%
                        activeAttackerIds = crimsonSurvivors.map { it.id },
                        targetSettlementId = playerStl.id,
                        targetKingdomId = com.example.game.model.PLAYER_KINGDOM_ID
                    )
                    else -> p
                }
            }
        )
        warState = wm.diplomacyManager.declareWar(warState, "kingdom_violet", com.example.game.model.PLAYER_KINGDOM_ID)
        warState = wm.diplomacyManager.declareWar(warState, com.example.game.model.MAIN_ENEMY_KINGDOM_ID, com.example.game.model.PLAYER_KINGDOM_ID)
        warState = wm.aiManager.advanceWarPhase(warState, "kingdom_violet")
        warState = wm.aiManager.advanceWarPhase(warState, com.example.game.model.MAIN_ENEMY_KINGDOM_ID)

        assertEquals(com.example.game.model.WarPhase.RETREAT, warState.enemyProfile("kingdom_violet")!!.warPhase)
        assertEquals(com.example.game.model.WarPhase.ATTACK, warState.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.warPhase)

        // 4. Personalities persist through Moshi JSON round-trip
        val moshi = com.squareup.moshi.Moshi.Builder()
            .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory())
            .build()
        val adapter = moshi.adapter(com.example.game.model.GameState::class.java)
        val restored = adapter.fromJson(adapter.toJson(wm.exportForSave(warState)))!!
        assertEquals(com.example.game.model.EnemyPersonality.DEFENSIVE, restored.enemyProfile("kingdom_violet")!!.personality)
        assertEquals(com.example.game.model.EnemyPersonality.MERCHANT, restored.enemyProfile("kingdom_amber")!!.personality)
        assertEquals(com.example.game.model.EnemyPersonality.AGGRESSIVE, restored.enemyProfile(com.example.game.model.MAIN_ENEMY_KINGDOM_ID)!!.personality)
    }

    @Test
    fun stalledConstructionAutoAssignsNearestIdleWorkerAndRespectsOverrides() {
        val wm = WorldManager()
        val base = wm.createNewGame(seed = 6060L)
        val home = base.playerKingdom.territory
        val stalled = com.example.game.model.Building(
            id = "bld_stalled_test",
            faction = Faction.PLAYER,
            ownerKingdomId = com.example.game.model.PLAYER_KINGDOM_ID,
            type = BuildingType.HOUSE,
            tileX = home.centerX.toInt() + 2,
            tileY = home.centerY.toInt(),
            sizeTiles = 2,
            hp = 40f,
            maxHp = 200f,
            buildProgress = 0.25f,
            isComplete = false
        )
        val nearStopped = UnitEntity(
            id = "w_stopped",
            faction = Faction.PLAYER,
            type = UnitType.WORKER,
            x = stalled.centerX + 0.5f,
            y = stalled.centerY,
            hp = 60f,
            maxHp = 60f,
            activity = UnitActivity.IDLE,
            manuallyStopped = true
        )
        val nearIdle = UnitEntity(
            id = "w_near_idle",
            faction = Faction.PLAYER,
            type = UnitType.WORKER,
            x = stalled.centerX + 2.0f,
            y = stalled.centerY,
            hp = 60f,
            maxHp = 60f,
            activity = UnitActivity.IDLE
        )
        val farIdle = UnitEntity(
            id = "w_far_idle",
            faction = Faction.PLAYER,
            type = UnitType.WORKER,
            x = stalled.centerX + 9.0f,
            y = stalled.centerY,
            hp = 60f,
            maxHp = 60f,
            activity = UnitActivity.IDLE
        )

        val tc = base.buildings.first { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        var state = base.copy(
            buildings = listOf(tc, stalled),
            units = listOf(nearStopped, nearIdle, farIdle),
            autoWorkEnabled = false
        )

        // 1. Respects autoWorkEnabled = false
        val disabledRun = wm.workerAutomationManager.assignIdleWorkersByLowestResource(state, wm.chunkManager)
        assertTrue(disabledRun.units.all { it.activity == UnitActivity.IDLE })

        // 2. When autoWorkEnabled = true, skips manuallyStopped worker and picks nearest idle worker
        state = state.copy(autoWorkEnabled = true)
        val autoRun = wm.workerAutomationManager.assignIdleWorkersByLowestResource(state, wm.chunkManager)
        assertEquals(UnitActivity.IDLE, autoRun.units.first { it.id == "w_stopped" }.activity)
        val assignedNear = autoRun.units.first { it.id == "w_near_idle" }
        assertEquals(UnitActivity.BUILDING, assignedNear.activity)
        assertEquals(stalled.id, assignedNear.targetEntityId)
        assertTrue(autoRun.units.first { it.id == "w_far_idle" }.activity != UnitActivity.BUILDING)

        // 3. Explicit player build order overrides manuallyStopped and clears the flag
        val explicitRun = wm.unitManager.issueBuildOrder(state, setOf("w_stopped"), stalled.id)
        val orderedWorker = explicitRun.units.first { it.id == "w_stopped" }
        assertEquals(UnitActivity.BUILDING, orderedWorker.activity)
        assertEquals(stalled.id, orderedWorker.targetEntityId)
        assertFalse(orderedWorker.manuallyStopped)
    }
}

