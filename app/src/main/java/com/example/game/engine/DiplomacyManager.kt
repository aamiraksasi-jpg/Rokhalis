package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BattleLogEntry
import com.example.game.model.DiplomaticRelation
import com.example.game.model.DiplomaticStance
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.MAIN_ENEMY_KINGDOM_ID
import com.example.game.model.PLAYER_KINGDOM_ID
import com.example.game.model.PeaceWarState
import com.example.game.model.effectiveKingdomId

/**
 * Laws of War & Diplomacy system governing relations between all kingdoms:
 * - Every kingdom can declare war on another kingdom.
 * - Neutral, ceasefire, and allied kingdoms/settlements are protected until war is declared.
 * - A kingdom cannot attack its own or allied settlements.
 * - Kingdoms can negotiate peace, establish timed ceasefires, or form temporary alliances against a shared enemy.
 */
class DiplomacyManager {

    fun initializeDefaultRelations(elapsedTime: Float = 0f): List<DiplomaticRelation> = listOf(
        // Main rival starts hostile to demonstrate active war pressure immediately
        DiplomaticRelation(PLAYER_KINGDOM_ID, MAIN_ENEMY_KINGDOM_ID, DiplomaticStance.WAR, updatedAt = elapsedTime),
        // Secondary enemy kingdoms start neutral toward the player (protected until war is declared)
        DiplomaticRelation(PLAYER_KINGDOM_ID, "kingdom_amber", DiplomaticStance.NEUTRAL, updatedAt = elapsedTime),
        DiplomaticRelation(PLAYER_KINGDOM_ID, "kingdom_violet", DiplomaticStance.NEUTRAL, updatedAt = elapsedTime),
        // Rival enemy kingdoms fight each other over settlements and resources
        DiplomaticRelation(MAIN_ENEMY_KINGDOM_ID, "kingdom_amber", DiplomaticStance.WAR, updatedAt = elapsedTime),
        DiplomaticRelation(MAIN_ENEMY_KINGDOM_ID, "kingdom_violet", DiplomaticStance.WAR, updatedAt = elapsedTime),
        DiplomaticRelation("kingdom_amber", "kingdom_violet", DiplomaticStance.WAR, updatedAt = elapsedTime)
    )

    fun kingdomNameAr(state: GameState, kingdomId: String): String = when (kingdomId) {
        PLAYER_KINGDOM_ID -> "مملكتك"
        else -> state.enemyProfile(kingdomId)?.nameAr ?: "مملكة معادية"
    }

    fun getRelation(state: GameState, kingdomA: String, kingdomB: String): DiplomaticRelation? {
        val a = kingdomA.ifEmpty { PLAYER_KINGDOM_ID }
        val b = kingdomB.ifEmpty { PLAYER_KINGDOM_ID }
        if (a == b) return null
        return state.diplomaticRelations.firstOrNull { it.matches(a, b) }
    }

    fun getStance(state: GameState, kingdomA: String, kingdomB: String): DiplomaticStance {
        val a = kingdomA.ifEmpty { PLAYER_KINGDOM_ID }
        val b = kingdomB.ifEmpty { PLAYER_KINGDOM_ID }
        if (a == b) return DiplomaticStance.ALLY
        val rel = state.diplomaticRelations.firstOrNull { it.matches(a, b) }
        if (rel != null) return rel.stance
        // Legacy save / empty relation list fallback
        return DiplomaticStance.WAR
    }

    /**
     * Checks hostility between two entities respecting declared wars, neutrality, ceasefires, and alliances.
     * Falls back to the legacy 4-arg rule when diplomaticRelations is empty (legacy saves/tests).
     */
    fun areHostile(
        state: GameState,
        aFaction: Faction,
        aKingdomId: String,
        bFaction: Faction,
        bKingdomId: String
    ): Boolean {
        val effA = effectiveKingdomId(aFaction, aKingdomId)
        val effB = effectiveKingdomId(bFaction, bKingdomId)
        if (effA == effB) return false
        if (state.diplomaticRelations.isEmpty()) {
            return com.example.game.model.areHostile(aFaction, aKingdomId, bFaction, bKingdomId)
        }
        return getStance(state, effA, effB) == DiplomaticStance.WAR
    }

    fun areAllied(state: GameState, kingdomA: String, kingdomB: String): Boolean {
        val a = kingdomA.ifEmpty { PLAYER_KINGDOM_ID }
        val b = kingdomB.ifEmpty { PLAYER_KINGDOM_ID }
        if (a == b) return true
        return getStance(state, a, b) == DiplomaticStance.ALLY
    }

    fun isProtectedFromAttacker(
        state: GameState,
        attackerFaction: Faction,
        attackerKingdomId: String,
        targetFaction: Faction,
        targetKingdomId: String
    ): Boolean {
        val effA = effectiveKingdomId(attackerFaction, attackerKingdomId)
        val effB = effectiveKingdomId(targetFaction, targetKingdomId)
        if (effA == effB) return true
        if (state.diplomaticRelations.isEmpty()) return false
        return getStance(state, effA, effB) != DiplomaticStance.WAR
    }

