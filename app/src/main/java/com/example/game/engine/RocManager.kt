package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Faction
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
     */
    fun updateRocs(state: GameState, dt: Float): GameState {
        return state.copy(
            playerRoc = stepSingleRoc(state.playerRoc, dt, state.worldWidth, state.worldHeight),
            enemyRoc = stepSingleRoc(state.enemyRoc, dt, state.worldWidth, state.worldHeight)
        )
    }

    private fun stepSingleRoc(roc: RocState, dt: Float, worldW: Int, worldH: Int): RocState {
        val nextWing = (roc.wingPhase + dt * 4.4f) % (Math.PI.toFloat() * 2f)
        val tx = roc.targetX ?: return roc.copy(wingPhase = nextWing)
        val ty = roc.targetY ?: return roc.copy(wingPhase = nextWing)

        val dx = tx - roc.x
        val dy = ty - roc.y
        val dist = hypot(dx, dy)
        val speed = flightSpeed(roc)

        return if (dist <= speed * dt + 0.12f) {
            roc.copy(
                x = tx.coerceIn(1f, worldW - 1f),
                y = ty.coerceIn(1f, worldH - 1f),
                targetX = null,
                targetY = null,
                wingPhase = nextWing,
                facingRight = if (kotlin.math.abs(dx) > 0.05f) dx >= 0f else roc.facingRight
            )
        } else {
            roc.copy(
                x = (roc.x + (dx / dist) * speed * dt).coerceIn(1f, worldW - 1f),
                y = (roc.y + (dy / dist) * speed * dt).coerceIn(1f, worldH - 1f),
                wingPhase = nextWing,
                facingRight = if (kotlin.math.abs(dx) > 0.05f) dx >= 0f else roc.facingRight
            )
        }
    }

    fun sendRocTo(state: GameState, faction: Faction, targetX: Float, targetY: Float): GameState {
        val clampedX = targetX.coerceIn(2f, state.worldWidth - 2f)
        val clampedY = targetY.coerceIn(2f, state.worldHeight - 2f)
        val roc = state.roc(faction).copy(targetX = clampedX, targetY = clampedY, isRecalling = false)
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
