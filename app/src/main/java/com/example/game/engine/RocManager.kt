package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.GameState
import com.example.game.model.RocState
import kotlin.math.hypot

object RocManager {

    fun flightSpeed(roc: RocState): Float =
        GameConfig.ROC_SPEED_BY_LEVEL[(roc.speedLevel - 1).coerceIn(0, GameConfig.ROC_SPEED_BY_LEVEL.lastIndex)]

    fun carryingCapacity(roc: RocState): Int =
        GameConfig.ROC_CAPACITY_BY_LEVEL[(roc.capacityLevel - 1).coerceIn(0, GameConfig.ROC_CAPACITY_BY_LEVEL.lastIndex)]

    fun visionRadius(roc: RocState): Float =
        GameConfig.ROC_VISION_BY_LEVEL[(roc.visionLevel - 1).coerceIn(0, GameConfig.ROC_VISION_BY_LEVEL.lastIndex)]

    fun deployIntervalSec(roc: RocState): Float =
        GameConfig.ROC_DEPLOY_INTERVAL_BY_LEVEL[(roc.deploySpeedLevel - 1).coerceIn(0, GameConfig.ROC_DEPLOY_INTERVAL_BY_LEVEL.lastIndex)]

    /**
     * Updates the unique mythical Roc for both kingdoms.
     * Invariants strictly enforced:
     * - Each kingdom owns ONLY ONE Roc.
     * - Always remains in the sky; flies directly over mountains, rivers, and lakes.
     * - Never lands, never attacks, never receives damage, never destroyed.
     * - Supports automatic terrain exploration (autoExplore) for both kingdoms' birds.
     */
    fun updateRocs(state: GameState, dt: Float, chunks: ChunkManager? = null): GameState {
        return state.copy(
            playerRoc = stepSingleRoc(state.playerRoc, dt, state.worldWidth, state.worldHeight, chunks),
            enemyRoc = stepSingleRoc(state.enemyRoc, dt, state.worldWidth, state.worldHeight, chunks)
        )
    }

    private fun stepSingleRoc(
        rawRoc: RocState,
        dt: Float,
        worldW: Int,
        worldH: Int,
        chunks: ChunkManager?
    ): RocState {
        var roc = rawRoc
        val nextWing = (roc.wingPhase + dt * 4.4f) % (Math.PI.toFloat() * 2f)

        // Automatically choose the next exploration waypoint when idle in autoExplore mode
        if (roc.autoExplore && roc.activeDeployment == null && !roc.isRecalling && roc.targetX == null) {
            val (nextX, nextY, nextCursor) = pickNextExploreTarget(roc, worldW, worldH, chunks)
            roc = roc.copy(targetX = nextX, targetY = nextY, exploreCursor = nextCursor)
        }

        val tx = roc.targetX ?: return roc.copy(wingPhase = nextWing)
        val ty = roc.targetY ?: return roc.copy(wingPhase = nextWing)

        val dx = tx - roc.x
        val dy = ty - roc.y
        val dist = hypot(dx, dy)
        val speed = flightSpeed(roc)

        return if (dist <= speed * dt + 0.12f) {
            val arrived = roc.copy(
                x = tx.coerceIn(1f, worldW - 1f),
                y = ty.coerceIn(1f, worldH - 1f),
                targetX = null,
                targetY = null,
                wingPhase = nextWing,
                facingRight = if (kotlin.math.abs(dx) > 0.05f) dx >= 0f else roc.facingRight
            )
            // Chain seamlessly into the next exploration waypoint without hovering idle
            if (arrived.autoExplore && arrived.activeDeployment == null && !arrived.isRecalling) {
                val (nx, ny, nc) = pickNextExploreTarget(arrived, worldW, worldH, chunks)
                arrived.copy(targetX = nx, targetY = ny, exploreCursor = nc)
            } else arrived
        } else {
            roc.copy(
                x = (roc.x + (dx / dist) * speed * dt).coerceIn(1f, worldW - 1f),
                y = (roc.y + (dy / dist) * speed * dt).coerceIn(1f, worldH - 1f),
                wingPhase = nextWing,
                facingRight = if (kotlin.math.abs(dx) > 0.05f) dx >= 0f else roc.facingRight
            )
        }
    }

