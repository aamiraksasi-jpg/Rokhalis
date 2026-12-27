package com.example.ui.components.renderers

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.ExpansionZone
import com.example.game.model.PeaceWarState
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.ResourceZoneType
import com.example.game.model.TerrainType
import com.example.game.model.Territory
import com.example.ui.theme.AgriSoil
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.DirtRoadBase
import com.example.ui.theme.DirtRoadEdge
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.ForestCanopyDark
import com.example.ui.theme.ForestCanopyLight
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.MountainBase
import com.example.ui.theme.MountainSnow
import com.example.ui.theme.RockyGround
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.StoneMasonryDark
import com.example.ui.theme.WaterDeep
import com.example.ui.theme.WaterLight
import com.example.ui.theme.WaterShimmer
import kotlin.math.sin

/**
 * Terrain tile renderer with richer organic variation, dirt tufts, flowers, pebbles,
 * shadowed mountain ridges, and animated river shimmer.
 */
fun DrawScope.drawClassicTerrainTile(
    tile: TerrainType,
    tx: Int,
    ty: Int,
    sx: Float,
    sy: Float,
    tilePx: Float,
    time: Float,
    highQ: Boolean
) {
    val hash = ((tx * 73856093) xor (ty * 19349663)) and 0xFF
    val hash2 = ((tx * 19349663) xor (ty * 83492791)) and 0xFF
    val subtle = hash / 255f
    val base = when (tile) {
        TerrainType.GRASSLAND -> when {
            subtle > 0.72f -> Color(0xFF699648)
            subtle > 0.44f -> Color(0xFF618B42)
            subtle > 0.18f -> Color(0xFF5A833E)
            else -> Color(0xFF659045)
        }
        TerrainType.FOREST -> if (subtle > 0.5f) Color(0xFF3E6831) else Color(0xFF355C2B)
        TerrainType.AGRICULTURAL -> if (subtle > 0.5f) AgriSoil else Color(0xFF8E8240)
        TerrainType.ROCKY -> if (subtle > 0.5f) RockyGround else Color(0xFF79756A)
        TerrainType.MOUNTAIN -> Color(0xFF5B564D)
        TerrainType.RIVER -> WaterDeep
        TerrainType.LAKE -> Color(0xFF286C85)
    }
    // Slight overdraw eliminates hairline seams between neighboring terrain tiles
    drawRect(color = base, topLeft = Offset(sx - 0.8f, sy - 0.8f), size = Size(tilePx + 1.8f, tilePx + 1.8f))

    // Soft overlapping organic pigment blotch across edges so ground looks painted, never grid-tiled
    if (tile == TerrainType.GRASSLAND || tile == TerrainType.FOREST || tile == TerrainType.AGRICULTURAL) {
        val blendTint = when (tile) {
            TerrainType.GRASSLAND -> if (hash2 % 2 == 0) Color(0x227DB252) else Color(0x2047692E)
            TerrainType.FOREST -> Color(0x2825461F)
            else -> Color(0x22A99752)
        }
        val ox = (hash / 255f) * tilePx
        val oy = (hash2 / 255f) * tilePx
        drawCircle(blendTint, radius = tilePx * 0.72f, center = Offset(sx + ox, sy + oy))
    }

    if (!highQ) return
    when (tile) {
        TerrainType.GRASSLAND -> {
            if (hash % 7 == 0) {
                // Soft sunlit grass tuft with ground shade
                drawLine(Color(0x38283B1A), Offset(sx + tilePx * 0.28f, sy + tilePx * 0.75f), Offset(sx + tilePx * 0.36f, sy + tilePx * 0.70f), strokeWidth = 2.0f)
                drawLine(Color(0xFF82B658).copy(alpha = 0.55f), Offset(sx + tilePx * 0.25f, sy + tilePx * 0.73f), Offset(sx + tilePx * 0.19f, sy + tilePx * 0.49f), strokeWidth = 1.6f)
                drawLine(Color(0xFF82B658).copy(alpha = 0.55f), Offset(sx + tilePx * 0.30f, sy + tilePx * 0.73f), Offset(sx + tilePx * 0.36f, sy + tilePx * 0.51f), strokeWidth = 1.6f)
            } else if (hash % 31 == 0) {
                // Tiny wildflower speckle
                drawCircle(Color(0xFFFFF59D).copy(alpha = 0.68f), radius = tilePx * 0.052f, center = Offset(sx + tilePx * 0.62f, sy + tilePx * 0.42f))
            } else if (hash % 23 == 0) {
                // Textured pebble with contact shadow
                drawOval(Color(0x33000000), Offset(sx + tilePx * 0.44f, sy + tilePx * 0.67f), Size(tilePx * 0.14f, tilePx * 0.07f))
                drawCircle(Color(0xFF939084).copy(alpha = 0.62f), radius = tilePx * 0.06f, center = Offset(sx + tilePx * 0.48f, sy + tilePx * 0.66f))
            }
        }
        TerrainType.RIVER, TerrainType.LAKE -> {
            // Layered depth bands + dual animated light ripples
            val depthTone = if (tile == TerrainType.RIVER) Color(0xFF1A4E66) else Color(0xFF1F5A73)
            drawCircle(depthTone.copy(alpha = 0.46f), radius = tilePx * 0.66f, center = Offset(sx + tilePx * 0.52f, sy + tilePx * 0.56f))
            drawCircle(WaterLight.copy(alpha = 0.24f), radius = tilePx * 0.40f, center = Offset(sx + tilePx * 0.36f, sy + tilePx * 0.36f))
            val shimmer = sin(time * 2.1f + tx * 0.75f + ty * 0.85f)
            if (shimmer > 0.18f) {
                val shift = shimmer * tilePx * 0.06f
                drawLine(
                    color = WaterShimmer.copy(alpha = 0.44f),
                    start = Offset(sx + tilePx * 0.14f + shift, sy + tilePx * 0.46f),
                    end = Offset(sx + tilePx * 0.72f + shift, sy + tilePx * 0.40f),
                    strokeWidth = 2f
                )
            }
            if (hash % 3 == 0 && shimmer < -0.15f) {
                drawLine(
                    color = WaterShimmer.copy(alpha = 0.28f),
                    start = Offset(sx + tilePx * 0.28f, sy + tilePx * 0.70f),
                    end = Offset(sx + tilePx * 0.80f, sy + tilePx * 0.66f),
                    strokeWidth = 1.5f
                )
            }
        }
        TerrainType.MOUNTAIN -> {
            // Grounded base shadow + sunlit/shaded stepped craggy slopes + snow ridge
            drawOval(Color(0x48000000), Offset(sx + tilePx * 0.08f, sy + tilePx * 0.76f), Size(tilePx * 0.96f, tilePx * 0.28f))
            val leftSlope = Path().apply {
                moveTo(sx + tilePx * 0.02f, sy + tilePx * 0.94f)
                lineTo(sx + tilePx * 0.32f, sy + tilePx * 0.42f)
                lineTo(sx + tilePx * 0.50f, sy + tilePx * 0.05f)
                lineTo(sx + tilePx * 0.50f, sy + tilePx * 0.94f)
                close()
            }
            val rightSlope = Path().apply {
                moveTo(sx + tilePx * 0.50f, sy + tilePx * 0.05f)
                lineTo(sx + tilePx * 0.72f, sy + tilePx * 0.45f)
                lineTo(sx + tilePx * 0.98f, sy + tilePx * 0.94f)
                lineTo(sx + tilePx * 0.50f, sy + tilePx * 0.94f)
                close()
            }
            drawPath(leftSlope, color = Color(0xFF837D73))
            drawPath(rightSlope, color = Color(0xFF44403A))
            drawLine(Color(0xFF33302B), Offset(sx + tilePx * 0.50f, sy + tilePx * 0.05f), Offset(sx + tilePx * 0.50f, sy + tilePx * 0.94f), strokeWidth = 1.3f)
            val snow = Path().apply {
                moveTo(sx + tilePx * 0.33f, sy + tilePx * 0.39f)
                lineTo(sx + tilePx * 0.50f, sy + tilePx * 0.05f)
                lineTo(sx + tilePx * 0.67f, sy + tilePx * 0.39f)
                lineTo(sx + tilePx * 0.55f, sy + tilePx * 0.31f)
                lineTo(sx + tilePx * 0.44f, sy + tilePx * 0.36f)
                close()
            }
            drawPath(snow, color = MountainSnow)
        }
        TerrainType.FOREST -> {
            // Soft mossy dappled canopy shadows across the forest floor
            drawCircle(ForestCanopyDark.copy(alpha = 0.52f), radius = tilePx * 0.38f, center = Offset(sx + tilePx * 0.32f, sy + tilePx * 0.42f))
            drawCircle(ForestCanopyLight.copy(alpha = 0.30f), radius = tilePx * 0.28f, center = Offset(sx + tilePx * 0.68f, sy + tilePx * 0.62f))
        }
        TerrainType.AGRICULTURAL -> {
            if (hash % 3 == 0) {
                drawLine(Color(0x304D3C18), Offset(sx + 2f, sy + tilePx * 0.30f), Offset(sx + tilePx - 2f, sy + tilePx * 0.30f), strokeWidth = 1.6f)
                drawLine(Color(0x304D3C18), Offset(sx + 2f, sy + tilePx * 0.68f), Offset(sx + tilePx - 2f, sy + tilePx * 0.68f), strokeWidth = 1.6f)
            }
        }
        TerrainType.ROCKY -> {
            drawOval(Color(0x36000000), Offset(sx + tilePx * 0.19f, sy + tilePx * 0.60f), Size(tilePx * 0.32f, tilePx * 0.18f))
            drawOval(Color(0xFF5D5950), Offset(sx + tilePx * 0.16f, sy + tilePx * 0.54f), Size(tilePx * 0.30f, tilePx * 0.20f))
            drawOval(Color(0xFFA6A195), Offset(sx + tilePx * 0.56f, sy + tilePx * 0.26f), Size(tilePx * 0.24f, tilePx * 0.16f))
        }
    }
}