    fun declareWar(
        state: GameState,
        attackerKingdomId: String,
        targetKingdomId: String
    ): GameState {
        val a = attackerKingdomId.ifEmpty { PLAYER_KINGDOM_ID }
        val b = targetKingdomId.ifEmpty { MAIN_ENEMY_KINGDOM_ID }
        if (a == b) return state

        val current = getStance(state, a, b)
        if (current == DiplomaticStance.WAR) return state

        val updated = upsertRelation(
            state.diplomaticRelations,
            DiplomaticRelation(a, b, DiplomaticStance.WAR, updatedAt = state.elapsedTime)
        )
        val aName = kingdomNameAr(state, a)
        val bName = kingdomNameAr(state, b)
        val msg = if (a == PLAYER_KINGDOM_ID) {
            "تم إعلان الحرب على $bName! يمكنك الآن مهاجمة مستوطناتها وجنودها"
        } else if (b == PLAYER_KINGDOM_ID) {
            "تحذير: أعلنت $aName الحرب على مملكتك!"
        } else {
            "أعلنت $aName الحرب على $bName"
        }

        val anchor = focusPointForKingdom(state, b)
        var next = state.copy(
            diplomaticRelations = updated,
            statusMessageAr = msg
        )
        next = appendLog(next, msg, anchor.first, anchor.second, isCritical = (a == PLAYER_KINGDOM_ID || b == PLAYER_KINGDOM_ID))
        // Keep main kingdom peace/war status aligned when main rival declares war directly
        if ((a == PLAYER_KINGDOM_ID && b == MAIN_ENEMY_KINGDOM_ID) ||
            (b == PLAYER_KINGDOM_ID && a == MAIN_ENEMY_KINGDOM_ID)
        ) {
            next = next.copy(
                playerKingdom = next.playerKingdom.copy(
                    peaceWarState = PeaceWarState.WAR,
                    warDeclaredBySelf = a == PLAYER_KINGDOM_ID,
                    warStartedAt = if (next.playerKingdom.peaceWarState == PeaceWarState.PEACE) next.elapsedTime else next.playerKingdom.warStartedAt,
                    peaceReturnRequested = false
                ),
                enemyKingdom = next.enemyKingdom.copy(
                    peaceWarState = PeaceWarState.WAR,
                    warDeclaredBySelf = a == MAIN_ENEMY_KINGDOM_ID,
                    warStartedAt = if (next.enemyKingdom.peaceWarState == PeaceWarState.PEACE) next.elapsedTime else next.enemyKingdom.warStartedAt,
                    peaceReturnRequested = false
                )
            )
        }
        return next
    }

    fun negotiatePeace(state: GameState, kingdomA: String, kingdomB: String): GameState {
        val a = kingdomA.ifEmpty { PLAYER_KINGDOM_ID }
        val b = kingdomB.ifEmpty { MAIN_ENEMY_KINGDOM_ID }
        if (a == b) return state

        val updated = upsertRelation(
            state.diplomaticRelations,
            DiplomaticRelation(a, b, DiplomaticStance.NEUTRAL, updatedAt = state.elapsedTime)
        )
        val msg = "تم توقيع اتفاق سلام وحياد بين ${kingdomNameAr(state, a)} و${kingdomNameAr(state, b)}"
        val anchor = focusPointForKingdom(state, b)
        var next = state.copy(
            diplomaticRelations = updated,
            statusMessageAr = msg
        )
        next = appendLog(next, msg, anchor.first, anchor.second, isCritical = false)
        return next
    }

    fun establishCeasefire(
        state: GameState,
        kingdomA: String,
        kingdomB: String,
        durationSec: Float = GameConfig.CEASEFIRE_DURATION_SEC
    ): GameState {
        val a = kingdomA.ifEmpty { PLAYER_KINGDOM_ID }
        val b = kingdomB.ifEmpty { MAIN_ENEMY_KINGDOM_ID }
        if (a == b) return state

        val updated = upsertRelation(
            state.diplomaticRelations,
            DiplomaticRelation(
                kingdomA = a,
                kingdomB = b,
                stance = DiplomaticStance.CEASEFIRE,
                updatedAt = state.elapsedTime,
                ceasefireUntil = state.elapsedTime + durationSec
            )
        )
        val msg = "تمت هدنة مؤقتة مع ${kingdomNameAr(state, if (a == PLAYER_KINGDOM_ID) b else a)} لمدة ${durationSec.toInt()} ثانية"
        val anchor = focusPointForKingdom(state, b)
        var next = state.copy(
            diplomaticRelations = updated,
            statusMessageAr = msg
        )
        next = appendLog(next, msg, anchor.first, anchor.second, isCritical = false)
        return next
    }

