package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.Territory
import kotlin.math.hypot

class TerritoryManager {

    fun isInsideKingdom(state: GameState, faction: Faction, x: Float, y: Float): Boolean {
        val k = state.kingdom(faction)
        return !k.defeated && k.containsPoint(x, y)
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

        val cx = tileX + size * 0.5f
        val cy = tileY + size * 0.5f
        if (!isInsideKingdom(state, faction, cx, cy)) return false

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

    /**
     * Checks whether a proposed territory parcel touches existing owned territory,
     * does NOT overlap enemy-owned land, and stays inside world bounds.
     */
    fun canPurchaseParcel(state: GameState, faction: Faction, parcelCenterX: Float, parcelCenterY: Float): Boolean {
        val k = state.kingdom(faction)
        val enemyFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val enemyK = state.kingdom(enemyFaction)
        val pr = GameConfig.PURCHASED_TERRITORY_RADIUS

        if (parcelCenterX < 4f || parcelCenterY < 4f ||
            parcelCenterX > state.worldWidth - 4f || parcelCenterY > state.worldHeight - 4f
        ) return false

        // Must NOT already be centered inside owned territory
        if (k.containsPoint(parcelCenterX, parcelCenterY)) return false

        // Must TOUCH existing owned territory (center distance <= ownRadius + parcelRadius + slight tolerance)
        val touchesOwn = k.allTerritories().any { t ->
            val d = hypot(parcelCenterX - t.centerX, parcelCenterY - t.centerY)
            d <= (t.radius + pr + 0.5f) && d >= (t.radius * 0.65f)
        }
        if (!touchesOwn) return false

        // Must NOT overlap enemy-owned territory
        val overlapsEnemy = !enemyK.defeated && enemyK.allTerritories().any { et ->
            val d = hypot(parcelCenterX - et.centerX, parcelCenterY - et.centerY)
            d < (et.radius + pr - 1.5f)
        }
        return !overlapsEnemy
    }

    /**
     * Returns candidate adjacent purchasable parcel slots surrounding the player's kingdom.
     */
    fun purchasableAdjacentSlots(state: GameState, faction: Faction): List<Territory> {
        val k = state.kingdom(faction)
        val pr = GameConfig.PURCHASED_TERRITORY_RADIUS
        val candidates = mutableListOf<Territory>()
        val angles = listOf(0.0, 0.785, 1.57, 2.356, 3.1415, 3.927, 4.712, 5.497)

        k.allTerritories().forEach { t ->
            val dist = t.radius + pr * 0.65f
            angles.forEach { ang ->
                val cx = t.centerX + (kotlin.math.cos(ang) * dist).toFloat()
                val cy = t.centerY + (kotlin.math.sin(ang) * dist).toFloat()
                if (canPurchaseParcel(state, faction, cx, cy) &&
                    candidates.none { hypot(it.centerX - cx, it.centerY - cy) < pr * 0.9f }
                ) {
                    candidates.add(Territory(cx, cy, pr))
                }
            }
        }
        return candidates
    }

    fun purchaseTerritory(
        state: GameState,
        resourceManager: ResourceManager,
        faction: Faction,
        centerX: Float,
        centerY: Float
    ): GameState {
        if (!canPurchaseParcel(state, faction, centerX, centerY)) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا يمكن شراء هذه الأرض: يجب أن تكون ملاصقة لحدود مملكتك وغير مملوكة للعدو")
            } else state
        }
        val k = state.kingdom(faction)
        val price = GameConfig.nextTerritoryPriceGold(k.purchasesCount)
        val spent = resourceManager.trySpend(
            state,
            faction,
            com.example.game.model.ResourceAmounts(gold = price)
        ) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الذهب غير كافٍ لشراء الأرض (المطلوب: $price ذهب)")
        } else state

        val newParcel = Territory(centerX, centerY, GameConfig.PURCHASED_TERRITORY_RADIUS)
        val updatedKingdom = spent.kingdom(faction).let { sk ->
            sk.copy(
                purchasedTerritories = sk.purchasedTerritories + newParcel,
                purchasesCount = sk.purchasesCount + 1
            )
        }
        return spent.withKingdom(updatedKingdom).copy(
            statusMessageAr = if (faction == Faction.PLAYER) {
                "تم شراء أرض جديدة وتوسيع حدود المملكة مقابل $price ذهب!"
            } else spent.statusMessageAr
        )
    }

    fun expandTerritory(territory: Territory, bonusRadius: Float): Territory =
        territory.copy(radius = (territory.radius + bonusRadius).coerceAtMost(24f))
}