/**
 * Draws soft worn dirt roads connecting each kingdom's Town Center to its fixed mines
 * and its owned settlement centers for an authentic Empire Earth village layout.
 */
fun DrawScope.drawKingdomDirtRoads(
    gameState: GameState,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float
) {
    fun roadBetween(ax: Float, ay: Float, bx: Float, by: Float, widthTiles: Float) {
        val a = toScreen(ax, ay)
        val b = toScreen(bx, by)
        val edgeW = (widthTiles + 0.14f) * tilePx
        val roadW = widthTiles * tilePx
        drawLine(DirtRoadEdge.copy(alpha = 0.42f), a, b, strokeWidth = edgeW)
        drawLine(DirtRoadBase.copy(alpha = 0.56f), a, b, strokeWidth = roadW)
    }

    for (faction in listOf(Faction.PLAYER, Faction.ENEMY)) {
        val tc = gameState.buildings.firstOrNull { it.faction == faction && it.type == BuildingType.TOWN_CENTER } ?: continue
        val kingdom = gameState.kingdom(faction)
        // Connect TC to nearby fixed kingdom mines
        gameState.resourceNodes
            .filter { it.isFixedKingdomMine && kingdom.territory.contains(it.tileX + 0.5f, it.tileY + 0.5f) }
            .forEach { mine ->
                roadBetween(tc.centerX, tc.centerY, mine.tileX + 0.5f, mine.tileY + 0.5f, 0.36f)
            }
        // Connect TC to owned settlements
        kingdom.settlements.forEach { s ->
            roadBetween(tc.centerX, tc.centerY, s.baseTerritory.centerX, s.baseTerritory.centerY, 0.40f)
        }
    }
}

