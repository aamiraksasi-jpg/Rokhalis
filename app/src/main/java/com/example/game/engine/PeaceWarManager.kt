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
     * In WAR, RETURNING_TO_PEACE, or after DEFEAT, protection is disabled.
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

    fun declareWar(
        state: GameState,
        attacker: Faction,
        targetFaction: Faction = if (attacker == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
    ): GameState {
        if (attacker == targetFaction) return state
        val targetK = state.kingdom(targetFaction)
        if (targetK.defeated) {
            return if (attacker == Faction.PLAYER) {
                state.copy(statusMessageAr = "تمت هزيمة هذه المملكة بالفعل")
            } else state
        }
        val pK = state.playerKingdom.copy(
            peaceWarState = PeaceWarState.WAR,
            warDeclaredBySelf = attacker == Faction.PLAYER,
            warStartedAt = state.elapsedTime,
            peaceReturnRequested = false
        )
        val eK = state.enemyKingdom.copy(
            peaceWarState = PeaceWarState.WAR,
            warDeclaredBySelf = attacker == Faction.ENEMY,
            warStartedAt = state.elapsedTime,
            peaceReturnRequested = false
        )
        val msg = if (attacker == Faction.PLAYER) {
            "تم إعلان الحرب ضد المملكة المعادية! الحماية معطّلة الآن"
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
        if (k.defeated || k.peaceWarState == PeaceWarState.PEACE) return state
        val updated = k.copy(
            peaceWarState = PeaceWarState.RETURNING_TO_PEACE,
            peaceReturnRequested = true
        )
        val next = state.withKingdom(updated)
        val outside = countDeployedUnitsOutside(next, faction)
        val cooldown = remainingPeaceCooldownSec(next, faction).toInt()
        val msg = if (faction == Faction.PLAYER) {
            buildString {
                append("عودة للسلام: ")
                if (outside > 0) append("أعد $outside وحدة خارج الحدود")
                if (outside > 0 && cooldown > 0) append(" • ")
                if (cooldown > 0) append("مهلة الانتظار ${cooldown}ث")
                if (outside == 0 && cooldown == 0) append("جاري استعادة الحماية...")
            }
        } else next.statusMessageAr
        return next.copy(statusMessageAr = msg)
    }

    fun remainingPeaceCooldownSec(state: GameState, faction: Faction): Float {
        val k = state.kingdom(faction)
        if (k.peaceWarState == PeaceWarState.PEACE || k.defeated) return 0f
        val combatRem = (GameConfig.PEACE_COMBAT_COOLDOWN_SEC - (state.elapsedTime - k.lastCombatTime)).coerceAtLeast(0f)
        val minWarRem = (GameConfig.MIN_WAR_DURATION_SEC - (state.elapsedTime - k.warStartedAt)).coerceAtLeast(0f)
        return maxOf(combatRem, minWarRem)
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
        // 1) Peace return was explicitly requested
        // 2) Minimum war duration has passed (prevents instant declare-war/peace exploitation)
        // 3) No combat has occurred within PEACE_COMBAT_COOLDOWN_SEC
        // 4) ZERO surviving military units remain outside kingdom boundaries (or loaded outside)
        if (k.peaceWarState == PeaceWarState.RETURNING_TO_PEACE) {
            val cooldownDone = remainingPeaceCooldownSec(state, faction) <= 0f
            val outsideUnits = countDeployedUnitsOutside(state, faction)
            if (cooldownDone && outsideUnits == 0) {
                val restored: KingdomState = k.copy(
                    peaceWarState = PeaceWarState.PEACE,
                    peaceReturnRequested = false,
                    warDeclaredBySelf = false
                )
                val otherFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
                val otherK = state.kingdom(otherFaction)
                val shouldAlsoRestoreOther =
                    !otherK.defeated &&
                        otherK.peaceWarState != PeaceWarState.PEACE &&
                        remainingPeaceCooldownSec(state, otherFaction) <= 0f &&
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
