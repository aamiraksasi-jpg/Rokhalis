package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.KingdomState
import com.example.game.model.PeaceWarState
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity

class PeaceWarManager(
    private val territoryManager: TerritoryManager,
    private val diplomacyManager: DiplomacyManager = DiplomacyManager()
) {

    /**
     * Fundamental Kingdom Protection Rules:
     * 1) Main kingdoms (core territory + purchased adjacent land) are fully protected in PEACE.
     * 2) Enemies may ALWAYS observe/scout a protected kingdom, but CANNOT attack its buildings,
     *    walls, gates, towers, workers, or soldiers, nor invade inside its borders.
     * 3) External SETTLEMENTS do NOT receive absolute kingdom protection — they rely on walls,
     *    gates, towers, and military garrisons, and can be attacked/conquered during operations.
     * 4) In WAR, RETURNING_TO_PEACE, or after DEFEAT, kingdom protection is disabled.
     */
    fun isBuildingProtected(state: GameState, target: Building): Boolean {
        val k = state.kingdom(target.faction)
        if (k.defeated) return false
        return k.peaceWarState == PeaceWarState.PEACE &&
            territoryManager.isInsideMainKingdom(state, target.faction, target.centerX, target.centerY)
    }

    fun isUnitProtected(state: GameState, target: UnitEntity): Boolean {
        if (target.activity == UnitActivity.LOADED_IN_ROC) return true
        val k = state.kingdom(target.faction)
        if (k.defeated) return false
        return k.peaceWarState == PeaceWarState.PEACE &&
            territoryManager.isInsideMainKingdom(state, target.faction, target.x, target.y)
    }

    fun isBuildingProtectedByDiplomacy(
        state: GameState,
        attackerFaction: Faction,
        attackerKingdomId: String,
        target: Building
    ): Boolean {
        if (isBuildingProtected(state, target)) return true
        return diplomacyManager.isProtectedFromAttacker(
            state,
            attackerFaction,
            attackerKingdomId,
            target.faction,
            target.ownerKingdomId
        )
    }

    fun isUnitProtectedByDiplomacy(
        state: GameState,
        attackerFaction: Faction,
        attackerKingdomId: String,
        target: UnitEntity
    ): Boolean {
        if (isUnitProtected(state, target)) return true
        return diplomacyManager.isProtectedFromAttacker(
            state,
            attackerFaction,
            attackerKingdomId,
            target.faction,
            target.ownerKingdomId
        )
    }

    fun isKingdomExposed(state: GameState, faction: Faction): Boolean {
        val k = state.kingdom(faction)
        return !k.defeated && k.peaceWarState != PeaceWarState.PEACE
    }

    /**
     * Automatically disables protection for a single kingdom when it sends its army outside
     * its own territory (main kingdom + owned settlements) for an offensive operation.
     * A peaceful defending kingdom stays protected until it also commits an offensive or war is declared.
     */
    fun exposeKingdomForOffensive(state: GameState, faction: Faction): GameState {
        val k = state.kingdom(faction)
        if (k.defeated || k.peaceWarState == PeaceWarState.WAR) return state
        val updated = k.copy(
            peaceWarState = PeaceWarState.WAR,
            warDeclaredBySelf = true,
            warStartedAt = state.elapsedTime,
            peaceReturnRequested = false
        )
        val msg = if (faction == Faction.PLAYER) {
            "تحذير: مملكتك مكشوفة للهجوم الآن! تم تعطيل الحماية بسبب خروج الجيش"
        } else {
            "تحذير: خرج جيش المملكة المعادية للهجوم — مملكتها مكشوفة الآن!"
        }
        return state.withKingdom(updated).copy(statusMessageAr = msg)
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
            "تحذير: تم إعلان الحرب! مملكتك والمملكة المعادية مكشوفتان للهجوم الآن"
        } else {
            "تحذير: أعلن العدو الحرب! استعد للدفاع عن مملكتك"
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
                append("عودة للحماية: ")
                if (outside > 0) append("أعد $outside وحدة خارج الحدود")
                if (outside > 0 && cooldown > 0) append(" • ")
                if (cooldown > 0) append("انتظار ${cooldown}ث")
                if (outside == 0 && cooldown == 0) {
                    if (hasActiveCombat(next, faction)) append("القتال لا يزال نشطاً")
                    else append("جاري استعادة الحماية...")
                }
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

    /**
     * Counts surviving military units deployed outside own territory (main kingdom + owned settlements).
     * Garrisons inside owned settlements do NOT expose the main kingdom; an empty scouting Roc also does NOT.
     */
    fun countDeployedUnitsOutside(state: GameState, faction: Faction): Int {
        val roc = state.roc(faction)
        val loadedCount = roc.loadedUnitIds.size
        val outsideOnGround = state.units.count { u ->
            u.faction == faction &&
                u.type.isMilitary &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                !territoryManager.isInsideKingdom(state, faction, u.x, u.y)
        }
        val rocOutsideWithArmy = loadedCount > 0 && !territoryManager.isInsideKingdom(state, faction, roc.x, roc.y)
        return outsideOnGround + (if (rocOutsideWithArmy) loadedCount else 0)
    }

    /**
     * Returns true if active combat is still happening involving this kingdom
     * (in-flight projectiles, actively attacking units, or hostile invaders inside the main kingdom).
     */
    fun hasActiveCombat(state: GameState, faction: Faction): Boolean {
        val enemyFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val hasProjectiles = state.projectiles.any { it.faction == faction || it.faction == enemyFaction }
        if (hasProjectiles) return true
        val hasInvaders = state.units.any { u ->
            u.faction == enemyFaction &&
                u.type.isMilitary &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                territoryManager.isInsideMainKingdom(state, faction, u.x, u.y)
        }
        if (hasInvaders) return true
        return state.units.any { u ->
            u.faction == faction &&
                u.type.isMilitary &&
                u.activity == UnitActivity.ATTACKING
        }
    }

    fun updateStates(state: GameState): GameState {
        var next = state
        next = updateSingleKingdom(next, Faction.PLAYER)
        next = updateSingleKingdom(next, Faction.ENEMY)
        return next
    }

    private fun updateSingleKingdom(state: GameState, faction: Faction): GameState {
        val k = state.kingdom(faction)
        if (k.defeated) return state

        // 1. Auto-WAR activation when a PEACE-protected kingdom sends its army outside territory
        if (k.peaceWarState == PeaceWarState.PEACE) {
            val outsideUnits = countDeployedUnitsOutside(state, faction)
            if (outsideUnits > 0) {
                return exposeKingdomForOffensive(state, faction)
            }
            return state
        }

        // 2. Restore protection ONLY when ALL surviving deployed troops return, ALL combat ends,
        //    no enemy invaders remain inside the main kingdom, and cooldown expires.
        if (k.peaceWarState == PeaceWarState.RETURNING_TO_PEACE) {
            val cooldownDone = remainingPeaceCooldownSec(state, faction) <= 0f
            val outsideUnits = countDeployedUnitsOutside(state, faction)
            val combatActive = hasActiveCombat(state, faction)
            if (cooldownDone && outsideUnits == 0 && !combatActive) {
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
                        countDeployedUnitsOutside(state, otherFaction) == 0 &&
                        !hasActiveCombat(state, otherFaction)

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
                    "تم استعادة السلام والحماية الكاملة لمملكتك"
                } else state.statusMessageAr
                return updated.copy(statusMessageAr = msg)
            }
        }
        return state
    }

    /**
     * Records live combat activity and prevents protection exploits by resetting the cooldown
     * and keeping any RETURNING_TO_PEACE kingdom back in WAR while combat is ongoing.
     */
    fun recordCombat(state: GameState, faction: Faction): GameState {
        val k = state.kingdom(faction)
        val nextPeaceState = if (k.peaceWarState == PeaceWarState.RETURNING_TO_PEACE) {
            PeaceWarState.WAR
        } else {
            k.peaceWarState
        }
        val updated = k.copy(
            lastCombatTime = state.elapsedTime,
            peaceWarState = nextPeaceState,
            peaceReturnRequested = if (nextPeaceState == PeaceWarState.WAR) false else k.peaceReturnRequested
        )
        return state.withKingdom(updated)
    }
}
