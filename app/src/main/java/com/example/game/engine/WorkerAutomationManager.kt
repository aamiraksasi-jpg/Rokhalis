package com.example.game.engine

import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.GameState
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitType
import kotlin.math.floor
import kotlin.math.hypot

/**
 * Automatically assigns truly idle player workers (never manually stopped ones)
 * to gather whichever available resource is currently lowest relative to active workers.
 */
class WorkerAutomationManager(
    private val resourceManager: ResourceManager,
    private val agricultureManager: AgricultureManager,
    private val territoryManager: TerritoryManager,
    private val unitManager: UnitManager
) {

    fun shouldRunAutoWork(prevElapsed: Float, nextElapsed: Float, intervalSec: Float = 1.5f): Boolean {
        if (nextElapsed <= prevElapsed) return false
        return floor(nextElapsed / intervalSec).toInt() != floor(prevElapsed / intervalSec).toInt()
    }

    fun assignIdleWorkersByLowestResource(
        state: GameState,
        chunks: ChunkManager,
        maxAssignmentsPerTick: Int = 2
    ): GameState {
        if (!state.autoWorkEnabled) return state

        val idleWorkers = unitManager.getIdleWorkers(state, Faction.PLAYER)
            .filter { !it.manuallyStopped }
        if (idleWorkers.isEmpty()) return state

        val cap = resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        val anchors = buildList {
            add(state.playerKingdom.territory.centerX to state.playerKingdom.territory.centerY)
            state.playerKingdom.settlements.forEach { s ->
                add(s.baseTerritory.centerX to s.baseTerritory.centerY)
            }
        }

        var next = state
        var assignedCount = 0
        val remainingIdle = idleWorkers.toMutableList()

        // 1. Prioritize stalled friendly buildings that have no worker currently building them
        val stalledBuildings = next.buildings.filter { b ->
            b.faction == Faction.PLAYER &&
                !b.isComplete &&
                next.units.none { u ->
                    u.faction == Faction.PLAYER &&
                        u.type == UnitType.WORKER &&
                        u.activity == UnitActivity.BUILDING &&
                        u.targetEntityId == b.id &&
                        u.hp > 0f
                }
        }
        for (building in stalledBuildings) {
            if (assignedCount >= maxAssignmentsPerTick || remainingIdle.isEmpty()) break
            val nearest = remainingIdle.minByOrNull { w ->
                val dx = w.x - building.centerX
                val dy = w.y - building.centerY
                dx * dx + dy * dy
            } ?: break
            val updated = unitManager.issueBuildOrder(next, setOf(nearest.id), building.id)
            val assigned = updated.units.any {
                it.id == nearest.id && it.activity == UnitActivity.BUILDING && it.targetEntityId == building.id
            }
            if (assigned) {
                next = updated
                remainingIdle.remove(nearest)
                assignedCount++
            }
        }

        // 2. Assign remaining idle workers to lowest-stock safe resource or unmanned farm
        for (worker in remainingIdle) {
            if (assignedCount >= maxAssignmentsPerTick) break

            val res = next.playerKingdom.resources
            val activeNodeById = next.resourceNodes.associateBy { it.id }

            // Count workers currently gathering each resource or tending farms
            val assignedByType = mutableMapOf<ResourceType, Int>()
            next.units.forEach { u ->
                if (u.faction != Faction.PLAYER || u.type != UnitType.WORKER) return@forEach
                when (u.activity) {
                    UnitActivity.FARMING -> {
                        assignedByType[ResourceType.FOOD] = (assignedByType[ResourceType.FOOD] ?: 0) + 1
                    }
                    UnitActivity.GATHERING, UnitActivity.RETURNING_RESOURCE -> {
                        val rType = u.carryingType ?: activeNodeById[u.targetEntityId]?.type
                        if (rType != null) {
                            assignedByType[rType] = (assignedByType[rType] ?: 0) + 1
                        }
                    }
                    else -> Unit
                }
            }

            // Rank resources below storage cap by effective need (lowest stock + gentle worker spread)
            val rankedResources = ResourceType.entries
                .map { type -> type to res.get(type) }
                .filter { (_, amount) -> amount < cap }
                .sortedBy { (type, amount) -> amount + (assignedByType[type] ?: 0) * 100 }

            var dispatched = false
            for ((type, _) in rankedResources) {
                if (type == ResourceType.FOOD) {
                    val unmannedFarm = next.buildings.firstOrNull {
                        it.faction == Faction.PLAYER &&
                            it.type == BuildingType.FARM &&
                            it.isComplete &&
                            it.farmState?.assignedWorkerId == null
                    }
                    if (unmannedFarm != null) {
                        next = agricultureManager.assignWorkerToFarm(next, worker.id, unmannedFarm.id)
                        assignedCount++
                        dispatched = true
                        break
                    }
                }

                val node = findBestSafeNode(next, chunks, type, worker.x, worker.y, anchors)
                if (node != null) {
                    val updated = unitManager.issueGatherOrder(next, setOf(worker.id), node.id)
                    val changed = updated.units.firstOrNull { it.id == worker.id }?.activity == UnitActivity.GATHERING
                    if (changed) {
                        next = updated
                        assignedCount++
                        dispatched = true
                        break
                    }
                }
            }
            if (!dispatched) break
        }

        return next
    }

    private fun findBestSafeNode(
        state: GameState,
        chunks: ChunkManager,
        type: ResourceType,
        fromX: Float,
        fromY: Float,
        anchors: List<Pair<Float, Float>>
    ): ResourceNode? {
        return state.resourceNodes
            .asSequence()
            .filter { node ->
                if (node.type != type || node.isDepleted || node.remaining <= 0) return@filter false
                val nx = node.tileX + 0.5f
                val ny = node.tileY + 0.5f
                if (territoryManager.isInsideKingdom(state, Faction.ENEMY, nx, ny)) return@filter false
                val cap = resourceManager.workerCapacity(node)
                if (resourceManager.assignedWorkersCount(state, node.id) >= cap) return@filter false

                val insideOwn = territoryManager.isInsideKingdom(state, Faction.PLAYER, nx, ny)
                if (insideOwn) return@filter true

                val fog = chunks.peekFog(node.tileX, node.tileY)
                if (fog == FogState.UNEXPLORED) return@filter false
                anchors.any { (ax, ay) -> hypot(nx - ax, ny - ay) <= 32f }
            }
            .minByOrNull { node ->
                val nx = node.tileX + 0.5f
                val ny = node.tileY + 0.5f
                val insideBonus = if (territoryManager.isInsideKingdom(state, Faction.PLAYER, nx, ny)) 0f else 10f
                hypot(nx - fromX, ny - fromY) + insideBonus
            }
    }
}
