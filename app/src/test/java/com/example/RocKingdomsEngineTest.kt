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
}
