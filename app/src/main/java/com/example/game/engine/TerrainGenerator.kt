package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.TerrainType
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class TerrainGenerator(private val seed: Long) {

    private fun hash2(x: Int, y: Int, salt: Long = 0L): Float {
        var h = (x * 374761393L) xor (y * 668265263L) xor ((seed + salt) * 1274126177L)
        h = (h xor (h shr 13)) * 1274126177L
        h = h xor (h shr 16)
        return ((h and 0x7FFFFFFFL).toFloat() / 0x7FFFFFFFL.toFloat())
    }

    private fun smoothNoise(x: Float, y: Float, scale: Float, salt: Long): Float {
        val sx = x / scale
        val sy = y / scale
        val x0 = kotlin.math.floor(sx).toInt()
        val y0 = kotlin.math.floor(sy).toInt()
        val fx = sx - x0
        val fy = sy - y0
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)

        val a = hash2(x0, y0, salt)
        val b = hash2(x0 + 1, y0, salt)
        val c = hash2(x0, y0 + 1, salt)
        val d = hash2(x0 + 1, y0 + 1, salt)

        val top = a + (b - a) * ux
        val bot = c + (d - c) * ux
        return top + (bot - top) * uy
    }

    private fun fbm(x: Float, y: Float, salt: Long): Float {
        return smoothNoise(x, y, 16f, salt) * 0.55f +
            smoothNoise(x, y, 8f, salt + 31L) * 0.30f +
            smoothNoise(x, y, 4f, salt + 73L) * 0.15f
    }

    fun playerHomeCenter(): Pair<Float, Float> = (GameConfig.WORLD_WIDTH * 0.125f) to (GameConfig.WORLD_HEIGHT * 0.5f)
    fun enemyHomeCenter(): Pair<Float, Float> = (GameConfig.WORLD_WIDTH * 0.875f) to (GameConfig.WORLD_HEIGHT * 0.5f)

    fun generateTile(tx: Int, ty: Int): TerrainType {
        val (px, py) = playerHomeCenter()
        val (ex, ey) = enemyHomeCenter()
        val distP = hypot(tx - px, ty - py)
        val distE = hypot(tx - ex, ty - ey)

        // Keep starting kingdoms lush and walkable with clear central building flats
        if (distP < 10.5f || distE < 10.5f) {
            return if (distP < 6.0f || distE < 6.0f) TerrainType.GRASSLAND
            else if (fbm(tx.toFloat(), ty.toFloat(), 11L) > 0.58f) TerrainType.AGRICULTURAL
            else TerrainType.GRASSLAND
        }

        // Winding central river splitting the map with 3 wide walkable crossings (center, north, south)
        val riverCenterX = GameConfig.WORLD_WIDTH * 0.5f +
            sin(ty * 0.085f + (seed % 100) * 0.06f) * (GameConfig.WORLD_WIDTH * 0.045f)
        val riverDist = abs(tx - riverCenterX)
        val nearCenterFord = abs(ty - GameConfig.WORLD_HEIGHT * 0.5f) <= 6.5f
        val nearNorthFord = abs(ty - GameConfig.WORLD_HEIGHT * 0.22f) <= 4.5f
        val nearSouthFord = abs(ty - GameConfig.WORLD_HEIGHT * 0.78f) <= 4.5f
        if (riverDist < 2.2f && !nearCenterFord && !nearNorthFord && !nearSouthFord) {
            return TerrainType.RIVER
        }

        val elev = fbm(tx.toFloat(), ty.toFloat(), 101L)
        val moist = fbm(tx.toFloat(), ty.toFloat(), 202L)

        return when {
            elev > 0.78f -> TerrainType.MOUNTAIN
            elev > 0.67f -> TerrainType.ROCKY
            elev < 0.24f && moist > 0.54f -> TerrainType.LAKE
            moist > 0.60f && elev in 0.30f..0.63f -> TerrainType.FOREST
            moist in 0.45f..0.58f && elev in 0.34f..0.52f -> TerrainType.AGRICULTURAL
            else -> TerrainType.GRASSLAND
        }
    }

    fun generateInitialResources(worldW: Int, worldH: Int): List<ResourceNode> {
        val nodes = mutableListOf<ResourceNode>()
        val rng = Random(seed xor 0x5A3CL)
        var seq = 1
        val (px, py) = playerHomeCenter()
        val (ex, ey) = enemyHomeCenter()

        fun addCluster(cx: Int, cy: Int, type: ResourceType, count: Int, spread: Int) {
            val baseAmt = GameConfig.RESOURCE_DEFS[type]?.baseNodeAmount ?: 200
            repeat(count) {
                val tx = (cx + rng.nextInt(-spread, spread + 1)).coerceIn(3, worldW - 4)
                val ty = (cy + rng.nextInt(-spread, spread + 1)).coerceIn(3, worldH - 4)
                val tile = generateTile(tx, ty)
                if (tile.walkable && nodes.none { it.tileX == tx && it.tileY == ty }) {
                    nodes.add(
                        ResourceNode(
                            id = "res_${seq++}",
                            type = type,
                            tileX = tx,
                            tileY = ty,
                            remaining = baseAmt,
                            maxAmount = baseAmt
                        )
                    )
                }
            }
        }

        // Guaranteed FIXED KINGDOM MINES strictly inside BOTH kingdoms' starting territories
        // Positioned at ~6.2–7.4 tiles from Town Center (clear of TC & starting units, safely inside radius 12.5)
        fun addFixedMine(hx: Int, hy: Int, ox: Int, oy: Int, type: ResourceType) {
            val tx = (hx + ox).coerceIn(3, worldW - 4)
            val ty = (hy + oy).coerceIn(3, worldH - 4)
            if (nodes.none { it.tileX == tx && it.tileY == ty }) {
                val amt = GameConfig.FIXED_MINE_BASE_AMOUNT
                nodes.add(
                    ResourceNode(
                        id = "fixed_mine_${seq++}",
                        type = type,
                        tileX = tx,
                        tileY = ty,
                        remaining = amt,
                        maxAmount = amt,
                        level = 1,
                        isFixedKingdomMine = true
                    )
                )
            }
        }

        // Balanced starting resource pockets around BOTH kingdoms
        listOf(px.toInt() to py.toInt(), ex.toInt() to ey.toInt()).forEach { (hx, hy) ->
            val sign = if (hx < worldW / 2) -1 else 1
            // 5 guaranteed permanent mines spaced cleanly inside each kingdom (radius 7–8.3 < 12.5)
            addFixedMine(hx, hy, sign * 7, -2, ResourceType.GOLD)
            addFixedMine(hx, hy, sign * 7, 3, ResourceType.STONE)
            addFixedMine(hx, hy, 0, -8, ResourceType.COPPER)
            addFixedMine(hx, hy, 0, 8, ResourceType.COAL)
            addFixedMine(hx, hy, -sign * 8, 2, ResourceType.IRON)

            // Extra rich surrounding resource pockets & woodcutting groves
            addCluster(hx + sign * 8, hy - 6, ResourceType.WOOD, 7, 2)
            addCluster(hx + sign * 7, hy + 6, ResourceType.WOOD, 6, 2)
            addCluster(hx - sign * 7, hy + 1, ResourceType.WOOD, 4, 1)
            addCluster(hx - sign * 8, hy - 7, ResourceType.STONE, 5, 2)
            addCluster(hx + sign * 9, hy + 2, ResourceType.IRON, 4, 2)
            addCluster(hx - sign * 7, hy + 8, ResourceType.GOLD, 4, 2)
            addCluster(hx + sign * 4, hy - 9, ResourceType.COPPER, 4, 2)
            addCluster(hx + sign * 4, hy + 9, ResourceType.COAL, 4, 2)
        }

        // Rich wild deposits spread evenly across the 192x144 procedural world
        val wildClusterAttempts = ((worldW * worldH) / 220).coerceAtLeast(48)
        for (i in 0 until wildClusterAttempts) {
            val tx = rng.nextInt(5, worldW - 5)
            val ty = rng.nextInt(5, worldH - 5)
            if (hypot(tx - px, ty - py) < 13f || hypot(tx - ex, ty - ey) < 13f) continue
            val t = generateTile(tx, ty)
            if (!t.walkable) continue
            when (t) {
                TerrainType.FOREST -> addCluster(tx, ty, ResourceType.WOOD, 5, 2)
                TerrainType.ROCKY -> {
                    val kind = when (rng.nextInt(5)) {
                        0 -> ResourceType.STONE
                        1 -> ResourceType.IRON
                        2 -> ResourceType.GOLD
                        3 -> ResourceType.COPPER
                        else -> ResourceType.COAL
                    }
                    addCluster(tx, ty, kind, 4, 2)
                }
                else -> if (rng.nextFloat() < 0.56f) {
                    val kind = when (rng.nextInt(6)) {
                        0 -> ResourceType.GOLD
                        1 -> ResourceType.IRON
                        2 -> ResourceType.STONE
                        3 -> ResourceType.COPPER
                        4 -> ResourceType.COAL
                        else -> ResourceType.WOOD
                    }
                    addCluster(tx, ty, kind, 3, 2)
                }
            }
        }

        return nodes
    }

    /**
     * Generates open resource-rich neutral expansion zones across the world map
     * (no gold purchasing — players and AI kingdoms expand by founding a Settlement Center
     * directly or by conquering rival settlements).
     */
    fun generateExpansionZones(
        worldW: Int,
        worldH: Int,
        existingNodes: List<ResourceNode>
    ): Pair<List<com.example.game.model.ExpansionZone>, List<ResourceNode>> {
        val rng = Random(seed xor 0x2F71L)
        val addedNodes = mutableListOf<ResourceNode>()
        val allNodes = existingNodes.toMutableList()
        var seq = 1
        var zoneSeq = 1
        val zones = mutableListOf<com.example.game.model.ExpansionZone>()
        val half = GameConfig.SETTLEMENT_SQUARE_HALF_SIZE

        val templates = listOf(
            // Balanced neutral strategic resource zones distributed symmetrically across 192x144
            com.example.game.model.ResourceZoneType.FERTILE_FARM to (worldW * 0.50f to worldH * 0.36f),
            com.example.game.model.ResourceZoneType.GOLD_RICH to (worldW * 0.50f to worldH * 0.64f),
            com.example.game.model.ResourceZoneType.FOREST_RICH to (worldW * 0.14f to worldH * 0.18f),
            com.example.game.model.ResourceZoneType.STONE_RICH to (worldW * 0.14f to worldH * 0.82f),
            com.example.game.model.ResourceZoneType.GOLD_RICH to (worldW * 0.31f to worldH * 0.50f),
            com.example.game.model.ResourceZoneType.STONE_RICH to (worldW * 0.69f to worldH * 0.50f),
            com.example.game.model.ResourceZoneType.FOREST_RICH to (worldW * 0.86f to worldH * 0.16f),
            com.example.game.model.ResourceZoneType.FERTILE_FARM to (worldW * 0.86f to worldH * 0.84f)
        )

        templates.forEach { (zone, pos) ->
            val cx = pos.first.coerceIn(half + 2f, worldW - half - 2f)
            val cy = pos.second.coerceIn(half + 2f, worldH - half - 2f)

            val seedTypes: List<Pair<ResourceType, Int>> = when (zone) {
                com.example.game.model.ResourceZoneType.GOLD_RICH -> listOf(ResourceType.GOLD to 4, ResourceType.STONE to 2)
                com.example.game.model.ResourceZoneType.FOREST_RICH -> listOf(ResourceType.WOOD to 6, ResourceType.COAL to 2)
                com.example.game.model.ResourceZoneType.STONE_RICH -> listOf(ResourceType.STONE to 4, ResourceType.IRON to 3, ResourceType.COPPER to 2)
                com.example.game.model.ResourceZoneType.FERTILE_FARM -> listOf(ResourceType.WOOD to 3, ResourceType.GOLD to 2)
                com.example.game.model.ResourceZoneType.STANDARD -> listOf(ResourceType.WOOD to 2, ResourceType.STONE to 2)
            }
            seedTypes.forEach { (rType, cnt) ->
                val baseAmt = GameConfig.RESOURCE_DEFS[rType]?.baseNodeAmount ?: 200
                repeat(cnt) {
                    val tx = (cx.toInt() + rng.nextInt(-5, 6)).coerceIn(3, worldW - 4)
                    val ty = (cy.toInt() + rng.nextInt(-5, 6)).coerceIn(3, worldH - 4)
                    if (generateTile(tx, ty).walkable && allNodes.none { it.tileX == tx && it.tileY == ty }) {
                        val node = ResourceNode(
                            id = "zone_res_${zoneSeq}_${seq++}",
                            type = rType,
                            tileX = tx,
                            tileY = ty,
                            remaining = baseAmt,
                            maxAmount = baseAmt
                        )
                        addedNodes.add(node)
                        allNodes.add(node)
                    }
                }
            }

            zones.add(
                com.example.game.model.ExpansionZone(
                    id = "zone_${zoneSeq++}",
                    zoneType = zone,
                    centerX = cx,
                    centerY = cy,
                    radius = half
                )
            )
        }

        return zones to addedNodes
    }
}
