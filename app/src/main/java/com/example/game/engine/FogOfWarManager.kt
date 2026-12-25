package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.GameState
import com.example.game.model.UnitActivity
import kotlin.math.ceil

class FogOfWarManager {

    fun updateFog(state: GameState, chunkManager: ChunkManager) {
        // Downgrade previously visible tiles inside active chunks to EXPLORED
        chunkManager.forEachActiveChunk { chunk ->
            for (i in chunk.fog.indices) {
                if (chunk.fog[i] == FogState.VISIBLE) {
                    chunk.fog[i] = FogState.EXPLORED
                }
            }
        }

        // Player kingdom buildings reveal territory
        state.buildings.filter { it.faction == Faction.PLAYER }.forEach { b ->
            val vision = GameConfig.BUILDING_DEFS[b.type]?.visionRadius ?: 7f
            revealCircle(chunkManager, b.centerX, b.centerY, vision, state.worldWidth, state.worldHeight)
        }

        // Player units reveal area around them (unless loaded inside the Roc)
        state.units.filter { it.faction == Faction.PLAYER && it.activity != UnitActivity.LOADED_IN_ROC }.forEach { u ->
            val vision = GameConfig.UNIT_DEFS[u.type]?.visionRadius ?: 6f
            revealCircle(chunkManager, u.x, u.y, vision, state.worldWidth, state.worldHeight)
        }

        // Unique Mythical Roc aerial vision (never blocked by mountains or rivers!)
        val rocVision = RocManager.visionRadius(state.playerRoc)
        revealCircle(chunkManager, state.playerRoc.x, state.playerRoc.y, rocVision, state.worldWidth, state.worldHeight)
    }

    private fun revealCircle(
        chunks: ChunkManager,
        cx: Float,
        cy: Float,
        radius: Float,
        worldW: Int,
        worldH: Int
    ) {
        val rInt = ceil(radius).toInt()
        val r2 = radius * radius
        val minX = (cx - rInt).toInt().coerceAtLeast(0)
        val maxX = (cx + rInt).toInt().coerceAtMost(worldW - 1)
        val minY = (cy - rInt).toInt().coerceAtLeast(0)
        val maxY = (cy + rInt).toInt().coerceAtMost(worldH - 1)

        for (y in minY..maxY) {
            val dy = y + 0.5f - cy
            for (x in minX..maxX) {
                val dx = x + 0.5f - cx
                if (dx * dx + dy * dy <= r2) {
                    chunks.setFog(x, y, FogState.VISIBLE)
                }
            }
        }
    }

    fun isVisible(chunks: ChunkManager, x: Float, y: Float): Boolean =
        chunks.getFog(x.toInt(), y.toInt()) == FogState.VISIBLE

    fun isExplored(chunks: ChunkManager, x: Float, y: Float): Boolean =
        chunks.getFog(x.toInt(), y.toInt()) != FogState.UNEXPLORED
}
