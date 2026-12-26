package com.example.game.engine

import com.example.game.model.ActiveDeployment
import com.example.game.model.BuildingType
import com.example.game.model.DeploymentQueueItem
import com.example.game.model.Faction
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.PeaceWarState
import com.example.game.model.UnitActivity
import com.example.game.model.UnitType
import com.example.game.model.VisualEffect
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class DeploymentManager(
    private val peaceWarManager: PeaceWarManager,
    private val territoryManager: TerritoryManager = TerritoryManager()
) {

    fun loadMilitaryUnitsIntoRoc(
        state: GameState,
        faction: Faction,
        unitIds: List<String>? = null
    ): GameState {
        val hasNest = state.buildings.any { it.faction == faction && it.type == BuildingType.ROC_NEST && it.isComplete }
        if (!hasNest) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "يجب بناء عش الرخ أولاً لتحميل الجيش")
            } else state
        }

        val roc = state.roc(faction)
        val cap = RocManager.carryingCapacity(roc)
        val availableSpace = (cap - roc.loadedUnitIds.size).coerceAtLeast(0)
        if (availableSpace <= 0) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "طائر الرخ ممتلئ! رقِّ سعة الحمل في عش الرخ")
            } else state
        }

        val eligible = state.units.filter { u ->
            u.faction == faction &&
                u.type.isMilitary &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                (unitIds == null || u.id in unitIds)
        }.take(availableSpace)

        if (eligible.isEmpty()) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا توجد وحدات عسكرية متاحة للتحميل")
            } else state
        }

        val toLoadIds = eligible.map { it.id }.toSet()
        val updatedUnits = state.units.map { u ->
            if (u.id in toLoadIds) {
                u.copy(
                    activity = UnitActivity.LOADED_IN_ROC,
                    x = roc.x,
                    y = roc.y,
                    targetX = null,
                    targetY = null,
                    targetEntityId = null,
                    path = emptyList()
                )
            } else u
        }

        val updatedRoc = roc.copy(loadedUnitIds = roc.loadedUnitIds + toLoadIds)
        return (if (faction == Faction.PLAYER) state.copy(playerRoc = updatedRoc) else state.copy(enemyRoc = updatedRoc))
            .copy(
                units = updatedUnits,
                statusMessageAr = if (faction == Faction.PLAYER) {
                    "تم تحميل ${toLoadIds.size} وحدة في طائر الرخ (${updatedRoc.loadedUnitIds.size}/$cap)"
                } else state.statusMessageAr
            )
    }

    /**
     * Begins ordered wave deployment at the target location.
     * Troops drop in configurable waves honoring the player's priority order
     * (e.g., Demolition units first, then Infantry, then Archers).
     */
    fun startWaveDeployment(
        state: GameState,
        faction: Faction,
        dropX: Float,
        dropY: Float,
        attackTargetId: String? = null
    ): GameState {
        val roc = state.roc(faction)
        if (roc.loadedUnitIds.isEmpty()) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا توجد وحدات محملة داخل الرخ للإنزال")
            } else state
        }

        val rawClampedX = dropX.coerceIn(2f, state.worldWidth - 2f)
        val rawClampedY = dropY.coerceIn(2f, state.worldHeight - 2f)
        val wasBlockedByProtection = territoryManager.isInEnemyProtectedMainKingdom(state, faction, rawClampedX, rawClampedY)
        val (clampedX, clampedY) = if (wasBlockedByProtection) {
            territoryManager.findSafePointOutsideProtectedKingdom(state, faction, rawClampedX, rawClampedY, buffer = 1.25f)
        } else {
            rawClampedX to rawClampedY
        }

        val unitById = state.units.associateBy { it.id }
        val sortedQueue = roc.loadedUnitIds
            .mapNotNull { id -> unitById[id]?.let { id to it } }
            .sortedBy { (_, u) ->
                val idx = roc.priorityOrder.indexOf(u.type)
                if (idx >= 0) idx else 99
            }
            .map { (id, u) ->
                val idx = roc.priorityOrder.indexOf(u.type)
                DeploymentQueueItem(id, u.type, if (idx >= 0) idx else 99)
            }

        val deployment = ActiveDeployment(
            dropX = clampedX,
            dropY = clampedY,
            attackTargetId = if (wasBlockedByProtection) null else attackTargetId,
            targetX = clampedX,
            targetY = clampedY,
            queue = sortedQueue,
            waveSize = roc.waveSize,
            timer = 0.25f,
            deployedCount = 0
        )

        val updatedRoc = roc.copy(
            targetX = clampedX,
            targetY = clampedY,
            activeDeployment = deployment,
            isRecalling = false,
            autoExplore = false
        )

        var next = if (faction == Faction.PLAYER) {
            state.copy(
                playerRoc = updatedRoc,
                statusMessageAr = if (wasBlockedByProtection) {
                    "مملكة العدو محمية بالسلام — سيتم الإنزال خارج حدودها للمراقبة فقط"
                } else {
                    "انطلق الرخ للإنزال الجوي على دفعات حسب الأولوية!"
                }
            )
        } else {
            state.copy(enemyRoc = updatedRoc)
        }

        // Offensive deployment outside own territory automatically exposes ONLY the deploying kingdom to WAR
        val isOutsideOwnTerritory = !territoryManager.isInsideKingdom(next, faction, clampedX, clampedY)
        if (isOutsideOwnTerritory) {
            next = peaceWarManager.exposeKingdomForOffensive(next, faction)
        }
        return next
    }

    fun updateDeployments(state: GameState, chunks: ChunkManager, dt: Float): GameState {
        var next = state
        next = stepDeploymentForFaction(next, chunks, Faction.PLAYER, dt)
        next = stepDeploymentForFaction(next, chunks, Faction.ENEMY, dt)
        return next
    }

    private fun stepDeploymentForFaction(state: GameState, chunks: ChunkManager, faction: Faction, dt: Float): GameState {
        val roc = state.roc(faction)
        val dep = roc.activeDeployment ?: return state
        if (dep.queue.isEmpty()) {
            val cleared = roc.copy(activeDeployment = null)
            return if (faction == Faction.PLAYER) state.copy(playerRoc = cleared) else state.copy(enemyRoc = cleared)
        }

        // Wait until Roc arrives near the drop point
        val distToDrop = hypot(roc.x - dep.dropX, roc.y - dep.dropY)
        if (distToDrop > 1.8f) return state

        val newTimer = dep.timer - dt
        if (newTimer > 0f) {
            val updated = roc.copy(activeDeployment = dep.copy(timer = newTimer))
            return if (faction == Faction.PLAYER) state.copy(playerRoc = updated) else state.copy(enemyRoc = updated)
        }

        // Drop the next wave respecting configured priority order!
        val wave = dep.queue.take(dep.waveSize)
        val remainingQueue = dep.queue.drop(dep.waveSize)
        val waveIds = wave.map { it.unitId }.toSet()
        var seq = state.nextEntitySeq
        val effects = state.effects.toMutableList()
        val enemyFaction = if (faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
        val enemyTC = state.buildings.find { it.faction == enemyFaction && it.type == BuildingType.TOWN_CENTER }

        val updatedUnits = state.units.map { u ->
            if (u.id !in waveIds) u
            else {
                val idx = wave.indexOfFirst { it.unitId == u.id }
                val angle = (idx * 2.1f) % (Math.PI.toFloat() * 2f)
                var lx = (dep.dropX + cos(angle) * 1.4f).coerceIn(1f, state.worldWidth - 2f)
                var ly = (dep.dropY + sin(angle) * 1.4f).coerceIn(1f, state.worldHeight - 2f)
                if (!chunks.getTerrain(lx.toInt(), ly.toInt()).walkable) {
                    val snapped = findWalkableDrop(chunks, dep.dropX.toInt(), dep.dropY.toInt())
                    lx = snapped.first
                    ly = snapped.second
                }
                if (territoryManager.isInEnemyProtectedMainKingdom(state, faction, lx, ly)) {
                    val safe = territoryManager.findSafePointOutsideProtectedKingdom(state, faction, lx, ly, buffer = 1.15f)
                    lx = safe.first
                    ly = safe.second
                }
                val isOutside = !state.kingdom(faction).containsPoint(lx, ly)
                val enemyExposed = !state.kingdom(enemyFaction).defeated &&
                    (state.kingdom(enemyFaction).peaceWarState != PeaceWarState.PEACE ||
                        state.kingdom(enemyFaction).settlements.isNotEmpty())
                u.copy(
                    x = lx,
                    y = ly,
                    activity = if (isOutside && enemyTC != null && enemyExposed) UnitActivity.ATTACKING else UnitActivity.IDLE,
                    isDeployedOutside = isOutside,
                    targetEntityId = if (enemyExposed) dep.attackTargetId else null,
                    targetX = if (isOutside && enemyExposed) enemyTC?.centerX else null,
                    targetY = if (isOutside && enemyExposed) enemyTC?.centerY else null,
                    path = emptyList()
                )
            }
        }

        effects.add(VisualEffect("fx_${seq++}", FxKind.DROP_RING, dep.dropX, dep.dropY, 0.75f, 0.75f))

        val nextRoc = roc.copy(
            loadedUnitIds = roc.loadedUnitIds.filter { it !in waveIds },
            activeDeployment = if (remainingQueue.isEmpty()) null else dep.copy(
                queue = remainingQueue,
                timer = RocManager.deployIntervalSec(roc),
                deployedCount = dep.deployedCount + wave.size
            )
        )

        val typeLabel = wave.firstOrNull()?.unitType?.labelAr ?: "قوات"
        val msg = if (faction == Faction.PLAYER) {
            "تم إنزال دفعة من ${wave.size} وحدة ($typeLabel)"
        } else state.statusMessageAr

        return (if (faction == Faction.PLAYER) state.copy(playerRoc = nextRoc) else state.copy(enemyRoc = nextRoc))
            .copy(
                units = updatedUnits,
                effects = effects,
                nextEntitySeq = seq,
                statusMessageAr = msg
            )
    }

    /**
     * Orders surviving deployed troops to retreat & return inside kingdom borders,
     * and calls the Roc back home above the kingdom center.
     */
    fun recallAllTroopsAndRoc(state: GameState, faction: Faction): GameState {
        val home = state.kingdom(faction).territory
        val updatedUnits = state.units.map { u ->
            if (u.faction == faction && u.type.isMilitary && u.activity != UnitActivity.LOADED_IN_ROC) {
                u.copy(
                    activity = UnitActivity.RETREATING,
                    targetX = home.centerX,
                    targetY = home.centerY,
                    targetEntityId = null,
                    path = emptyList()
                )
            } else u
        }
        val roc = state.roc(faction).copy(
            targetX = home.centerX,
            targetY = home.centerY,
            activeDeployment = null,
            isRecalling = true,
            autoExplore = false
        )
        val after = (if (faction == Faction.PLAYER) state.copy(playerRoc = roc) else state.copy(enemyRoc = roc))
            .copy(
                units = updatedUnits,
                statusMessageAr = if (faction == Faction.PLAYER) "أُمر جميع الجنود والرخ بالعودة إلى حدود المملكة" else state.statusMessageAr
            )
        return peaceWarManager.requestReturnToPeace(after, faction)
    }

    fun unloadAllAtHome(state: GameState, faction: Faction): GameState {
        val roc = state.roc(faction)
        if (roc.loadedUnitIds.isEmpty()) return state
        val loadedSet = roc.loadedUnitIds.toSet()
        val updatedUnits = state.units.mapIndexed { idx, u ->
            if (u.id in loadedSet) {
                val angle = (idx * 0.9f) % (Math.PI.toFloat() * 2f)
                val rx = (roc.x + cos(angle) * 1.6f).coerceIn(1f, state.worldWidth - 2f)
                val ry = (roc.y + sin(angle) * 1.6f).coerceIn(1f, state.worldHeight - 2f)
                u.copy(
                    x = rx,
                    y = ry,
                    activity = UnitActivity.IDLE,
                    isDeployedOutside = !state.kingdom(faction).containsPoint(rx, ry),
                    path = emptyList()
                )
            } else u
        }
        val cleared = roc.copy(loadedUnitIds = emptyList(), activeDeployment = null)
        return (if (faction == Faction.PLAYER) state.copy(playerRoc = cleared) else state.copy(enemyRoc = cleared))
            .copy(
                units = updatedUnits,
                statusMessageAr = if (faction == Faction.PLAYER) "تم إنزال الوحدات المحمولة في موقع الرخ" else state.statusMessageAr
            )
    }

    private fun findWalkableDrop(chunks: ChunkManager, cx: Int, cy: Int): Pair<Float, Float> {
        for (r in 1..6) {
            for (dy in -r..r) {
                for (dx in -r..r) {
                    val tx = cx + dx
                    val ty = cy + dy
                    if (tx in 1 until chunks.worldWidth - 1 && ty in 1 until chunks.worldHeight - 1) {
                        if (chunks.getTerrain(tx, ty).walkable) return (tx + 0.5f) to (ty + 0.5f)
                    }
                }
            }
        }
        return (cx + 0.5f) to (cy + 0.5f)
    }
}
