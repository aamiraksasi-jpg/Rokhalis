package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.KingdomState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceAmounts
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitType

class ResourceManager {

    fun storageCapacityPerResource(state: GameState, faction: Faction): Int {
        var cap = 0
        state.buildings.filter { it.faction == faction && it.isComplete }.forEach { b ->
            when (b.type) {
                BuildingType.TOWN_CENTER -> cap += GameConfig.BASE_TC_STORAGE_CAPACITY * b.level
                BuildingType.STORAGE -> {
                    val idx = (b.level - 1).coerceIn(0, GameConfig.STORAGE_CAPACITY_BY_LEVEL.lastIndex)
                    cap += GameConfig.STORAGE_CAPACITY_BY_LEVEL[idx]
                }
                else -> Unit
            }
        }
        return cap.coerceAtLeast(GameConfig.BASE_TC_STORAGE_CAPACITY)
    }

    fun addResources(state: GameState, faction: Faction, type: ResourceType, amount: Int): GameState {
        val cap = storageCapacityPerResource(state, faction)
        val updatedKingdom = state.kingdom(faction).let { k ->
            val nextVal = (k.resources[type] + amount).coerceAtMost(cap)
            val delta = (nextVal - k.resources[type]).coerceAtLeast(0)
            k.copy(resources = k.resources.withAdded(type, delta))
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

    fun assignedWorkersCount(state: GameState, nodeId: String): Int =
        state.units.count {
            it.type == UnitType.WORKER &&
                it.activity != UnitActivity.LOADED_IN_ROC &&
                it.targetEntityId == nodeId &&
                (it.activity == UnitActivity.GATHERING || it.activity == UnitActivity.RETURNING_RESOURCE)
        }

    fun workerCapacity(node: ResourceNode): Int =
        GameConfig.resourceSiteLevelDef(node.level).workerCapacity

    fun startSiteUpgrade(state: GameState, faction: Faction, nodeId: String): GameState {
        val node = state.resourceNodes.find { it.id == nodeId } ?: return state
        if (node.isDepleted) {
            return if (faction == Faction.PLAYER) state.copy(statusMessageAr = "هذا المورد استُنفد بالكامل") else state
        }
        if (node.level >= 5) {
            return if (faction == Faction.PLAYER) state.copy(statusMessageAr = "وصل الموقع إلى الحد الأقصى (المستوى 5)") else state
        }
        if (node.isUpgrading) {
            return if (faction == Faction.PLAYER) state.copy(statusMessageAr = "الموقع قيد الترقية بالفعل") else state
        }
        // Only allow upgrading sites inside owned territory
        if (!state.kingdom(faction).containsPoint(node.tileX + 0.5f, node.tileY + 0.5f)) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "اشترِ الأرض المحيطة أولاً لترقية هذا الموقع")
            } else state
        }
        val nextDef = GameConfig.resourceSiteLevelDef(node.level + 1)
        val spent = trySpend(state, faction, nextDef.upgradeCost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لترقية موقع ${node.type.labelAr}")
        } else state

        val updatedNodes = spent.resourceNodes.map { n ->
            if (n.id == nodeId) n.copy(
                upgradeRemainingSec = nextDef.upgradeDurationSec,
                upgradeTotalSec = nextDef.upgradeDurationSec
            ) else n
        }
        return spent.copy(
            resourceNodes = updatedNodes,
            statusMessageAr = if (faction == Faction.PLAYER) {
                "بدأت ترقية ${siteNameAr(node.type)} إلى المستوى ${node.level + 1}"
            } else spent.statusMessageAr
        )
    }

    fun updateResourceNodes(state: GameState, dt: Float): GameState {
        var changed = false
        var message: String? = null
        val updated = state.resourceNodes.map { node ->
            var n = node
            // Timed upgrade progression
            if (n.upgradeRemainingSec > 0f) {
                val rem = (n.upgradeRemainingSec - dt).coerceAtLeast(0f)
                changed = true
                n = if (rem <= 0f) {
                    val newLvl = (n.level + 1).coerceAtMost(5)
                    message = "اكتملت ترقية ${siteNameAr(n.type)} إلى المستوى $newLvl"
                    n.copy(level = newLvl, upgradeRemainingSec = 0f, upgradeTotalSec = 0f)
                } else {
                    n.copy(upgradeRemainingSec = rem)
                }
            }
            // Timed forest replanting regeneration (only WOOD regenerates; minerals have finite reserves!)
            if (n.type == ResourceType.WOOD && n.remaining < n.maxAmount) {
                val rt = n.regenerationTimerSec + dt
                changed = true
                n = if (rt >= GameConfig.FOREST_REGEN_INTERVAL_SEC) {
                    val regenAmt = (GameConfig.FOREST_REGEN_AMOUNT * (1f + (n.level - 1) * 0.2f)).toInt()
                    n.copy(
                        remaining = (n.remaining + regenAmt).coerceAtMost(n.maxAmount),
                        regenerationTimerSec = 0f,
                        isDepleted = false
                    )
                } else {
                    n.copy(regenerationTimerSec = rt)
                }
            }
            n
        }
        return if (!changed) state
        else state.copy(resourceNodes = updated, statusMessageAr = message ?: state.statusMessageAr)
    }

    fun depleteNode(nodes: List<ResourceNode>, nodeId: String, take: Int): Pair<List<ResourceNode>, Int> {
        var taken = 0
        val updated = nodes.map { node ->
            if (node.id != nodeId) node
            else {
                taken = minOf(take, node.remaining).coerceAtLeast(0)
                val left = (node.remaining - taken).coerceAtLeast(0)
                val renewable = node.type == ResourceType.WOOD
                node.copy(
                    remaining = left,
                    isDepleted = !renewable && left <= 0
                )
            }
        }
        return updated to taken
    }

    fun nearestNode(nodes: List<ResourceNode>, type: ResourceType?, x: Float, y: Float): ResourceNode? {
        return nodes
            .filter { !it.isDepleted && it.remaining > 0 && (type == null || it.type == type) }
            .minByOrNull { val dx = it.tileX + 0.5f - x; val dy = it.tileY + 0.5f - y; dx * dx + dy * dy }
    }

    fun siteNameAr(type: ResourceType): String = when (type) {
        ResourceType.GOLD -> "منجم ذهب"
        ResourceType.IRON -> "منجم حديد"
        ResourceType.COPPER -> "منجم نحاس"
        ResourceType.COAL -> "منجم فحم"
        ResourceType.STONE -> "مقلع حجر"
        ResourceType.WOOD -> "مركز حطّابة"
        ResourceType.FOOD -> "حقل غذاء"
    }
}

fun GameState.withKingdom(kingdom: KingdomState): GameState =
    if (kingdom.faction == Faction.PLAYER) copy(playerKingdom = kingdom) else copy(enemyKingdom = kingdom)
