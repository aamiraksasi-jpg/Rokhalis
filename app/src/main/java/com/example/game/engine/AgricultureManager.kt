package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.CropStage
import com.example.game.model.Faction
import com.example.game.model.FarmState
import com.example.game.model.GameState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import kotlin.math.hypot

class AgricultureManager {

    fun updateFarms(state: GameState, dt: Float): GameState {
        var units = state.units.toMutableList()
        val buildings = state.buildings.toMutableList()

        for (i in buildings.indices) {
            val b = buildings[i]
            if (b.type != BuildingType.FARM || !b.isComplete) continue
            var farm = b.farmState ?: FarmState()
            val kingdom = state.kingdom(b.faction)
            val agLevel = kingdom.researchLevel(ResearchType.AGRICULTURE_YIELD)
            val growthSpeed = 1f + agLevel * 0.25f

            // Validate assigned worker still exists and is farming this farm
            val assigned = units.find {
                it.id == farm.assignedWorkerId &&
                    it.faction == b.faction &&
                    it.type == UnitType.WORKER &&
                    it.activity != UnitActivity.LOADED_IN_ROC
            }
            val stillFarming = assigned != null &&
                assigned.targetEntityId == b.id &&
                (assigned.activity == UnitActivity.FARMING ||
                    assigned.activity == UnitActivity.RETURNING_RESOURCE)
            if (!stillFarming && farm.assignedWorkerId != null) {
                farm = farm.copy(assignedWorkerId = null)
            }

            // Advance crops ONLY through a real cycle:
            // EMPTY -> (worker plants) -> PLANTING -> GROWING_1 -> GROWING_2 -> READY_TO_HARVEST -> (worker harvests & delivers food to storage)
            val workerNearby = farm.assignedWorkerId != null && assigned != null && hypot(assigned.x - b.centerX, assigned.y - b.centerY) < 2.2f

            when (farm.stage) {
                CropStage.EMPTY -> {
                    if (workerNearby && assigned.activity == UnitActivity.FARMING) {
                        farm = farm.copy(stage = CropStage.PLANTING, progress = 0f)
                    }
                }
                CropStage.PLANTING -> {
                    if (workerNearby && assigned.activity == UnitActivity.FARMING) {
                        val p = farm.progress + (dt * growthSpeed) / GameConfig.FARM_PLANT_SEC
                        farm = if (p >= 1f) farm.copy(stage = CropStage.GROWING_1, progress = 0f)
                        else farm.copy(progress = p)
                    }
                }
                CropStage.GROWING_1 -> {
                    val p = farm.progress + (dt * growthSpeed) / GameConfig.FARM_GROW_1_SEC
                    farm = if (p >= 1f) farm.copy(stage = CropStage.GROWING_2, progress = 0f)
                    else farm.copy(progress = p)
                }
                CropStage.GROWING_2 -> {
                    val p = farm.progress + (dt * growthSpeed) / GameConfig.FARM_GROW_2_SEC
                    farm = if (p >= 1f) farm.copy(stage = CropStage.READY_TO_HARVEST, progress = 1f)
                    else farm.copy(progress = p)
                }
                CropStage.READY_TO_HARVEST -> {
                    if (workerNearby && assigned.activity == UnitActivity.FARMING && assigned.carryingAmount == 0) {
                        val harvestYield = (GameConfig.FARM_HARVEST_FOOD * (1f + agLevel * 0.25f) * (1f + (b.level - 1) * 0.25f)).toInt()
                        val wIdx = units.indexOfFirst { it.id == assigned.id }
                        if (wIdx >= 0) {
                            val storage = findNearestStorage(buildings, b.faction, b.centerX, b.centerY)
                            units[wIdx] = units[wIdx].copy(
                                activity = UnitActivity.RETURNING_RESOURCE,
                                carryingType = ResourceType.FOOD,
                                carryingAmount = harvestYield,
                                targetEntityId = b.id, // remember farm so worker returns to replant!
                                targetX = storage?.centerX,
                                targetY = storage?.centerY,
                                path = emptyList()
                            )
                        }
                        farm = farm.copy(
                            stage = CropStage.EMPTY,
                            progress = 0f,
                            cyclesCompleted = farm.cyclesCompleted + 1
                        )
                    }
                }
            }

            buildings[i] = b.copy(farmState = farm)
        }

        return state.copy(buildings = buildings, units = units)
    }

    fun assignWorkerToFarm(state: GameState, workerId: String, farmId: String): GameState {
        val farm = state.buildings.find { it.id == farmId && it.type == BuildingType.FARM } ?: return state
        val units = state.units.map { u ->
            if (u.id == workerId) {
                u.copy(
                    activity = UnitActivity.FARMING,
                    targetEntityId = farmId,
                    targetX = farm.centerX,
                    targetY = farm.centerY,
                    path = emptyList(),
                    manuallyStopped = false
                )
            } else u
        }
        val buildings = state.buildings.map { b ->
            if (b.id == farmId) {
                val fs = (b.farmState ?: FarmState()).copy(assignedWorkerId = workerId)
                b.copy(farmState = fs)
            } else b
        }
        return state.copy(units = units, buildings = buildings)
    }

    fun findNearestStorage(buildings: List<Building>, faction: Faction, x: Float, y: Float): Building? {
        return buildings
            .filter {
                it.faction == faction && it.isComplete &&
                    (it.type == BuildingType.STORAGE ||
                        it.type == BuildingType.TOWN_CENTER ||
                        it.type == BuildingType.SETTLEMENT_CENTER)
            }
            .minByOrNull {
                val dx = it.centerX - x
                val dy = it.centerY - y
                dx * dx + dy * dy
            }
    }

    fun autoAssignIdleWorkerToUnmannedFarm(state: GameState, faction: Faction): GameState {
        val unmanned = state.buildings.firstOrNull {
            it.faction == faction && it.type == BuildingType.FARM && it.isComplete &&
                (it.farmState?.assignedWorkerId == null)
        } ?: return state

        val assignedFarmWorkers = state.buildings
            .filter { it.faction == faction && it.type == BuildingType.FARM }
            .mapNotNull { it.farmState?.assignedWorkerId }
            .toSet()

        val idleWorker = state.units.firstOrNull {
            it.faction == faction && it.type == UnitType.WORKER &&
                it.activity == UnitActivity.IDLE &&
                it.targetEntityId == null &&
                it.carryingAmount == 0 &&
                it.id !in assignedFarmWorkers
        } ?: return state

        return assignWorkerToFarm(state, idleWorker.id, unmanned.id)
    }
}
