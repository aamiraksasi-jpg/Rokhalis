package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.Territory

class TerritoryManager {

    fun isInsideKingdom(state: GameState, faction: Faction, x: Float, y: Float): Boolean {
        val k = state.kingdom(faction)
        return !k.defeated && k.territory.contains(x, y)
    }

    fun canPlaceBuilding(
        state: GameState,
        chunks: ChunkManager,
        faction: Faction,
        type: BuildingType,
        tileX: Int,
        tileY: Int
    ): Boolean {
        val def = GameConfig.BUILDING_DEFS[type] ?: return false
        val size = def.sizeTiles
        if (tileX < 1 || tileY < 1 || tileX + size >= state.worldWidth - 1 || tileY + size >= state.worldHeight - 1) {
            return false
        }

        // Must be inside the kingdom's territory
        val cx = tileX + size * 0.5f
        val cy = tileY + size * 0.5f
        if (!isInsideKingdom(state, faction, cx, cy)) return false

        // All footprint tiles must be walkable and free of other buildings
        for (y in tileY until tileY + size) {
            for (x in tileX until tileX + size) {
                if (!chunks.getTerrain(x, y).walkable) return false
            }
        }
        val overlapsBuilding = state.buildings.any { b ->
            tileX < b.tileX + b.sizeTiles &&
                tileX + size > b.tileX &&
                tileY < b.tileY + b.sizeTiles &&
                tileY + size > b.tileY
        }
        if (overlapsBuilding) return false

        val overlapsNode = state.resourceNodes.any { n ->
            n.tileX in tileX until (tileX + size) && n.tileY in tileY until (tileY + size)
        }
        return !overlapsNode
    }

    fun expandTerritory(territory: Territory, bonusRadius: Float): Territory =
        territory.copy(radius = (territory.radius + bonusRadius).coerceAtMost(24f))
}