    /**
     * Picks the best next exploration coordinate.
     * - For PLAYER: targets the nearest unexplored (FogState.UNEXPLORED) grid cell,
     *   then switches to a sweeping patrol once the whole map is explored.
     * - For ENEMY: sweeps systematically across a boustrophedon world grid.
     */
    fun pickNextExploreTarget(
        roc: RocState,
        worldW: Int,
        worldH: Int,
        chunks: ChunkManager?
    ): Triple<Float, Float, Int> {
        val margin = GameConfig.ROC_EXPLORE_MARGIN_TILES
        val step = GameConfig.ROC_EXPLORE_GRID_STEP.coerceAtLeast(8)
        val waypoints = mutableListOf<Pair<Float, Float>>()

        var rowIdx = 0
        var y = margin
        while (y <= worldH - margin) {
            val rowXs = mutableListOf<Float>()
            var x = margin
            while (x <= worldW - margin) {
                rowXs.add(x)
                x += step
            }
            if (rowIdx % 2 == 1) rowXs.reverse()
            rowXs.forEach { rx -> waypoints.add(rx to y) }
            rowIdx++
            y += step
        }

        if (waypoints.isEmpty()) {
            return Triple(worldW * 0.5f, worldH * 0.5f, 0)
        }

        if (roc.faction == Faction.PLAYER && chunks != null) {
            val bestUnexplored = waypoints
                .filter { (wx, wy) ->
                    chunks.peekFog(wx.toInt(), wy.toInt()) == FogState.UNEXPLORED &&
                        hypot(wx - roc.x, wy - roc.y) > 2.5f
                }
                .minByOrNull { (wx, wy) ->
                    val dx = wx - roc.x
                    val dy = wy - roc.y
                    dx * dx + dy * dy
                }
            if (bestUnexplored != null) {
                return Triple(bestUnexplored.first, bestUnexplored.second, roc.exploreCursor + 1)
            }
        }

        val idx = roc.exploreCursor % waypoints.size
        val pick = waypoints[idx]
        return Triple(pick.first, pick.second, (idx + 1) % waypoints.size)
    }

    fun setAutoExplore(
        state: GameState,
        faction: Faction,
        enabled: Boolean,
        chunks: ChunkManager? = null
    ): GameState {
        val current = state.roc(faction)
        val updated = if (enabled) {
            val started = current.copy(autoExplore = true, isRecalling = false)
            if (started.activeDeployment == null) {
                val (nx, ny, nc) = pickNextExploreTarget(started, state.worldWidth, state.worldHeight, chunks)
                started.copy(targetX = nx, targetY = ny, exploreCursor = nc)
            } else started
        } else {
            current.copy(autoExplore = false, targetX = null, targetY = null)
        }
        return if (faction == Faction.PLAYER) {
            state.copy(
                playerRoc = updated,
                statusMessageAr = if (enabled) {
                    "بدأ طائر الرخ استكشاف الأراضي تلقائياً"
                } else {
                    "تم إيقاف الاستكشاف التلقائي لطائر الرخ"
                }
            )
        } else {
            state.copy(enemyRoc = updated)
        }
    }

    fun toggleAutoExplore(state: GameState, faction: Faction, chunks: ChunkManager? = null): GameState {
        val cur = state.roc(faction).autoExplore
        return setAutoExplore(state, faction, !cur, chunks)
    }

    fun sendRocTo(state: GameState, faction: Faction, targetX: Float, targetY: Float): GameState {
        val clampedX = targetX.coerceIn(2f, state.worldWidth - 2f)
        val clampedY = targetY.coerceIn(2f, state.worldHeight - 2f)
        val roc = state.roc(faction).copy(
            targetX = clampedX,
            targetY = clampedY,
            isRecalling = false,
            autoExplore = false
        )
        return if (faction == Faction.PLAYER) {
            state.copy(playerRoc = roc, statusMessageAr = "ينطلق طائر الرخ نحو الموقع المحدد")
        } else {
            state.copy(enemyRoc = roc)
        }
    }

    fun setPriorityOrder(state: GameState, faction: Faction, order: List<com.example.game.model.UnitType>): GameState {
        val roc = state.roc(faction).copy(priorityOrder = order)
        return if (faction == Faction.PLAYER) state.copy(playerRoc = roc) else state.copy(enemyRoc = roc)
    }

    fun setWaveSize(state: GameState, faction: Faction, waveSize: Int): GameState {
        val clamped = waveSize.coerceIn(1, 12)
        val roc = state.roc(faction).copy(waveSize = clamped)
        return if (faction == Faction.PLAYER) state.copy(playerRoc = roc) else state.copy(enemyRoc = roc)
    }
}
