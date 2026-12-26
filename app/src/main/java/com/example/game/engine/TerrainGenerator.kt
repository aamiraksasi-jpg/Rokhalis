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

    fun playerHomeCenter(): Pair<Float, Float> = 18f to (GameConfig.WORLD_HEIGHT * 0.5f)
    fun enemyHomeCenter(): Pair<Float, Float> = (GameConfig.WORLD_WIDTH - 19f) to (GameConfig.WORLD_HEIGHT * 0.5f)

    fun generateTile(tx: Int, ty: Int): TerrainType {
        val (px, py) = playerHomeCenter()
        val (ex, ey) = enemyHomeCenter()
        val distP = hypot(tx - px, ty - py)
        val distE = hypot(tx - ex, ty - ey)

        // Keep starting kingdoms lush and walkable with clear central building flats
        if (distP < 9f || distE < 9f) {
            return if (distP < 5.5f || distE < 5.5f) TerrainType.GRASSLAND
            else if (fbm(tx.toFloat(), ty.toFloat(), 11L) > 0.58f) TerrainType.AGRICULTURAL
            else TerrainType.GRASSLAND
        }

        // Winding central river splitting the map horizontally (with walkable crossing / Roc flying over!)
        val riverCenterX = GameConfig.WORLD_WIDTH * 0.5f +
            sin(ty * 0.11f + (seed % 100) * 0.06f) * 6.5f
        val riverDist = abs(tx - riverCenterX)
        if (riverDist < 1.9f && abs(ty - GameConfig.WORLD_HEIGHT * 0.5f) > 5.5f) {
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

        // Rich wild deposits spread across the procedural world (rewarding scouting & Roc exploration)
        for (i in 0 until 48) {
            val tx = rng.nextInt(5, worldW - 5)
            val ty = rng.nextInt(5, worldH - 5)
            if (hypot(tx - px, ty - py) < 12f || hypot(tx - ex, ty - ey) < 12f) continue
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
     * Generates neutral purchasable resource-rich land parcels spread across the world
     * (outside both capitals' initial territories). Each parcel includes matching deposits
     * and a dynamic gold price linked to its zone type and total resource richness.
     */
    fun generatePurchasableLandParcels(
        worldW: Int,
        worldH: Int,
        existingNodes: List<ResourceNode>
    ): Pair<List<com.example.game.model.LandParcel>, List<ResourceNode>> {
        val rng = Random(seed xor 0x2F71L)
        val (px, py) = playerHomeCenter()
        val (ex, ey) = enemyHomeCenter()
        val addedNodes = mutableListOf<ResourceNode>()
        val allNodes = existingNodes.toMutableList()
        var seq = 1
        var parcelSeq = 1
        val parcels = mutableListOf<com.example.game.model.LandParcel>()
        val radius = GameConfig.REMOTE_SETTLEMENT_RADIUS

        val templates = listOf(
            // Central contested war-for-resources valleys (4)
            com.example.game.model.ResourceZoneType.GOLD_RICH to (0.50f to 0.16f),
            com.example.game.model.ResourceZoneType.FERTILE_FARM to (0.50f to 0.39f),
            com.example.game.model.ResourceZoneType.GOLD_RICH to (0.50f to 0.61f),
            com.example.game.model.ResourceZoneType.STONE_RICH to (0.50f to 0.84f),
            // Player-side expansion zones (5)
            com.example.game.model.ResourceZoneType.STONE_RICH to (0.13f to 0.16f),
            com.example.game.model.ResourceZoneType.FOREST_RICH to (0.31f to 0.16f),
            com.example.game.model.ResourceZoneType.STANDARD to (0.34f to 0.35f),
            com.example.game.model.ResourceZoneType.FERTILE_FARM to (0.34f to 0.65f),
            com.example.game.model.ResourceZoneType.GOLD_RICH to (0.13f to 0.84f),
            // Enemy-side expansion zones (5, symmetric and contestable during war)
            com.example.game.model.ResourceZoneType.STONE_RICH to (0.87f to 0.16f),
            com.example.game.model.ResourceZoneType.FOREST_RICH to (0.69f to 0.16f),
            com.example.game.model.ResourceZoneType.STANDARD to (0.66f to 0.35f),
            com.example.game.model.ResourceZoneType.FERTILE_FARM to (0.66f to 0.65f),
            com.example.game.model.ResourceZoneType.GOLD_RICH to (0.87f to 0.84f)
        )

        templates.forEach { (zone, frac) ->
            val cx = (worldW * frac.first + rng.nextInt(-1, 2)).coerceIn(radius + 3f, worldW - radius - 3f)
            val cy = (worldH * frac.second + rng.nextInt(-1, 2)).coerceIn(radius + 3f, worldH - radius - 3f)
            if (hypot(cx - px, cy - py) < GameConfig.INITIAL_TERRITORY_RADIUS + radius * 0.55f) return@forEach
            if (hypot(cx - ex, cy - ey) < GameConfig.INITIAL_TERRITORY_RADIUS + radius * 0.55f) return@forEach
            if (parcels.any { hypot(it.centerX - cx, it.centerY - cy) < radius * 1.38f }) return@forEach

            // Seed matching natural deposits inside this parcel
            val seedTypes: List<Pair<ResourceType, Int>> = when (zone) {
                com.example.game.model.ResourceZoneType.GOLD_RICH -> listOf(ResourceType.GOLD to 4, ResourceType.STONE to 2)
                com.example.game.model.ResourceZoneType.FOREST_RICH -> listOf(ResourceType.WOOD to 7, ResourceType.COAL to 1)
                com.example.game.model.ResourceZoneType.STONE_RICH -> listOf(ResourceType.STONE to 4, ResourceType.IRON to 3, ResourceType.COPPER to 2)
                com.example.game.model.ResourceZoneType.FERTILE_FARM -> listOf(ResourceType.WOOD to 3, ResourceType.GOLD to 1)
                com.example.game.model.ResourceZoneType.STANDARD -> listOf(ResourceType.WOOD to 2, ResourceType.STONE to 1)
            }
            seedTypes.forEach { (rType, cnt) ->
                val baseAmt = GameConfig.RESOURCE_DEFS[rType]?.baseNodeAmount ?: 200
                repeat(cnt) {
                    val tx = (cx.toInt() + rng.nextInt(-5, 6)).coerceIn(3, worldW - 4)
                    val ty = (cy.toInt() + rng.nextInt(-5, 6)).coerceIn(3, worldH - 4)
                    if (hypot(tx + 0.5f - cx, ty + 0.5f - cy) <= radius - 2f &&
                        generateTile(tx, ty).walkable &&
                        allNodes.none { it.tileX == tx && it.tileY == ty }
                    ) {
                        val node = ResourceNode(
                            id = "parcel_res_${parcelSeq}_${seq++}",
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

            // Compute price from zone base price + resource richness inside the parcel
            val basePrice = GameConfig.LAND_PARCEL_BASE_PRICE_GOLD[zone] ?: 400
            val richnessCount = allNodes.count { hypot(it.tileX + 0.5f - cx, it.tileY + 0.5f - cy) <= radius }
            val dynamicPrice = basePrice + (richnessCount * 25).coerceAtMost(350)

            parcels.add(
                com.example.game.model.LandParcel(
                    id = "parcel_${parcelSeq++}",
                    zoneType = zone,
                    centerX = cx,
                    centerY = cy,
                    radius = radius,
                    priceGold = dynamicPrice
                )
            )
        }

        return parcels to addedNodes
    }
}
