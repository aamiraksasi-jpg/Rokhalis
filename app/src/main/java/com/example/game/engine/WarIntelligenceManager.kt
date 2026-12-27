package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BattleLogEntry
import com.example.game.model.DetectedEnemyIntel
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.GameState
import com.example.game.model.PLAYER_KINGDOM_ID
import com.example.game.model.UnitActivity
import com.example.game.model.Vec2
import com.example.game.model.WarAlert
import com.example.game.model.WarAlertType
import com.example.game.model.WarPhase
import kotlin.math.hypot

/**
 * Fog-of-war-aware military intelligence and Arabic early warning system.
 * Enemy war preparations and troop movements are detected ONLY when tiles are FogState.VISIBLE
 * (revealed by player watchtowers, borders, scouts/units, or the reconnaissance Eagle/Roc).
 */
class WarIntelligenceManager(
    private val diplomacyManager: DiplomacyManager = DiplomacyManager()
) {

    fun emitAlert(
        state: GameState,
        type: WarAlertType,
        messageAr: String,
        kingdomId: String? = null,
        settlementId: String? = null,
        x: Float,
        y: Float
    ): GameState {
        // Deduplicate & throttle repeated alerts of the same type/kingdom/settlement inside window
        val duplicate = state.warAlerts.any { existing ->
            existing.type == type &&
                existing.kingdomId == kingdomId &&
                existing.settlementId == settlementId &&
                (state.elapsedTime - existing.timestamp) < GameConfig.ALERT_DEDUP_WINDOW_SEC
        }
        if (duplicate) return state

        val seq = state.nextEntitySeq
        val alert = WarAlert(
            id = "alert_$seq",
            type = type,
            messageAr = messageAr,
            kingdomId = kingdomId,
            settlementId = settlementId,
            worldX = x,
            worldY = y,
            timestamp = state.elapsedTime,
            isActive = true
        )
        val logEntry = BattleLogEntry(
            id = "log_${seq + 1}",
            messageAr = messageAr,
            timestamp = state.elapsedTime,
            worldX = x,
            worldY = y,
            isCritical = type.severity >= 3
        )
        return state.copy(
            warAlerts = (listOf(alert) + state.warAlerts).take(GameConfig.MAX_WAR_ALERTS),
            battleLog = (listOf(logEntry) + state.battleLog).take(GameConfig.MAX_BATTLE_LOG),
            nextEntitySeq = seq + 2,
            statusMessageAr = if (type.severity >= 3) messageAr else state.statusMessageAr
        )
    }

    fun appendBattleLog(
        state: GameState,
        messageAr: String,
        x: Float,
        y: Float,
        isCritical: Boolean = false
    ): GameState {
        val seq = state.nextEntitySeq
        val entry = BattleLogEntry(
            id = "log_$seq",
            messageAr = messageAr,
            timestamp = state.elapsedTime,
            worldX = x,
            worldY = y,
            isCritical = isCritical
        )
        return state.copy(
            battleLog = (listOf(entry) + state.battleLog).take(GameConfig.MAX_BATTLE_LOG),
            nextEntitySeq = seq + 1
        )
    }

    /**
     * Scans ONLY FogState.VISIBLE tiles (never leaks hidden fog-of-war enemy preparations).
     * Updates detectedIntel, threatenedSettlementIds, activeBattlePoints, and emits deduplicated alerts.
     */
    fun updateIntelligence(state: GameState, chunks: ChunkManager): GameState {
        var next = state
        val now = state.elapsedTime
        val visibleHostileUnits = state.units.filter { u ->
            u.faction == Faction.ENEMY &&
                u.type.isMilitary &&
                u.hp > 0f &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                diplomacyManager.areHostile(state, Faction.PLAYER, PLAYER_KINGDOM_ID, u.faction, u.ownerKingdomId) &&
                isTileVisible(chunks, u.x, u.y)
        }

        // Update intel ONLY for enemy kingdoms that currently have visible units or buildings
        val intelMap = state.detectedIntel
            .filter { (now - it.lastSeenAt) <= GameConfig.INTEL_STALE_SEC }
            .associateBy { it.kingdomId }
            .toMutableMap()

        for (profile in state.enemyKingdomProfiles.filter { !it.defeated }) {
            val kId = profile.id
            val visibleSoldiers = visibleHostileUnits.filter { it.effectiveKingdomId == kId }
            val visibleBuildings = state.buildings.filter {
                it.effectiveKingdomId == kId && it.hp > 0f && isTileVisible(chunks, it.centerX, it.centerY)
            }
            if (visibleSoldiers.isEmpty() && visibleBuildings.isEmpty()) continue

            val sampleX = visibleSoldiers.firstOrNull()?.x ?: visibleBuildings.first().centerX
            val sampleY = visibleSoldiers.firstOrNull()?.y ?: visibleBuildings.first().centerY
            val isMoving = visibleSoldiers.any {
                it.activity == UnitActivity.MOVING || it.activity == UnitActivity.ATTACKING || it.activity == UnitActivity.RETREATING
            }
            intelMap[kId] = DetectedEnemyIntel(
                kingdomId = kId,
                lastSeenAt = now,
                lastSeenX = sampleX,
                lastSeenY = sampleY,
                observedPhase = profile.warPhase,
                observedForceCount = visibleSoldiers.size,
                targetSettlementId = profile.targetSettlementId,
                isActiveMovement = isMoving
            )

            // Emit phase-based alerts ONLY when visibly observed inside revealed fog of war
            val isHostileToPlayer = diplomacyManager.areHostile(state, Faction.PLAYER, PLAYER_KINGDOM_ID, Faction.ENEMY, kId)
            if (!isHostileToPlayer) continue

            val kName = profile.nameAr
            val targetPlayerStl = profile.targetSettlementId?.let { tid ->
                state.playerKingdom.settlements.find { it.id == tid }
            }
            val isReclaimTarget = targetPlayerStl?.originalKingdomId == kId

            when (profile.warPhase) {
                WarPhase.MILITARY_PREPARATION -> {
                    if (isReclaimTarget) {
                        next = emitAlert(
                            next,
                            WarAlertType.PREPARING_RECLAIM,
                            "${WarAlertType.PREPARING_RECLAIM.titleAr}: $kName تستهدف ${targetPlayerStl.nameAr}",
                            kingdomId = kId,
                            settlementId = targetPlayerStl.id,
                            x = sampleX,
                            y = sampleY
                        )
                    } else if (visibleSoldiers.isNotEmpty() || visibleBuildings.isNotEmpty()) {
                        next = emitAlert(
                            next,
                            WarAlertType.PREPARING_WAR,
                            "${WarAlertType.PREPARING_WAR.titleAr}: $kName تعزز قواتها ومواردها",
                            kingdomId = kId,
                            x = sampleX,
                            y = sampleY
                        )
                    }
                }
                WarPhase.MOBILIZATION -> {
                    if (visibleSoldiers.isNotEmpty()) {
                        next = emitAlert(
                            next,
                            WarAlertType.MOBILIZING_FORCES,
                            "${WarAlertType.MOBILIZING_FORCES.titleAr}: رُصدت ${visibleSoldiers.size} وحدة من $kName",
                            kingdomId = kId,
                            settlementId = targetPlayerStl?.id,
                            x = sampleX,
                            y = sampleY
                        )
                    }
                }
                WarPhase.ADVANCE -> {
                    if (visibleSoldiers.isNotEmpty()) {
                        val destMsg = targetPlayerStl?.let { " نحو ${it.nameAr}" } ?: ""
                        next = emitAlert(
                            next,
                            WarAlertType.ARMY_ADVANCING,
                            "${WarAlertType.ARMY_ADVANCING.titleAr}: $kName$destMsg",
                            kingdomId = kId,
                            settlementId = targetPlayerStl?.id,
                            x = sampleX,
                            y = sampleY
                        )
                    }
                }
                WarPhase.RETREAT -> {
                    if (visibleSoldiers.isNotEmpty()) {
                        next = emitAlert(
                            next,
                            WarAlertType.ENEMY_RETREATING,
                            "${WarAlertType.ENEMY_RETREATING.titleAr}: انسحاب قوات $kName",
                            kingdomId = kId,
                            settlementId = targetPlayerStl?.id,
                            x = sampleX,
                            y = sampleY
                        )
                    }
                }
                else -> Unit
            }

            // Detect visible hostile cluster even if enemy phase wasn't explicitly set yet
            if (visibleSoldiers.size >= 3 && profile.warPhase == WarPhase.PEACE) {
                next = emitAlert(
                    next,
                    WarAlertType.MOBILIZING_FORCES,
                    "${WarAlertType.MOBILIZING_FORCES.titleAr}: تجمع ${visibleSoldiers.size} مقاتلين من $kName",
                    kingdomId = kId,
                    x = sampleX,
                    y = sampleY
                )
            }
        }

        // Border movement detection around player main kingdom and settlements
        val mainHome = state.playerKingdom.territory
        val nearMain = visibleHostileUnits.firstOrNull { u ->
            hypot(u.x - mainHome.centerX, u.y - mainHome.centerY) <= mainHome.radius + GameConfig.BORDER_WARNING_BUFFER
        }
        if (nearMain != null) {
            val kName = diplomacyManager.kingdomNameAr(state, nearMain.effectiveKingdomId)
            next = emitAlert(
                next,
                WarAlertType.BORDER_MOVEMENT,
                "${WarAlertType.BORDER_MOVEMENT.titleAr}: قوات $kName قرب المملكة الرئيسية",
                kingdomId = nearMain.effectiveKingdomId,
                x = nearMain.x,
                y = nearMain.y
            )
        }

        // Threatened settlements & siege detection (includes tower detection radius)
        val threatenedIds = mutableListOf<String>()
        for (stl in state.playerKingdom.settlements) {
            val sx = stl.baseTerritory.centerX
            val sy = stl.baseTerritory.centerY
            val maxAlertRadius = maxOf(
                stl.baseTerritory.radius + GameConfig.BORDER_WARNING_BUFFER,
                GameConfig.TOWER_DETECTION_RADIUS
            )
            val nearEnemies = visibleHostileUnits.filter { u ->
                hypot(u.x - sx, u.y - sy) <= maxAlertRadius
            }
            val recentDamage = state.buildings.any { b ->
                b.faction == Faction.PLAYER &&
                    stl.containsPoint(b.centerX, b.centerY) &&
                    (now - b.lastCombatTime) < 6f
            }
            if (nearEnemies.isNotEmpty() || recentDamage) {
                threatenedIds.add(stl.id)
                val attacker = nearEnemies.firstOrNull()
                if (attacker != null) {
                    val kName = diplomacyManager.kingdomNameAr(state, attacker.effectiveKingdomId)
                    if (nearEnemies.size >= GameConfig.SIEGE_ENEMY_THRESHOLD &&
                        nearEnemies.count { hypot(it.x - sx, it.y - sy) <= stl.baseTerritory.radius + 3.0f } >= GameConfig.SIEGE_ENEMY_THRESHOLD
                    ) {
                        next = emitAlert(
                            next,
                            WarAlertType.SETTLEMENT_BESIEGED,
                            "${WarAlertType.SETTLEMENT_BESIEGED.titleAr}: ${stl.nameAr} محاصرة من $kName (${nearEnemies.size} وحدات)",
                            kingdomId = attacker.effectiveKingdomId,
                            settlementId = stl.id,
                            x = sx,
                            y = sy
                        )
                    } else {
                        next = emitAlert(
                            next,
                            WarAlertType.BORDER_MOVEMENT,
                            "${WarAlertType.BORDER_MOVEMENT.titleAr}: قوات $kName قرب ${stl.nameAr}",
                            kingdomId = attacker.effectiveKingdomId,
                            settlementId = stl.id,
                            x = attacker.x,
                            y = attacker.y
                        )
                    }
                }
            }
        }

        // Active battle points visible to the player
        val battlePoints = mutableListOf<Vec2>()
        state.units.filter { u ->
            u.activity == UnitActivity.ATTACKING &&
                u.hp > 0f &&
                isTileVisible(chunks, u.x, u.y)
        }.forEach { u ->
            if (battlePoints.none { hypot(it.x - u.x, it.y - u.y) < 4.5f }) {
                battlePoints.add(Vec2(u.x, u.y))
            }
        }
        state.buildings.filter { b ->
            b.hp > 0f && (now - b.lastCombatTime) < 4.0f && isTileVisible(chunks, b.centerX, b.centerY)
        }.forEach { b ->
            if (battlePoints.none { hypot(it.x - b.centerX, it.y - b.centerY) < 4.5f }) {
                battlePoints.add(Vec2(b.centerX, b.centerY))
            }
        }

        // Expire old active badge flags after 40s while keeping recent log entries
        val updatedAlerts = next.warAlerts.map { a ->
            if (a.isActive && (now - a.timestamp) > 40f) a.copy(isActive = false) else a
        }

        return next.copy(
            warAlerts = updatedAlerts,
            detectedIntel = intelMap.values.toList(),
            threatenedSettlementIds = threatenedIds,
            activeBattlePoints = battlePoints.take(8)
        )
    }

    private fun isTileVisible(chunks: ChunkManager, x: Float, y: Float): Boolean =
        chunks.getFog(x.toInt(), y.toInt()) == FogState.VISIBLE
}