fun DrawScope.drawClassicTerritory(
    territory: Territory,
    state: PeaceWarState,
    faction: Faction,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float,
    time: Float,
    isSettlement: Boolean = false,
    customColor: Color? = null,
    customGlow: Color? = null
) {
    val c = toScreen(territory.centerX, territory.centerY)
    val r = territory.radius * tilePx
    val baseColor = customGlow ?: if (faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val borderBase = customColor ?: if (faction == Faction.PLAYER) EmeraldPeace else baseColor
    val ringColor = when {
        isSettlement -> customColor ?: if (state == PeaceWarState.WAR) CrimsonEnemy else AmberReturning
        state == PeaceWarState.PEACE -> if (faction == Faction.PLAYER) EmeraldPeace else borderBase
        state == PeaceWarState.RETURNING_TO_PEACE -> AmberReturning
        else -> CrimsonEnemy
    }
    val pulse = if (state == PeaceWarState.WAR) 0.68f + sin(time * 5f) * 0.22f else 0.85f
    val strokeWidth = if (isSettlement) 3.4f else 3.8f
    val dash = if (isSettlement) floatArrayOf(12f, 7f) else floatArrayOf(18f, 10f)

    if (territory.isSquare) {
        val topLeft = Offset(c.x - r, c.y - r)
        val rectSize = Size(r * 2f, r * 2f)
        drawRect(
            color = baseColor.copy(alpha = if (isSettlement) 0.12f else 0.06f),
            topLeft = topLeft,
            size = rectSize
        )
        drawRect(
            color = ringColor.copy(alpha = pulse),
            topLeft = topLeft,
            size = rectSize,
            style = Stroke(width = strokeWidth, pathEffect = PathEffect.dashPathEffect(dash))
        )
        // Corner bastion markers for crisp square territorial border readability
        val cornerLen = (r * 0.14f).coerceIn(8f, 22f)
        val corners = listOf(
            Offset(c.x - r, c.y - r) to Pair(Offset(cornerLen, 0f), Offset(0f, cornerLen)),
            Offset(c.x + r, c.y - r) to Pair(Offset(-cornerLen, 0f), Offset(0f, cornerLen)),
            Offset(c.x - r, c.y + r) to Pair(Offset(cornerLen, 0f), Offset(0f, -cornerLen)),
            Offset(c.x + r, c.y + r) to Pair(Offset(-cornerLen, 0f), Offset(0f, -cornerLen))
        )
        corners.forEach { (pt, dirs) ->
            drawLine(ringColor, pt, pt + dirs.first, strokeWidth = strokeWidth + 1.2f)
            drawLine(ringColor, pt, pt + dirs.second, strokeWidth = strokeWidth + 1.2f)
        }
    } else {
        drawCircle(color = baseColor.copy(alpha = if (isSettlement) 0.09f else 0.06f), radius = r, center = c)
        drawCircle(
            color = ringColor.copy(alpha = pulse),
            radius = r,
            center = c,
            style = Stroke(
                width = strokeWidth,
                pathEffect = PathEffect.dashPathEffect(dash)
            )
        )
    }
}

fun DrawScope.drawExpansionZone(
    zone: ExpansionZone,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float,
    highlightForSettlement: Boolean,
    textMeasurer: TextMeasurer
) {
    val c = toScreen(zone.centerX, zone.centerY)
    val r = zone.radius * tilePx
    val zoneColor = when (zone.zoneType) {
        ResourceZoneType.GOLD_RICH -> BrightGold
        ResourceZoneType.FOREST_RICH -> Color(0xFF66BB6A)
        ResourceZoneType.STONE_RICH -> Color(0xFFCFD8DC)
        ResourceZoneType.FERTILE_FARM -> Color(0xFFDCE775)
        ResourceZoneType.STANDARD -> Color(0xFFBDB39A)
    }
    val topLeft = Offset(c.x - r, c.y - r)
    val rectSize = Size(r * 2f, r * 2f)
    drawRect(
        color = zoneColor.copy(alpha = if (highlightForSettlement) 0.14f else 0.03f),
        topLeft = topLeft,
        size = rectSize
    )
    drawRect(
        color = zoneColor.copy(alpha = if (highlightForSettlement) 0.85f else 0.28f),
        topLeft = topLeft,
        size = rectSize,
        style = Stroke(
            width = if (highlightForSettlement) 3.0f else 1.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
        )
    )
    if (highlightForSettlement || tilePx >= 28f) {
        val label = zone.zoneType.labelAr
        val bx = c.x - 52f
        val by = c.y - r * 0.22f
        drawRoundRect(
            color = Color(0xCC1E1A14),
            topLeft = Offset(bx, by),
            size = Size(104f, 22f),
            cornerRadius = CornerRadius(11f, 11f)
        )
        drawRoundRect(
            color = zoneColor.copy(alpha = 0.7f),
            topLeft = Offset(bx, by),
            size = Size(104f, 22f),
            cornerRadius = CornerRadius(11f, 11f),
            style = Stroke(width = 1.2f)
        )
        drawText(
            textMeasurer = textMeasurer,
            text = label,
            topLeft = Offset(bx + 10f, by + 3f),
            style = TextStyle(color = zoneColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        )
    }
}

/**
 * Renders natural resource deposits, layered multi-species forests with stumps,
 * stone quarries, and framed timber mine shafts for infinite fixed kingdom mines.
 */
fun DrawScope.drawClassicResourceNode(
    node: ResourceNode,
    pos: Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float,
    textMeasurer: TextMeasurer
) {
    val hash = ((node.tileX * 374761393) xor (node.tileY * 668265263)) and 0xFF
    val sizeVar = 0.88f + (hash / 255f) * 0.24f
    val ratio = if (node.isDepleted || node.remaining <= 0) 0.35f
    else (node.remaining.toFloat() / node.maxAmount.toFloat()).coerceIn(0.42f, 1f)
    val rad = tilePx * 0.40f * ratio * sizeVar

    if (selected) {
        drawCircle(BrightGold, radius = tilePx * 0.58f, center = pos, style = Stroke(width = 3.2f))
    }

    if (node.isFixedKingdomMine) {
        // Stone platform collar + golden reinforcement for permanent infinite mine
        drawRoundRect(
            color = Color(0xFF423C34),
            topLeft = Offset(pos.x - tilePx * 0.48f, pos.y - tilePx * 0.42f),
            size = Size(tilePx * 0.96f, tilePx * 0.88f),
            cornerRadius = CornerRadius(7f, 7f)
        )
        drawRoundRect(
            color = RoyalGold.copy(alpha = 0.85f),
            topLeft = Offset(pos.x - tilePx * 0.48f, pos.y - tilePx * 0.42f),
            size = Size(tilePx * 0.96f, tilePx * 0.88f),
            cornerRadius = CornerRadius(7f, 7f),
            style = Stroke(width = 2.1f)
        )
    }

    when (node.type) {
        ResourceType.WOOD -> drawLayeredTree(node, pos, tilePx, rad, hash, time)
        ResourceType.STONE -> drawStoneQuarry(node, pos, rad, tilePx)
        ResourceType.GOLD -> drawMineralMine(node, pos, rad, tilePx, Color(0xFFFFCA28), Color(0xFF6B5318), time)
        ResourceType.IRON -> drawMineralMine(node, pos, rad, tilePx, Color(0xFF90A4AE), Color(0xFF455A64), time)
        ResourceType.COPPER -> drawMineralMine(node, pos, rad, tilePx, Color(0xFFCF7744), Color(0xFF5D3A24), time)
        ResourceType.COAL -> drawMineralMine(node, pos, rad, tilePx, Color(0xFF3E3A37), Color(0xFF1F1C1A), time)
        ResourceType.FOOD -> {
            drawCircle(Color(0xFF558B2F), radius = rad * 0.8f, center = pos)
            drawCircle(BrightGold, radius = rad * 0.25f, center = Offset(pos.x - rad * 0.25f, pos.y - rad * 0.2f))
        }
    }

    // Small level badge or infinite symbol on fixed/upgraded sites
    if (node.isFixedKingdomMine || node.level > 1) {
        val badge = if (node.isFixedKingdomMine) "∞ م${node.level}" else "م${node.level}"
        val bw = if (node.isFixedKingdomMine) 38f else 22f
        val bx = pos.x - bw * 0.5f
        val by = pos.y + tilePx * 0.24f
        drawRoundRect(Color(0xE81C1812), Offset(bx, by), Size(bw, 14f), CornerRadius(4f, 4f))
        drawText(
            textMeasurer = textMeasurer,
            text = badge,
            topLeft = Offset(bx + 4f, by + 1f),
            style = TextStyle(color = if (node.isFixedKingdomMine) BrightGold else Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
        )
    }
}

private fun DrawScope.drawLayeredTree(
    node: ResourceNode,
    pos: Offset,
    tilePx: Float,
    rad: Float,
    hash: Int,
    time: Float
) {
    if (node.isPlantedTree) {
        // Fresh tilled soil mound under planted tree
        drawOval(Color(0xFF6B4F2C).copy(alpha = 0.86f), Offset(pos.x - tilePx * 0.34f, pos.y + tilePx * 0.10f), Size(tilePx * 0.68f, tilePx * 0.26f))
        drawOval(EmeraldPeace.copy(alpha = 0.50f), Offset(pos.x - tilePx * 0.36f, pos.y + tilePx * 0.08f), Size(tilePx * 0.72f, tilePx * 0.30f), style = Stroke(1.4f))
    }

    if (node.isDepleted || node.remaining <= 0) {
        // Realistic cut wooden stump with concentric growth rings + tiny sapling sprout
        drawOval(Color(0xFF4A311E), Offset(pos.x - tilePx * 0.18f, pos.y + tilePx * 0.04f), Size(tilePx * 0.36f, tilePx * 0.22f))
        drawOval(Color(0xFFD2AC78), Offset(pos.x - tilePx * 0.14f, pos.y + tilePx * 0.05f), Size(tilePx * 0.28f, tilePx * 0.15f))
        drawOval(Color(0xFF8C6239), Offset(pos.x - tilePx * 0.08f, pos.y + tilePx * 0.08f), Size(tilePx * 0.16f, tilePx * 0.08f), style = Stroke(1f))
        if (node.regenerationTimerSec > 0f || node.isPlantedTree) {
            // Tiny green regrowth sprout
            drawLine(Color(0xFF43A047), Offset(pos.x + 3f, pos.y + 4f), Offset(pos.x + 6f, pos.y - tilePx * 0.18f), strokeWidth = 2.2f)
            drawCircle(Color(0xFF66BB6A), radius = tilePx * 0.08f, center = Offset(pos.x + 7f, pos.y - tilePx * 0.20f))
        }
        return
    }

    val sway = sin(time * 1.8f + hash) * tilePx * 0.025f
    // Angled ground shadow
    drawOval(Color(0x3D000000), Offset(pos.x - rad * 0.4f, pos.y + rad * 0.16f), Size(rad * 1.45f, rad * 0.72f))

    // Gnarled wooden trunk + short branching roots
    val trunkW = (tilePx * 0.15f).coerceAtLeast(4f)
    drawRect(Color(0xFF5A3B23), Offset(pos.x - trunkW * 0.5f, pos.y - rad * 0.10f), Size(trunkW, rad * 0.85f))
    drawLine(Color(0xFF3E2614), Offset(pos.x - trunkW * 0.4f, pos.y + rad * 0.05f), Offset(pos.x - rad * 0.35f, pos.y - rad * 0.25f), strokeWidth = 2.2f)
    drawLine(Color(0xFF3E2614), Offset(pos.x + trunkW * 0.4f, pos.y + rad * 0.05f), Offset(pos.x + rad * 0.32f, pos.y - rad * 0.22f), strokeWidth = 2.2f)

    val isConifer = hash % 3 == 0 && !node.isPlantedTree
    if (isConifer) {
        // Layered pine / cypress silhouette
        val dark = Color(0xFF1D4D23)
        val mid = Color(0xFF2B6E33)
        val light = Color(0xFF439148)
        for (tier in 0..2) {
            val ty = pos.y - rad * (0.10f + tier * 0.36f)
            val tw = rad * (1.02f - tier * 0.22f)
            val th = rad * 0.72f
            val path = Path().apply {
                moveTo(pos.x - tw + sway * tier, ty + th * 0.35f)
                lineTo(pos.x + sway * (tier + 1), ty - th * 0.65f)
                lineTo(pos.x + tw + sway * tier, ty + th * 0.35f)
                close()
            }
            drawPath(path, color = if (tier == 0) dark else if (tier == 1) mid else light)
            drawPath(path, color = Color(0xFF143518), style = Stroke(1.0f))
        }
    } else {
        // Lush broad-leaf oak/olive tree with 3-tier shaded foliage clusters
        val dark = if (node.isPlantedTree) Color(0xFF237032) else Color(0xFF1E5221)
        val mid = if (node.isPlantedTree) Color(0xFF36A34B) else Color(0xFF2E7831)
        val light = if (node.isPlantedTree) Color(0xFF66CE73) else Color(0xFF53A348)
        drawCircle(dark, radius = rad * 0.86f, center = Offset(pos.x + rad * 0.14f + sway * 0.5f, pos.y - rad * 0.22f))
        drawCircle(mid, radius = rad * 0.78f, center = Offset(pos.x - rad * 0.16f + sway, pos.y - rad * 0.42f))
        drawCircle(light, radius = rad * 0.48f, center = Offset(pos.x - rad * 0.26f + sway, pos.y - rad * 0.60f))
        drawCircle(Color(0xFF153B17), radius = rad * 0.86f, center = Offset(pos.x + rad * 0.14f + sway * 0.5f, pos.y - rad * 0.22f), style = Stroke(1.0f))
    }
}

private fun DrawScope.drawStoneQuarry(node: ResourceNode, pos: Offset, rad: Float, tilePx: Float) {
    val alpha = if (node.isDepleted || node.remaining <= 0) 0.40f else 1f
    drawOval(Color(0x36000000), Offset(pos.x - rad * 0.9f, pos.y + rad * 0.18f), Size(rad * 1.9f, rad * 0.75f))
    // Multi-layered stepped stone boulders
    drawRoundRect(StoneMasonryDark.copy(alpha = alpha), Offset(pos.x - rad * 0.92f, pos.y - rad * 0.35f), Size(rad * 1.84f, rad * 0.92f), CornerRadius(rad * 0.32f, rad * 0.32f))
    drawRoundRect(Color(0xFFCAC7BE).copy(alpha = alpha), Offset(pos.x - rad * 0.72f, pos.y - rad * 0.68f), Size(rad * 1.24f, rad * 0.76f), CornerRadius(rad * 0.28f, rad * 0.28f))
    drawRoundRect(Color(0xFF2B2722).copy(alpha = alpha), Offset(pos.x - rad * 0.72f, pos.y - rad * 0.68f), Size(rad * 1.24f, rad * 0.76f), CornerRadius(rad * 0.28f, rad * 0.28f), style = Stroke(1.3f))
    // Quarry beam frame on fixed mine
    if (node.isFixedKingdomMine) {
        drawLine(Color(0xFF6E4A2E), Offset(pos.x - tilePx * 0.32f, pos.y + tilePx * 0.2f), Offset(pos.x - tilePx * 0.32f, pos.y - tilePx * 0.32f), strokeWidth = 3f)
        drawLine(Color(0xFF6E4A2E), Offset(pos.x + tilePx * 0.32f, pos.y + tilePx * 0.2f), Offset(pos.x + tilePx * 0.32f, pos.y - tilePx * 0.32f), strokeWidth = 3f)
        drawLine(Color(0xFF8C6239), Offset(pos.x - tilePx * 0.38f, pos.y - tilePx * 0.32f), Offset(pos.x + tilePx * 0.38f, pos.y - tilePx * 0.32f), strokeWidth = 3.5f)
    }
}

private fun DrawScope.drawMineralMine(
    node: ResourceNode,
    pos: Offset,
    rad: Float,
    tilePx: Float,
    veinColor: Color,
    rockDark: Color,
    time: Float
) {
    val alpha = if (node.isDepleted || node.remaining <= 0) 0.40f else 1f
    drawOval(Color(0x40000000), Offset(pos.x - rad * 0.9f, pos.y + rad * 0.20f), Size(rad * 1.9f, rad * 0.75f))

    // Rock mound
    val rock = Path().apply {
        moveTo(pos.x - rad * 0.96f, pos.y + rad * 0.46f)
        lineTo(pos.x - rad * 0.56f, pos.y - rad * 0.62f)
        lineTo(pos.x + rad * 0.24f, pos.y - rad * 0.78f)
        lineTo(pos.x + rad * 0.96f, pos.y + rad * 0.46f)
        close()
    }
    drawPath(rock, color = rockDark.copy(alpha = alpha))
    drawPath(rock, color = Color(0xFF1F1A14).copy(alpha = alpha), style = Stroke(1.4f))

    // Gleaming mineral veins embedded in the rock face
    val glint = 0.72f + sin(time * 2.8f + pos.x * 0.05f) * 0.22f
    drawCircle(veinColor.copy(alpha = alpha * glint), radius = rad * 0.28f, center = Offset(pos.x - rad * 0.30f, pos.y - rad * 0.16f))
    drawCircle(veinColor.copy(alpha = alpha), radius = rad * 0.22f, center = Offset(pos.x + rad * 0.30f, pos.y - rad * 0.08f))
    drawCircle(veinColor.copy(alpha = alpha * glint), radius = rad * 0.18f, center = Offset(pos.x, pos.y - rad * 0.42f))

    // Timber mine-shaft arch & hanging lantern for fixed kingdom mines
    if (node.isFixedKingdomMine) {
        val arch = Color(0xFF6E4A2E)
        drawLine(arch, Offset(pos.x - tilePx * 0.28f, pos.y + tilePx * 0.22f), Offset(pos.x - tilePx * 0.28f, pos.y - tilePx * 0.22f), strokeWidth = 3.2f)
        drawLine(arch, Offset(pos.x + tilePx * 0.28f, pos.y + tilePx * 0.22f), Offset(pos.x + tilePx * 0.28f, pos.y - tilePx * 0.22f), strokeWidth = 3.2f)
        drawLine(arch, Offset(pos.x - tilePx * 0.34f, pos.y - tilePx * 0.22f), Offset(pos.x + tilePx * 0.34f, pos.y - tilePx * 0.22f), strokeWidth = 3.6f)
        // Warm mine lantern
        drawCircle(BrightGold.copy(alpha = 0.9f), radius = tilePx * 0.08f, center = Offset(pos.x, pos.y - tilePx * 0.14f))
    }
}
