package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.KingdomState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceAmounts
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType

class ResourceManager {

    fun addResources(state: GameState, faction: Faction, type: ResourceType, amount: Int): GameState {
        val updatedKingdom = state.kingdom(faction).let { k ->
            k.copy(resources = k.resources.withAdded(type, amount))
        }
        return state.withKingdom(updatedKingdom)
    }

    fun trySpend(state: GameState, faction: Faction, cost: ResourceAmounts): GameState? {
        val k = state.kingdom(faction)
        if (!k.resources.canAfford(cost)) return null
        return state.withKingdom(k.copy(resources = k.resources.subtract(cost)))
    }

    fun workerCarryBonus(kingdom: KingdomState): Float =
        1f + kingdom.researchLevel(ResearchType.WORKER_EFFICIENCY) * 0.2f

    fun gatherSpeedMultiplier(kingdom: KingdomState): Float =
        1f + kingdom.researchLevel(ResearchType.WORKER_EFFICIENCY) * 0.2f

    fun depleteNode(nodes: List<ResourceNode>, nodeId: String, take: Int): Pair<List<ResourceNode>, Int> {
        var taken = 0
        val updated = nodes.mapNotNull { node ->
            if (node.id != nodeId) node
            else {
                taken = minOf(take, node.remaining)
                val left = node.remaining - taken
                if (left <= 0 && GameConfig.RESOURCE_DEFS[node.type]?.renewable != true) null
                else node.copy(remaining = left.coerceAtLeast(1))
            }
        }
        return updated to taken
    }

    fun nearestNode(nodes: List<ResourceNode>, type: ResourceType?, x: Float, y: Float): ResourceNode? {
        return nodes
            .filter { type == null || it.type == type }
            .minByOrNull { val dx = it.tileX + 0.5f - x; val dy = it.tileY + 0.5f - y; dx * dx + dy * dy }
    }
}

fun GameState.withKingdom(kingdom: KingdomState): GameState =
    if (kingdom.faction == Faction.PLAYER) copy(playerKingdom = kingdom) else copy(enemyKingdom = kingdom)
