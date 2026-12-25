package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.KingdomState
import com.example.game.model.PeaceWarState
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity

class PeaceWarManager(private val territoryManager: TerritoryManager) {

    /**
     * Peace Protection Rule:
     * Enemies can ALWAYS observe (vision is unaffected).
     * Enemies CANNOT attack or damage buildings or units inside a kingdom whose state is PEACE.
     * In WAR or RETURNING_TO_PEACE, the kingdom and its deployed troops are vulnerable.
     */
    fun isBuildingProtected(state: GameState, target: Building): Boolean {
        val k = state.kingdom(target.faction)
        if (k.defeated) return false
        return k.peaceWarState == PeaceWarState.PEACE &&
            territoryManager.isInsideKingdom(state, target.faction, target.centerX, target.centerY)
    }

    fun isUnitProtected(state: GameState, target: UnitEntity): Boolean {
        if (target.activity == UnitActivity.LOADED_IN_ROC) return true
        val k = state.kingdom(target.faction)
        if (k.defeated) return false
        return k.peaceWarState == PeaceWarState.PEACE &&
            territoryManager.isInsideKingdom(state, target.faction, target.x, target.y)
    }

    fun declareWar(state: GameState, attacker: Faction): GameState {
        val defender = if (attacker == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val pK = state.playerKingdom.copy(
            peaceWarState = PeaceWarState.WAR,
            warDeclaredBySelf = attacker == Faction.PLAYER,
            peaceReturnRequested = false
        )
        val eK = state.enemyKingdom.copy(
            peaceWarState = PeaceWarState.WAR,
            warDeclaredBySelf = attacker == Faction.ENEMY,
            peaceReturnRequested = false
        )
        val msg = if (attacker == Faction.PLAYER) {
            "أعلنت الحرب! المملكة الآن مكشوفة للهجوم"
        } else {
            "أعلن العدو الحرب! استعد للدفاع عن مملكتك"
        }
        return state.copy(
            playerKingdom = pK,
            enemyKingdom = eK,
            statusMessageAr = msg
        )
    }

    fun requestReturnToPeace(state: GameState, faction: Faction): GameState {
        val k = state.kingdom(faction)
        if (k.peaceWarState == PeaceWarState.PEACE) return state
        val updated = k.copy(
            peaceWarState = PeaceWarState.RETURNING_TO_PEACE,
            peaceReturnRequested = true
        )
        val msg = if (faction == Faction.PLAYER) {
            "جاري العودة للسلام: أعد جميع قواتك داخل حدود المملكة وتوقف عن القتال"
        } else state.statusMessageAr
        return state.withKingdom(updated).copy(statusMessageAr = msg)
    }

    fun countDeployedUnitsOutside(state: GameState, faction: Faction): Int {
        val roc = state.roc(faction)
        val loadedCount = roc.loadedUnitIds.size
        val outsideOnGround = state.units.count { u ->
            u.faction == faction &&
                u.type.isMilitary &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                !territoryManager.isInsideKingdom(state, faction, u.x, u.y)
        }
        return outsideOnGround + (if (!territoryManager.isInsideKingdom(state, faction, roc.x, roc.y) && loadedCount > 0) loadedCount else 0)
    }

    fun updateStates(state: GameState): GameState {
        var next = state
        next = updateSingleKingdom(next, Faction.PLAYER)
        next = updateSingleKingdom(next, Faction.ENEMY)
        return next
    }

    private fun updateSingleKingdom(state: GameState, faction: Faction): GameState {
        val k = state.kingdom(faction)
        if (k.defeated || k.peaceWarState == PeaceWarState.PEACE) return state

        // Peace can ONLY be restored if:
        // 1) Peace return was requested (war ended)
        // 2) No combat has occurred recently
        // 3) ZERO surviving military units remain outside kingdom boundaries (or loaded outside)
        if (k.peaceWarState == PeaceWarState.RETURNING_TO_PEACE) {
            val noRecentCombat = (state.elapsedTime - k.lastCombatTime) >= GameConfig.PEACE_COMBAT_COOLDOWN_SEC
            val outsideUnits = countDeployedUnitsOutside(state, faction)
            if (noRecentCombat && outsideUnits == 0) {
                val restored: KingdomState = k.copy(
                    peaceWarState = PeaceWarState.PEACE,
                    peaceReturnRequested = false,
                    warDeclaredBySelf = false
                )
                val otherFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
                val otherK = state.kingdom(otherFaction)
                val shouldAlsoRestoreOther =
                    otherK.peaceWarState != PeaceWarState.PEACE &&
                        (state.elapsedTime - otherK.lastCombatTime) >= GameConfig.PEACE_COMBAT_COOLDOWN_SEC &&
                        countDeployedUnitsOutside(state, otherFaction) == 0

                var updated = state.withKingdom(restored)
                if (shouldAlsoRestoreOther) {
                    updated = updated.withKingdom(
                        otherK.copy(
                            peaceWarState = PeaceWarState.PEACE,
                            peaceReturnRequested = false,
                            warDeclaredBySelf = false
                        )
                    )
                }
                val msg = if (faction == Faction.PLAYER) {
                    "تم استعادة السلام والحماية الإقليمية للمملكة"
                } else state.statusMessageAr
                return updated.copy(statusMessageAr = msg)
            }
        }
        return state
    }

    fun recordCombat(state: GameState, faction: Faction): GameState {
        val k = state.kingdom(faction)
        val updated = k.copy(lastCombatTime = state.elapsedTime)
        return state.withKingdom(updated)
    }
}
