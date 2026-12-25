package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.ResearchType

class ResearchManager(
    private val resourceManager: ResourceManager
) {

    fun performResearch(state: GameState, faction: Faction, type: ResearchType): GameState {
        val def = GameConfig.RESEARCH_DEFS[type] ?: return state
        val kingdom = state.kingdom(faction)
        val currentLevel = kingdom.researchLevel(type)
        if (currentLevel >= def.maxLevel) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "تم الوصول إلى الحد الأقصى لبحث ${type.labelAr}")
            } else state
        }

        // Roc upgrades require a completed Roc Nest
        if (type.category == com.example.game.model.ResearchCategory.ROC) {
            val hasNest = state.buildings.any { it.faction == faction && it.type == BuildingType.ROC_NEST && it.isComplete }
            if (!hasNest) {
                return if (faction == Faction.PLAYER) {
                    state.copy(statusMessageAr = "يجب بناء عش الرخ لترقية قدرات الطائر")
                } else state
            }
        }

        val cost = GameConfig.researchCost(type, currentLevel)
        val spent = resourceManager.trySpend(state, faction, cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لبحث ${type.labelAr}")
        } else state

        val newLevels = spent.kingdom(faction).researchLevels + (type to (currentLevel + 1))
        var next = spent.withKingdom(spent.kingdom(faction).copy(researchLevels = newLevels))

        // Sync Roc upgrade levels immediately with gameplay stats!
        val roc = next.roc(faction)
        val upgradedRoc = when (type) {
            ResearchType.ROC_FLIGHT_SPEED -> roc.copy(speedLevel = (currentLevel + 2).coerceAtMost(5))
            ResearchType.ROC_CAPACITY -> roc.copy(capacityLevel = (currentLevel + 2).coerceAtMost(5))
            ResearchType.ROC_VISION -> roc.copy(visionLevel = (currentLevel + 2).coerceAtMost(5))
            ResearchType.ROC_DEPLOY_SPEED -> roc.copy(deploySpeedLevel = (currentLevel + 2).coerceAtMost(5))
            else -> roc
        }
        next = if (faction == Faction.PLAYER) next.copy(playerRoc = upgradedRoc) else next.copy(enemyRoc = upgradedRoc)

        return if (faction == Faction.PLAYER) {
            next.copy(statusMessageAr = "تم تطوير ${type.labelAr} إلى المستوى ${currentLevel + 1}")
        } else next
    }
}
