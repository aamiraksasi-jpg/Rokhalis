package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.ChunkCoord
import com.example.game.model.ChunkSnapshot
import com.example.game.model.FogState
import com.example.game.model.TerrainType

class ChunkData(
    val cx: Int,
    val cy: Int,
    val tiles: Array<TerrainType>,
    val fog: Array<FogState>,
    var modified: Boolean = false
) {
    fun tileAt(lx: Int, ly: Int): TerrainType = tiles[ly * GameConfig.CHUNK_SIZE + lx]
    fun setTile(lx: Int, ly: Int, type: TerrainType) {
        tiles[ly * GameConfig.CHUNK_SIZE + lx] = type
        modified = true
    }

    fun fogAt(lx: Int, ly: Int): FogState = fog[ly * GameConfig.CHUNK_SIZE + lx]
    fun setFog(lx: Int, ly: Int, state: FogState) {
        fog[ly * GameConfig.CHUNK_SIZE + lx] = state
    }

    fun toSnapshot(): ChunkSnapshot = ChunkSnapshot(
        cx = cx,
        cy = cy,
        tiles = tiles.toList(),
        fog = fog.toList(),
        modified = modified
    )
}

class ChunkManager(
    val worldWidth: Int,
    val worldHeight: Int,
    private val generator: TerrainGenerator
) {
    private val activeChunks = HashMap<ChunkCoord, ChunkData>()
    private val archivedSnapshots = HashMap<ChunkCoord, ChunkSnapshot>()

    @Synchronized
    fun restoreSnapshots(snapshots: List<ChunkSnapshot>) {
        activeChunks.clear()
        archivedSnapshots.clear()
        snapshots.forEach { snap ->
            archivedSnapshots[ChunkCoord(snap.cx, snap.cy)] = snap
        }
    }

    @Synchronized
    fun exportAllModifiedOrExplored(): List<ChunkSnapshot> {
        val out = HashMap<ChunkCoord, ChunkSnapshot>(archivedSnapshots)
        activeChunks.forEach { (coord, data) ->
            if (data.modified || data.fog.any { it != FogState.UNEXPLORED }) {
                out[coord] = data.toSnapshot()
            }
        }
        return out.values.toList()
    }

    @Synchronized
    fun ensureChunk(cx: Int, cy: Int): ChunkData {
        val coord = ChunkCoord(cx, cy)
        activeChunks[coord]?.let { return it }

        val snap = archivedSnapshots[coord]
        val created = if (snap != null) {
            ChunkData(
                cx = cx,
                cy = cy,
                tiles = snap.tiles.toTypedArray(),
                fog = snap.fog.toTypedArray(),
                modified = snap.modified
            )
        } else {
            val size = GameConfig.CHUNK_SIZE
            val tiles = Array(size * size) { i ->
                val lx = i % size
                val ly = i / size
                generator.generateTile(cx * size + lx, cy * size + ly)
            }
            val fog = Array(size * size) { FogState.UNEXPLORED }
            ChunkData(cx, cy, tiles, fog, modified = false)
        }
        activeChunks[coord] = created
        return created
    }

    @Synchronized
    fun updateActiveWindow(centerTileX: Float, centerTileY: Float, radiusChunks: Int = GameConfig.ACTIVE_CHUNK_RADIUS) {
        val maxCx = (worldWidth - 1) / GameConfig.CHUNK_SIZE
        val maxCy = (worldHeight - 1) / GameConfig.CHUNK_SIZE
        val ccx = (centerTileX / GameConfig.CHUNK_SIZE).toInt().coerceIn(0, maxCx)
        val ccy = (centerTileY / GameConfig.CHUNK_SIZE).toInt().coerceIn(0, maxCy)

        for (cy in (ccy - radiusChunks).coerceAtLeast(0)..(ccy + radiusChunks).coerceAtMost(maxCy)) {
            for (cx in (ccx - radiusChunks).coerceAtLeast(0)..(ccx + radiusChunks).coerceAtMost(maxCx)) {
                ensureChunk(cx, cy)
            }
        }

        // Archive and unload distant chunks from active memory
        val keepRadius = radiusChunks + 2
        val iter = activeChunks.entries.iterator()
        while (iter.hasNext()) {
            val (coord, chunk) = iter.next()
            if (kotlin.math.abs(coord.cx - ccx) > keepRadius || kotlin.math.abs(coord.cy - ccy) > keepRadius) {
                if (chunk.modified || chunk.fog.any { it != FogState.UNEXPLORED }) {
                    archivedSnapshots[coord] = chunk.toSnapshot()
                }
                iter.remove()
            }
        }
    }

    @Synchronized
    fun getTerrain(tx: Int, ty: Int): TerrainType {
        if (tx < 0 || ty < 0 || tx >= worldWidth || ty >= worldHeight) return TerrainType.MOUNTAIN
        val cx = tx / GameConfig.CHUNK_SIZE
        val cy = ty / GameConfig.CHUNK_SIZE
        val lx = tx % GameConfig.CHUNK_SIZE
        val ly = ty % GameConfig.CHUNK_SIZE
        return ensureChunk(cx, cy).tileAt(lx, ly)
    }

    @Synchronized
    fun setTerrain(tx: Int, ty: Int, type: TerrainType) {
        if (tx < 0 || ty < 0 || tx >= worldWidth || ty >= worldHeight) return
        val cx = tx / GameConfig.CHUNK_SIZE
        val cy = ty / GameConfig.CHUNK_SIZE
        val lx = tx % GameConfig.CHUNK_SIZE
        val ly = ty % GameConfig.CHUNK_SIZE
        ensureChunk(cx, cy).setTile(lx, ly, type)
    }

    @Synchronized
    fun getFog(tx: Int, ty: Int): FogState {
        if (tx < 0 || ty < 0 || tx >= worldWidth || ty >= worldHeight) return FogState.UNEXPLORED
        val cx = tx / GameConfig.CHUNK_SIZE
        val cy = ty / GameConfig.CHUNK_SIZE
        val lx = tx % GameConfig.CHUNK_SIZE
        val ly = ty % GameConfig.CHUNK_SIZE
        return ensureChunk(cx, cy).fogAt(lx, ly)
    }

    @Synchronized
    fun setFog(tx: Int, ty: Int, state: FogState) {
        if (tx < 0 || ty < 0 || tx >= worldWidth || ty >= worldHeight) return
        val cx = tx / GameConfig.CHUNK_SIZE
        val cy = ty / GameConfig.CHUNK_SIZE
        val lx = tx % GameConfig.CHUNK_SIZE
        val ly = ty % GameConfig.CHUNK_SIZE
        ensureChunk(cx, cy).setFog(lx, ly, state)
    }

    @Synchronized
    fun peekFog(tx: Int, ty: Int): FogState {
        if (tx < 0 || ty < 0 || tx >= worldWidth || ty >= worldHeight) return FogState.EXPLORED
        val cx = tx / GameConfig.CHUNK_SIZE
        val cy = ty / GameConfig.CHUNK_SIZE
        val lx = tx % GameConfig.CHUNK_SIZE
        val ly = ty % GameConfig.CHUNK_SIZE
        val coord = ChunkCoord(cx, cy)
        activeChunks[coord]?.let { return it.fogAt(lx, ly) }
        archivedSnapshots[coord]?.let { snap ->
            val idx = ly * GameConfig.CHUNK_SIZE + lx
            if (idx in snap.fog.indices) return snap.fog[idx]
        }
        return FogState.UNEXPLORED
    }

    @Synchronized
    fun forEachActiveChunk(block: (ChunkData) -> Unit) {
        activeChunks.values.forEach(block)
    }
}