    fun formTemporaryAlliance(
        state: GameState,
        kingdomA: String,
        kingdomB: String,
        sharedEnemyId: String,
        durationSec: Float = GameConfig.ALLIANCE_DURATION_SEC
    ): GameState {
        val a = kingdomA.ifEmpty { PLAYER_KINGDOM_ID }
        val b = kingdomB.ifEmpty { MAIN_ENEMY_KINGDOM_ID }
        if (a == b || sharedEnemyId == a || sharedEnemyId == b) return state

        val updated = upsertRelation(
            state.diplomaticRelations,
            DiplomaticRelation(
                kingdomA = a,
                kingdomB = b,
                stance = DiplomaticStance.ALLY,
                updatedAt = state.elapsedTime,
                allianceUntil = state.elapsedTime + durationSec,
                sharedEnemyId = sharedEnemyId
            )
        )
        val enemyName = kingdomNameAr(state, sharedEnemyId)
        val msg = "تم تشكيل تحالف مؤقت بين ${kingdomNameAr(state, a)} و${kingdomNameAr(state, b)} ضد $enemyName (${durationSec.toInt()}ث)"
        val anchor = focusPointForKingdom(state, b)
        var next = state.copy(
            diplomaticRelations = updated,
            statusMessageAr = msg
        )
        next = appendLog(next, msg, anchor.first, anchor.second, isCritical = (a == PLAYER_KINGDOM_ID || b == PLAYER_KINGDOM_ID))
        return next
    }

    fun updateRelations(state: GameState): GameState {
        if (state.diplomaticRelations.isEmpty()) return state
        var changed = false
        val logs = mutableListOf<String>()
        val updated = state.diplomaticRelations.map { rel ->
            val aDefeated = state.enemyProfile(rel.kingdomA)?.defeated == true
            val bDefeated = state.enemyProfile(rel.kingdomB)?.defeated == true
            val enemyDefeated = rel.sharedEnemyId != null && state.enemyProfile(rel.sharedEnemyId)?.defeated == true

            when {
                rel.stance == DiplomaticStance.CEASEFIRE && rel.ceasefireUntil > 0f && state.elapsedTime >= rel.ceasefireUntil -> {
                    changed = true
                    logs.add("انتهت مدة الهدنة بين ${kingdomNameAr(state, rel.kingdomA)} و${kingdomNameAr(state, rel.kingdomB)}")
                    rel.copy(stance = DiplomaticStance.NEUTRAL, ceasefireUntil = 0f, updatedAt = state.elapsedTime)
                }
                rel.stance == DiplomaticStance.ALLY && (
                    (rel.allianceUntil > 0f && state.elapsedTime >= rel.allianceUntil) || aDefeated || bDefeated || enemyDefeated
                    ) -> {
                    changed = true
                    logs.add("انتهى التحالف المؤقت بين ${kingdomNameAr(state, rel.kingdomA)} و${kingdomNameAr(state, rel.kingdomB)}")
                    rel.copy(stance = DiplomaticStance.NEUTRAL, allianceUntil = 0f, sharedEnemyId = null, updatedAt = state.elapsedTime)
                }
                else -> rel
            }
        }
        if (!changed) return state
        var next = state.copy(diplomaticRelations = updated)
        logs.forEach { entry ->
            next = appendLog(next, entry, state.playerKingdom.territory.centerX, state.playerKingdom.territory.centerY, false)
        }
        return next
    }

    private fun upsertRelation(
        list: List<DiplomaticRelation>,
        rel: DiplomaticRelation
    ): List<DiplomaticRelation> {
        val idx = list.indexOfFirst { it.matches(rel.kingdomA, rel.kingdomB) }
        return if (idx >= 0) {
            list.toMutableList().apply { this[idx] = rel }
        } else {
            list + rel
        }
    }

    private fun focusPointForKingdom(state: GameState, kingdomId: String): Pair<Float, Float> {
        if (kingdomId == PLAYER_KINGDOM_ID) {
            return state.playerKingdom.territory.centerX to state.playerKingdom.territory.centerY
        }
        val stl = state.enemyKingdom.settlements.firstOrNull { it.effectiveKingdomId == kingdomId }
        if (stl != null) return stl.baseTerritory.centerX to stl.baseTerritory.centerY
        val profile = state.enemyProfile(kingdomId)
        return (profile?.capitalCenterX ?: state.enemyKingdom.territory.centerX) to
            (profile?.capitalCenterY ?: state.enemyKingdom.territory.centerY)
    }

    private fun appendLog(
        state: GameState,
        messageAr: String,
        worldX: Float,
        worldY: Float,
        isCritical: Boolean
    ): GameState {
        val seq = state.nextEntitySeq
        val entry = BattleLogEntry(
            id = "log_$seq",
            messageAr = messageAr,
            timestamp = state.elapsedTime,
            worldX = worldX,
            worldY = worldY,
            isCritical = isCritical
        )
        return state.copy(
            battleLog = (listOf(entry) + state.battleLog).take(GameConfig.MAX_BATTLE_LOG),
            nextEntitySeq = seq + 1
        )
    }
}
