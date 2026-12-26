package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.PeaceWarState
import com.example.game.model.Territory
import kotlin.math.hypot

/**
 * Manages territory containment, main-kingdom vs settlement protection boundaries,
 * building placement rules, and neutral-land settlement founding.
 * Land purchasing has been completely removed: territorial expansion occurs solely
 * through founding new settlements and conquering enemy settlements.
 */
class TerritoryManager {

    fun isInsideKingdom(state: GameState, faction: Faction, x: Float, y: Float): Boolean {
        val k = state.kingdom(faction)
        return !k.defeated && k.containsPoint(x, y)
    }

    /**
     * Checks whether a point lies inside the kingdom's MAIN territory (excluding external settlements).
     * Absolute peace protection applies ONLY to the main kingdom, never to remote settlements.
     */
    fun isInsideMainKingdom(state: GameState, faction: Faction, x: Float, y: Float): Boolean {
        val k = state.kingdom(faction)
        return !k.defeated && k.containsMainKingdomPoint(x, y)
    }

    fun isInEnemyProtectedMainKingdom(
        state: GameState,
        moverFaction: Faction,
        x: Float,
        y: Float
    ): Boolean {
        val enemyFaction = if (moverFaction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val enemyK = state.kingdom(enemyFaction)
        return !enemyK.defeated &&
            enemyK.peaceWarState == PeaceWarState.PEACE &&
            enemyK.containsMainKingdomPoint(x, y)
    }

    fun findSafePointOutsideProtectedKingdom(
        state: GameState,
        moverFaction: Faction,
        x: Float,
        y: Float,
        buffer: Float = 1.1f
    ): Pair<Float, Float> {
        val enemyFaction = if (moverFaction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val enemyK = state.kingdom(enemyFaction)
        if (enemyK.defeated || enemyK.peaceWarState != PeaceWarState.PEACE) {
            return x to y
        }
        val hit = enemyK.mainTerritories().firstOrNull { it.contains(x, y) } ?: return x to y
        var dx = x - hit.centerX
        var dy = y - hit.centerY
        val dist = hypot(dx, dy)
        if (dist < 0.01f) {
            dx = if (moverFaction == Faction.PLAYER) -1f else 1f
            dy = 0f
        } else {
            dx /= dist
            dy /= dist
        }
        val safeR = hit.radius + buffer
        val sx = (hit.centerX + dx * safeR).coerceIn(1.5f, state.worldWidth - 2.5f)
        val sy = (hit.centerY + dy * safeR).coerceIn(1.5f, state.worldHeight - 2.5f)
        return sx to sy
    }

    /**
     * Checks whether a tile footprint can hold a new building.
     * Note: SETTLEMENT_CENTER may be founded on ANY unclaimed neutral walkable ground
     * outside enemy kingdoms/settlements (no gold land purchasing required).
     */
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

        val cx = tileX + size * 0.5f
        val cy = tileY + size * 0.5f
        val enemyFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val enemyK = state.kingdom(enemyFaction)

        if (type == BuildingType.SETTLEMENT_CENTER) {
            // Allow founding a brand-new settlement on unclaimed neutral ground OR inside an owned settlement lacking a center
            val insideOwnCenterless = state.kingdom(faction).settlements.any {
                it.centerBuildingId == null && it.containsPoint(cx, cy)
            }
            if (!insideOwnCenterless) {
                val overlapsMain = state.kingdom(faction).containsMainKingdomPoint(cx, cy) ||
                    (!enemyK.defeated && enemyK.containsMainKingdomPoint(cx, cy))
                if (overlapsMain) return false

                // Prevent founding right on top of another existing settlement
                val overlapsAnySettlement = state.allSettlements().any { s ->
                    kotlin.math.abs(s.baseTerritory.centerX - cx) < s.baseTerritory.radius + 3.0f &&
                        kotlin.math.abs(s.baseTerritory.centerY - cy) < s.baseTerritory.radius + 3.0f
                }
                if (overlapsAnySettlement) return false
            }
        } else {
            if (!isInsideKingdom(state, faction, cx, cy)) return false
        }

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
            !n.isDepleted && n.tileX in tileX until (tileX + size) && n.tileY in tileY until (tileY + size)
        }
        return !overlapsNode
    }

    fun settlementAtPoint(state: GameState, faction: Faction, x: Float, y: Float): com.example.game.model.Settlement? =
        state.kingdom(faction).settlements.firstOrNull { it.containsPoint(x, y) }

    fun anySettlementAtPoint(state: GameState, x: Float, y: Float): com.example.game.model.Settlement? =
        state.allSettlements().firstOrNull { it.containsPoint(x, y) }

    fun expandTerritory(territory: Territory, bonusRadius: Float): Territory =
        territory.copy(radius = (territory.radius + bonusRadius).coerceAtMost(30f))
}
