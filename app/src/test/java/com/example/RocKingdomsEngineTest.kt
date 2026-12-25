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

        // Move unit back inside kingdom & satisfy combat cooldown -> PEACE restored!
        sReturn = sReturn.copy(
            units = sReturn.units.map {
                if (it.id == "p_outside") it.copy(x = state.playerKingdom.territory.centerX, y = state.playerKingdom.territory.centerY) else it
            },
            elapsedTime = sReturn.playerKingdom.lastCombatTime + GameConfig.PEACE_COMBAT_COOLDOWN_SEC + 2f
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
        val farm = state.buildings.first { it.type == BuildingType.FARM }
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
    fun territoryPurchasingFollowsPricingRulesAndInheritsPeaceProtection() {
        val wm = WorldManager()
        var state = wm.createNewGame(seed = 3030L)
        state = state.copy(
            playerKingdom = state.playerKingdom.copy(
                resources = state.playerKingdom.resources.copy(gold = 20000, wood = 2000, stone = 2000)
            )
        )

        // Verify configurable price sequence: 500, 1000, 2000, 4000, 8000
        assertEquals(listOf(500, 1000, 2000, 4000, 8000), GameConfig.TERRITORY_EXPANSION_PRICES_GOLD)
        assertEquals(500, GameConfig.nextTerritoryPriceGold(0))
        assertEquals(1000, GameConfig.nextTerritoryPriceGold(1))
        assertEquals(2000, GameConfig.nextTerritoryPriceGold(2))
        assertEquals(4000, GameConfig.nextTerritoryPriceGold(3))
        assertEquals(8000, GameConfig.nextTerritoryPriceGold(4))

        // Reject disconnected parcel far away
        val farX = 48f
        val farY = 40f
        assertFalse(wm.territoryManager.canPurchaseParcel(state, Faction.PLAYER, farX, farY))

        // Reject enemy-owned parcel
        val enemyCenter = state.enemyKingdom.territory
        assertFalse(wm.territoryManager.canPurchaseParcel(state, Faction.PLAYER, enemyCenter.centerX, enemyCenter.centerY))

        // Purchase adjacent valid slot -> deducts 500 gold and expands borders
        val goldBefore = state.playerKingdom.resources.gold
        val slots = wm.territoryManager.purchasableAdjacentSlots(state, Faction.PLAYER)
        assertTrue("Should expose adjacent purchasable slots", slots.isNotEmpty())
        val firstSlot = slots.first()
        state = wm.purchasePlayerTerritory(state, firstSlot.centerX, firstSlot.centerY)
        assertEquals(1, state.playerKingdom.purchasesCount)
        assertEquals(goldBefore - 500, state.playerKingdom.resources.gold)
        assertTrue(wm.territoryManager.isInsideKingdom(state, Faction.PLAYER, firstSlot.centerX, firstSlot.centerY))

        // Second purchase costs 1000 gold
        val nextSlots = wm.territoryManager.purchasableAdjacentSlots(state, Faction.PLAYER)
        val secondSlot = nextSlots.first()
        val goldBeforeSecond = state.playerKingdom.resources.gold
        state = wm.purchasePlayerTerritory(state, secondSlot.centerX, secondSlot.centerY)
        assertEquals(2, state.playerKingdom.purchasesCount)
        assertEquals(goldBeforeSecond - 1000, state.playerKingdom.resources.gold)

        // Building placed on purchased territory inherits PEACE protection
        val newBld = com.example.game.model.Building(
            id = "bld_purchased",
            faction = Faction.PLAYER,
            type = BuildingType.STORAGE,
            tileX = firstSlot.centerX.toInt(),
            tileY = firstSlot.centerY.toInt(),
            sizeTiles = 2,
            hp = 380f,
            maxHp = 380f,
            buildProgress = 1f,
            isComplete = true
        )
        state = state.copy(buildings = state.buildings + newBld)
        assertTrue(wm.peaceWarManager.isBuildingProtected(state, newBld))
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
}
