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
            enemyK.peaceWarState == com.example.game.model.PeaceWarState.PEACE &&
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
        if (enemyK.defeated || enemyK.peaceWarState != com.example.game.model.PeaceWarState.PEACE) {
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

    fun purchaseRemoteParcel(
        state: GameState,
        resourceManager: ResourceManager,
        faction: Faction,
        parcelId: String
    ): GameState {
        val parcel = state.landParcels.find { it.id == parcelId } ?: return state
        if (parcel.ownerFaction == faction) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "هذه الأرض تابعة لمملكتك بالفعل")
            } else state
        }
        val otherFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        if (parcel.ownerFaction == otherFaction) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "هذه الأرض مملوكة للعدو — هاجمها خلال الحرب للسيطرة عليها")
            } else state
        }

        val spent = resourceManager.trySpend(
            state,
            faction,
            com.example.game.model.ResourceAmounts(gold = parcel.priceGold)
        ) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الذهب غير كافٍ لشراء ${parcel.zoneType.labelAr} (المطلوب: ${parcel.priceGold} ذهب)")
        } else state

        val k = spent.kingdom(faction)
        val settlementNumber = k.settlements.size + 1
        val newSettlementId = "stl_${faction.name.lowercase()}_${spent.nextEntitySeq}"
        val newSettlement = com.example.game.model.Settlement(
            id = newSettlementId,
            nameAr = "مستوطنة #$settlementNumber (${parcel.zoneType.labelAr})",
            faction = faction,
            baseTerritory = Territory(parcel.centerX, parcel.centerY, parcel.radius)
        )
        val updatedParcels = spent.landParcels.map {
            if (it.id == parcelId) it.copy(ownerFaction = faction, settlementId = newSettlementId) else it
        }
        val updatedKingdom = k.copy(
            settlements = k.settlements + newSettlement
        )
        return spent.withKingdom(updatedKingdom).copy(
            landParcels = updatedParcels,
            nextEntitySeq = spent.nextEntitySeq + 1,
            statusMessageAr = if (faction == Faction.PLAYER) {
                "تم شراء ${parcel.zoneType.labelAr} مقابل ${parcel.priceGold} ذهب! ابنِ مركزاً استيطانياً ومخزناً عليها"
            } else spent.statusMessageAr
        )
    }

    fun expandSettlement(
        state: GameState,
        resourceManager: ResourceManager,
        faction: Faction,
        settlementId: String,
        centerX: Float,
        centerY: Float
    ): GameState {
        val k = state.kingdom(faction)
        val settlement = k.settlements.find { it.id == settlementId } ?: return state
        val er = GameConfig.SETTLEMENT_EXPANSION_RADIUS
        if (centerX < 4f || centerY < 4f || centerX > state.worldWidth - 4f || centerY > state.worldHeight - 4f) {
            return state
        }
        val touchesSettlement = settlement.allTerritories().any { t ->
            val d = hypot(centerX - t.centerX, centerY - t.centerY)
            d <= (t.radius + er + 0.5f) && d >= (t.radius * 0.55f)
        }
        if (!touchesSettlement) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "يجب أن تكون الأرض الجديدة ملاصقة لحدود المستوطنة")
            } else state
        }
        val otherFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val enemyK = state.kingdom(otherFaction)
        val overlapsEnemy = !enemyK.defeated && enemyK.allTerritories().any { et ->
            hypot(centerX - et.centerX, centerY - et.centerY) < (et.radius + er - 1.5f)
        }
        if (overlapsEnemy) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا يمكن التوسع داخل أراضي العدو")
            } else state
        }

        val price = GameConfig.nextTerritoryPriceGold(settlement.purchasesCount)
        val spent = resourceManager.trySpend(
            state,
            faction,
            com.example.game.model.ResourceAmounts(gold = price)
        ) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الذهب غير كافٍ لتوسيع المستوطنة (المطلوب: $price ذهب)")
        } else state

        val newZone = Territory(centerX, centerY, er)
        val updatedKingdom = spent.kingdom(faction).let { sk ->
            sk.copy(
                settlements = sk.settlements.map { s ->
                    if (s.id == settlementId) {
                        s.copy(
                            expandedTerritories = s.expandedTerritories + newZone,
                            purchasesCount = s.purchasesCount + 1
                        )
                    } else s
                }
            )
        }
        return spent.withKingdom(updatedKingdom).copy(
            statusMessageAr = if (faction == Faction.PLAYER) {
                "تم توسيع حدود ${settlement.nameAr} مقابل $price ذهب!"
            } else spent.statusMessageAr
        )
    }

    fun settlementAtPoint(state: GameState, faction: Faction, x: Float, y: Float): com.example.game.model.Settlement? =
        state.kingdom(faction).settlements.firstOrNull { it.containsPoint(x, y) }

    fun expandTerritory(territory: Territory, bonusRadius: Float): Territory =
        territory.copy(radius = (territory.radius + bonusRadius).coerceAtMost(24f))
}
