package com.example.ui.components.renderers

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.game.model.BuildingType
import com.example.game.model.ExpansionZone
import com.example.game.model.Faction
import com.example.game.model.GameState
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
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.MountainSnow
import com.example.ui.theme.RockyGround
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.StoneMasonryDark
import com.example.ui.theme.WaterDeep
import com.example.ui.theme.WaterShimmer
import kotlin.math.cos
import kotlin.math.sin

fun TerrainType.isWater(): Boolean = this == TerrainType.RIVER || this == TerrainType.LAKE

/**
 * Ground elevation (in world Z units) for true 3D isometric terrain relief.
 */
fun terrainElevation(tile: TerrainType, tx: Int, ty: Int): Float = when (tile) {
    TerrainType.RIVER, TerrainType.LAKE -> -0.26f
    TerrainType.AGRICULTURAL -> 0.0f
    TerrainType.GRASSLAND -> 0.02f
    TerrainType.FOREST -> 0.04f
    TerrainType.ROCKY -> 0.14f
    TerrainType.MOUNTAIN -> 0.26f
}

/**
 * Draws a single 3D isometric terrain diamond tile prism with exposed vertical cliff skirts
 * whenever a tile is higher than its southern/eastern neighbor. Terrain coloring is smooth and
 * continuous (zero checkerboard square contrast); subtle tile contrast appears only when placing a building.
 */
fun DrawScope.drawIsoTerrainTile(
    iso: IsoProjector,
    tile: TerrainType,
    tx: Int,
    ty: Int,
    time: Float,
    highQ: Boolean,
    southTerrain: TerrainType,
    eastTerrain: TerrainType,
    northTerrain: TerrainType,
    westTerrain: TerrainType,
    showPlacementTile: Boolean = false
) {
    val elev = terrainElevation(tile, tx, ty)
    val hash = ((tx * 73856093) xor (ty * 19349663)) and 0xFF
    // Low-frequency smooth rolling hill wave so adjacent tiles blend seamlessly without square edges
    val hill = (sin(tx * 0.18f + ty * 0.14f) * 0.55f + cos(tx * 0.11f - ty * 0.20f) * 0.45f)

    val base = when (tile) {
        TerrainType.GRASSLAND -> Color(0xFF638E43)
        TerrainType.FOREST -> Color(0xFF39612D)
        TerrainType.AGRICULTURAL -> AgriSoil
        TerrainType.ROCKY -> RockyGround
        TerrainType.MOUNTAIN -> Color(0xFF57524A)
        TerrainType.RIVER -> WaterDeep
        TerrainType.LAKE -> Color(0xFF1E6078)
    }

    var topColor = if (tile.isWater()) base else {
        if (hill > 0f) Light3D.sunlit(base, hill * 0.14f)
        else Light3D.shaded(base, -hill * 0.16f)
    }
    if (showPlacementTile && !tile.isWater() && ((tx + ty) and 1) == 0) {
        topColor = Light3D.sunlit(topColor, 0.08f)
    }

    val x0 = tx.toFloat()
    val y0 = ty.toFloat()
    val x1 = x0 + 1f
    val y1 = y0 + 1f

    // Draw vertical cliff/bank walls on SW (y = y1) and SE (x = x1) if higher than neighbors
    val southElev = terrainElevation(southTerrain, tx, ty + 1)
    val eastElev = terrainElevation(eastTerrain, tx + 1, ty)
    val cliffBase = if (tile == TerrainType.ROCKY || tile == TerrainType.MOUNTAIN) Color(0xFF6A6357) else Color(0xFF705638)

    if (elev > southElev + 0.04f) {
        val drop = southElev.coerceAtMost(elev)
        val tW = iso.project(x0, y1, elev)
        val tS = iso.project(x1, y1, elev)
        val bS = iso.project(x1, y1, drop)
        val bW = iso.project(x0, y1, drop)
        val face = Path().apply { moveTo(tW.x, tW.y); lineTo(tS.x, tS.y); lineTo(bS.x, bS.y); lineTo(bW.x, bW.y); close() }
        drawPath(face, color = Light3D.sunlit(cliffBase, 0.06f))
        if (southTerrain.isWater()) {
            drawLine(Color(0x99DDF4FC), bW, bS, strokeWidth = 1.6f)
        }
    }
    if (elev > eastElev + 0.04f) {
        val drop = eastElev.coerceAtMost(elev)
        val tS = iso.project(x1, y1, elev)
        val tE = iso.project(x1, y0, elev)
        val bE = iso.project(x1, y0, drop)
        val bS = iso.project(x1, y1, drop)
        val face = Path().apply { moveTo(tS.x, tS.y); lineTo(tE.x, tE.y); lineTo(bE.x, bE.y); lineTo(bS.x, bS.y); close() }
        drawPath(face, color = Light3D.shaded(cliffBase, 0.42f))
        if (eastTerrain.isWater()) {
            drawLine(Color(0x88DDF4FC), bS, bE, strokeWidth = 1.5f)
        }
    }

    // Generously overlapped diamond top cap completely eliminates anti-aliasing tile seams
    drawIsoQuad(iso, x0, y0, x1, y1, elev, topColor, expandPx = 2.6f)

    // Back-edge recessed shadow inside water trenches along N/W borders
    if (tile.isWater()) {
        if (!northTerrain.isWater()) {
            val n = iso.project(x0, y0, elev)
            val e = iso.project(x1, y0, elev)
            drawLine(Color(0x880B1C28), n, e, strokeWidth = (iso.tilePx * 0.14f).coerceAtLeast(3f))
            drawLine(Color(0x88CFEFF9), Offset(n.x, n.y + 2f), Offset(e.x, e.y + 2f), strokeWidth = 1.4f)
        }
        if (!westTerrain.isWater()) {
            val n = iso.project(x0, y0, elev)
            val w = iso.project(x0, y1, elev)
            drawLine(Color(0x700B1C28), n, w, strokeWidth = (iso.tilePx * 0.12f).coerceAtLeast(2.5f))
        }
        if (highQ) {
            val shimmer = sin(time * 2.2f + tx * 0.75f + ty * 0.85f)
            if (shimmer > 0.15f) {
                val c = iso.project(tx + 0.5f, ty + 0.5f, elev)
                val shift = shimmer * iso.tilePx * 0.08f
                drawLine(
                    color = WaterShimmer.copy(alpha = 0.50f * shimmer.coerceIn(0f, 1f)),
                    start = Offset(c.x - iso.tilePx * 0.22f + shift, c.y - iso.tilePx * 0.04f),
                    end = Offset(c.x + iso.tilePx * 0.22f + shift, c.y + iso.tilePx * 0.04f),
                    strokeWidth = 1.9f
                )
            }
        }
        return
    }

    if (!highQ) return
    val center = iso.project(tx + 0.5f, ty + 0.5f, elev)
    when (tile) {
        TerrainType.GRASSLAND -> {
            if (hash % 7 == 0) {
                val sway = sin(time * 1.9f + hash) * iso.tilePx * 0.028f
                drawLine(Color(0xFF8EC25E).copy(alpha = 0.68f), center, Offset(center.x - 4f + sway, center.y - iso.tilePx * 0.16f), strokeWidth = 1.6f)
                drawLine(Color(0xFF70A446).copy(alpha = 0.68f), center, Offset(center.x + 3f + sway, center.y - iso.tilePx * 0.13f), strokeWidth = 1.5f)
            } else if (hash % 31 == 0) {
                drawCircle(Color(0xFFFFF176).copy(alpha = 0.85f), radius = iso.tilePx * 0.05f, center = Offset(center.x + 4f, center.y - 2f))
            }
        }
        TerrainType.FOREST -> {
            drawCircle(ForestCanopyDark.copy(alpha = 0.42f), radius = iso.tilePx * 0.34f, center = center)
        }
        TerrainType.AGRICULTURAL -> {
            val f0 = iso.project(tx + 0.1f, ty + 0.35f, elev)
            val f1 = iso.project(tx + 0.9f, ty + 0.35f, elev)
            val g0 = iso.project(tx + 0.1f, ty + 0.70f, elev)
            val g1 = iso.project(tx + 0.9f, ty + 0.70f, elev)
            drawLine(Color(0x4535250F), f0, f1, strokeWidth = 1.6f)
            drawLine(Color(0x4535250F), g0, g1, strokeWidth = 1.6f)
        }
        TerrainType.ROCKY -> {
            drawVariedRocks3D(iso, tx, ty, elev, hash)
        }
        else -> Unit
    }
}

/**
 * Draws organic, varied rock formations (angular crags, weathered boulders, flat flagstones,
 * and scattered pebbles) on rocky terrain instead of uniform repeating cubes.
 */
private fun DrawScope.drawVariedRocks3D(
    iso: IsoProjector,
    tx: Int,
    ty: Int,
    elev: Float,
    hash: Int
) {
    val hash2 = ((tx * 19349663) xor (ty * 83492791)) and 0xFF
    val hash3 = ((tx * 83492791) xor (ty * 2971215073L).toInt()) and 0xFF
    val tilePx = iso.tilePx
    val stoneTones = listOf(Color(0xFF8C867A), Color(0xFF7D7B74), Color(0xFF968E7F), Color(0xFF6F6C65))

    // Leave some tiles nearly bare with only tiny pebbles so terrain feels natural, not repetitive
    val mode = hash % 5
    if (mode == 0) return

    val baseCx = tx + 0.25f + (hash2 / 255f) * 0.50f
    val baseCy = ty + 0.25f + (hash3 / 255f) * 0.50f
    val p = iso.project(baseCx, baseCy, elev)
    val stone = stoneTones[hash % stoneTones.size]

    when (mode) {
        1 -> {
            // Irregular angular faceted boulder + tiny side stone
            val rx = tilePx * (0.14f + (hash2 / 255f) * 0.14f)
            val h = rx * (0.95f + (hash3 / 255f) * 0.55f)
            drawCastShadowOval3D(p.x, p.y + 2f, rx * 1.15f, rx * 0.45f, offsetX = rx * 0.45f, alpha = 0.34f)
            val leftFace = Path().apply {
                moveTo(p.x - rx, p.y)
                lineTo(p.x - rx * 0.55f, p.y - h * 0.78f)
                lineTo(p.x + rx * 0.05f, p.y - h)
                lineTo(p.x + rx * 0.18f, p.y + rx * 0.20f)
                close()
            }
            val rightFace = Path().apply {
                moveTo(p.x + rx * 0.05f, p.y - h)
                lineTo(p.x + rx * 0.72f, p.y - h * 0.56f)
                lineTo(p.x + rx * 1.02f, p.y)
                lineTo(p.x + rx * 0.18f, p.y + rx * 0.20f)
                close()
            }
            drawPath(leftFace, color = Light3D.sunlit(stone, 0.20f))
            drawPath(rightFace, color = Light3D.shaded(stone, 0.34f))
            drawLine(Light3D.sunlit(stone, 0.44f), Offset(p.x + rx * 0.05f, p.y - h), Offset(p.x + rx * 0.18f, p.y + rx * 0.20f), strokeWidth = 0.9f)
        }
        2 -> {
            // Flat layered natural flagstone slab
            val rx = tilePx * (0.18f + (hash3 / 255f) * 0.14f)
            val ry = rx * 0.42f
            drawCastShadowOval3D(p.x, p.y + 2.5f, rx * 1.08f, ry * 1.05f, offsetX = rx * 0.22f, alpha = 0.28f)
            drawOval(Light3D.shaded(stone, 0.28f), Offset(p.x - rx, p.y - ry + 2.5f), Size(rx * 2f, ry * 2f))
            drawOval(Light3D.sunlit(stone, 0.16f), Offset(p.x - rx, p.y - ry), Size(rx * 2f, ry * 1.9f))
        }
        3 -> {
            // Weathered rounded stone cluster (2-3 varied pebbles)
            val count = 2 + (hash2 % 2)
            for (k in 0 until count) {
                val ox = (((hash + k * 73) % 100) / 100f - 0.5f) * tilePx * 0.55f
                val oy = (((hash2 + k * 41) % 100) / 100f - 0.5f) * tilePx * 0.28f
                val r = tilePx * (0.06f + ((hash3 + k * 29) % 100) / 100f * 0.09f)
                val sc = Offset(p.x + ox, p.y + oy)
                drawCastShadowOval3D(sc.x, sc.y + r * 0.35f, r * 1.1f, r * 0.48f, offsetX = r * 0.4f, alpha = 0.30f)
                drawSphereFast(Offset(sc.x, sc.y - r * 0.35f), radius = r, color = stoneTones[(hash + k) % stoneTones.size], highlightAmount = 0.34f)
            }
        }
        else -> {
            // Low slanted rock outcrop wedge
            val rx = tilePx * (0.12f + (hash2 / 255f) * 0.12f)
            val ry = rx * 0.75f
            drawCastShadowOval3D(p.x, p.y + 1.5f, rx * 1.1f, rx * 0.42f, offsetX = rx * 0.35f, alpha = 0.30f)
            val slope = Path().apply {
                moveTo(p.x - rx * 1.05f, p.y)
                lineTo(p.x - rx * 0.22f, p.y - ry)
                lineTo(p.x + rx * 0.90f, p.y - ry * 0.28f)
                lineTo(p.x + rx * 0.45f, p.y + rx * 0.22f)
                close()
            }
            drawPath(slope, color = Light3D.sunlit(stone, 0.12f))
            val shadowSide = Path().apply {
                moveTo(p.x - rx * 0.22f, p.y - ry)
                lineTo(p.x + rx * 0.90f, p.y - ry * 0.28f)
                lineTo(p.x + rx * 0.45f, p.y + rx * 0.22f)
                close()
            }
            drawPath(shadowSide, color = Light3D.shaded(stone, 0.36f))
        }
    }
}

/**
 * Draws a dramatic sculpted 3D isometric mountain peak rising high above its rocky base slab.
 */
fun DrawScope.drawClassicMountainPeak3D(
    iso: IsoProjector,
    tx: Int,
    ty: Int
) {
    val hash = ((tx * 374761393) xor (ty * 668265263)) and 0xFF
    val heightZ = 1.45f + (hash / 255f) * 0.95f
    val baseZ = terrainElevation(TerrainType.MOUNTAIN, tx, ty)

    val n = iso.project(tx - 0.12f, ty - 0.12f, baseZ)
    val e = iso.project(tx + 1.12f, ty - 0.12f, baseZ)
    val s = iso.project(tx + 1.12f, ty + 1.12f, baseZ)
    val w = iso.project(tx - 0.12f, ty + 1.12f, baseZ)
    val peak = iso.project(tx + 0.48f, ty + 0.46f, baseZ + heightZ)

    // Cast SE mountain shadow
    drawIsoCastShadow(iso, tx.toFloat(), ty.toFloat(), tx + 1f, ty + 1f, heightZ * 0.65f, baseZ, alpha = 0.34f)

    // Back sunlit shoulder
    val backLeft = Path().apply { moveTo(n.x, n.y); lineTo(w.x, w.y); lineTo(peak.x, peak.y); close() }
    val backRight = Path().apply { moveTo(n.x, n.y); lineTo(e.x, e.y); lineTo(peak.x, peak.y); close() }
    val frontLeft = Path().apply { moveTo(w.x, w.y); lineTo(s.x, s.y); lineTo(peak.x, peak.y); close() }
    val frontRight = Path().apply { moveTo(s.x, s.y); lineTo(e.x, e.y); lineTo(peak.x, peak.y); close() }

    drawPath(backLeft, color = Color(0xFF9E9689))
    drawPath(backRight, color = Color(0xFF5A5652))
    drawPath(frontLeft, brush = Brush.linearGradient(listOf(Color(0xFFB5AC9E), Color(0xFF7B7468)), peak, w))
    drawPath(frontRight, brush = Brush.linearGradient(listOf(Color(0xFF4A4850), Color(0xFF282730)), peak, e))

    // Faceted 3D snow cap on upper 38%
    val snowF = 0.62f
    fun lerpPt(a: Offset, b: Offset, t: Float) = Offset(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
    val sw = lerpPt(w, peak, snowF)
    val ss = lerpPt(s, peak, snowF)
    val se = lerpPt(e, peak, snowF)
    val snowLeft = Path().apply { moveTo(peak.x, peak.y); lineTo(sw.x, sw.y); lineTo(ss.x, ss.y); close() }
    val snowRight = Path().apply { moveTo(peak.x, peak.y); lineTo(ss.x, ss.y); lineTo(se.x, se.y); close() }
    drawPath(snowLeft, color = MountainSnow)
    drawPath(snowRight, color = Color(0xFFAFC0D4))
    drawLine(Color(0xFFE5DEC9).copy(alpha = 0.6f), peak, s, strokeWidth = 1.2f)
    drawLine(Color(0xFF1F1D26), peak, e, strokeWidth = 1.1f)
}

/**
 * Draws soft sunken worn dirt roads along the true 3D isometric ground plane.
 */
fun DrawScope.drawKingdomDirtRoads(
    gameState: GameState,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float,
    minTx: Int = 0,
    maxTx: Int = gameState.worldWidth,
    minTy: Int = 0,
    maxTy: Int = gameState.worldHeight
) {
    fun roadBetween(ax: Float, ay: Float, bx: Float, by: Float, widthTiles: Float) {
        val segMinX = minOf(ax, bx)
        val segMaxX = maxOf(ax, bx)
        val segMinY = minOf(ay, by)
        val segMaxY = maxOf(ay, by)
        if (segMaxX < minTx - 2 || segMinX > maxTx + 2 || segMaxY < minTy - 2 || segMinY > maxTy + 2) return
        val a = toScreen(ax, ay)
        val b = toScreen(bx, by)
        drawLine(DirtRoadEdge.copy(alpha = 0.45f), a, b, strokeWidth = (widthTiles + 0.16f) * tilePx)
        drawLine(DirtRoadBase.copy(alpha = 0.64f), a, b, strokeWidth = widthTiles * tilePx)
    }

    for (faction in listOf(Faction.PLAYER, Faction.ENEMY)) {
        val tc = gameState.buildings.firstOrNull { it.faction == faction && it.type == BuildingType.TOWN_CENTER } ?: continue
        val kingdom = gameState.kingdom(faction)
        gameState.resourceNodes.forEach { mine ->
            if (!mine.isFixedKingdomMine) return@forEach
            val mx = mine.tileX + 0.5f
            val my = mine.tileY + 0.5f
            if (!kingdom.territory.contains(mx, my)) return@forEach
            roadBetween(tc.centerX, tc.centerY, mx, my, 0.34f)
        }
        kingdom.settlements.forEach { s ->
            roadBetween(tc.centerX, tc.centerY, s.baseTerritory.centerX, s.baseTerritory.centerY, 0.38f)
        }
    }
}

/**
 * Draws territory borders cleanly lying flat on the tilted 3D isometric plane,
 * with raised 3D corner marker bollards on square settlement territories!
 */
fun DrawScope.drawIsoTerritory(
    iso: IsoProjector,
    territory: Territory,
    state: PeaceWarState,
    faction: Faction,
    time: Float,
    isSettlement: Boolean = false,
    customColor: Color? = null,
    customGlow: Color? = null,
    cachedDashEffect: PathEffect? = null
) {
    val baseColor = customGlow ?: if (faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val borderBase = customColor ?: if (faction == Faction.PLAYER) EmeraldPeace else baseColor
    val ringColor = when {
        isSettlement -> customColor ?: if (state == PeaceWarState.WAR) CrimsonEnemy else AmberReturning
        state == PeaceWarState.PEACE -> if (faction == Faction.PLAYER) EmeraldPeace else borderBase
        state == PeaceWarState.RETURNING_TO_PEACE -> AmberReturning
        else -> CrimsonEnemy
    }
    val pulse = if (state == PeaceWarState.WAR) 0.70f + sin(time * 5f) * 0.22f else 0.86f
    val strokeWidth = if (isSettlement) 3.0f else 3.4f
    val dashEffect = cachedDashEffect ?: PathEffect.dashPathEffect(if (isSettlement) floatArrayOf(12f, 7f) else floatArrayOf(18f, 10f))
    val z = 0.08f

    if (territory.isSquare) {
        val x0 = territory.centerX - territory.radius
        val y0 = territory.centerY - territory.radius
        val x1 = territory.centerX + territory.radius
        val y1 = territory.centerY + territory.radius
        val n = iso.project(x0, y0, z)
        val e = iso.project(x1, y0, z)
        val s = iso.project(x1, y1, z)
        val w = iso.project(x0, y1, z)
        val diamond = Path().apply { moveTo(n.x, n.y); lineTo(e.x, e.y); lineTo(s.x, s.y); lineTo(w.x, w.y); close() }
        drawPath(diamond, color = baseColor.copy(alpha = if (isSettlement) 0.11f else 0.05f))
        drawPath(diamond, color = ringColor.copy(alpha = pulse), style = Stroke(strokeWidth, pathEffect = dashEffect))
        // 3D corner stone border bollards
        drawCylinder3D(n.x, n.y + 2f, 5.2f, 4.0f, 12f, bodyColor = ringColor, capColor = BrightGold, drawShadow = true)
        drawCylinder3D(e.x, e.y + 2f, 5.2f, 4.0f, 12f, bodyColor = ringColor, capColor = BrightGold, drawShadow = true)
        drawCylinder3D(s.x, s.y + 2f, 5.2f, 4.0f, 12f, bodyColor = ringColor, capColor = BrightGold, drawShadow = true)
        drawCylinder3D(w.x, w.y + 2f, 5.2f, 4.0f, 12f, bodyColor = ringColor, capColor = BrightGold, drawShadow = true)
    } else {
        // Isometric ellipse ring approximated with 32 segments on the tilted diamond plane
        val path = Path()
        val steps = 32
        for (i in 0..steps) {
            val a = (i.toFloat() / steps) * (Math.PI.toFloat() * 2f)
            val pt = iso.project(territory.centerX + cos(a) * territory.radius, territory.centerY + sin(a) * territory.radius, z)
            if (i == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        path.close()
        drawPath(path, color = baseColor.copy(alpha = 0.06f))
        drawPath(path, color = ringColor.copy(alpha = pulse), style = Stroke(strokeWidth, pathEffect = dashEffect))
    }
}

fun DrawScope.drawIsoExpansionZone(
    iso: IsoProjector,
    zone: ExpansionZone,
    highlightForSettlement: Boolean,
    textMeasurer: TextMeasurer,
    cachedDashEffect: PathEffect? = null,
    measureCached: ((String, TextStyle) -> TextLayoutResult)? = null
) {
    val zoneColor = when (zone.zoneType) {
        ResourceZoneType.GOLD_RICH -> BrightGold
        ResourceZoneType.FOREST_RICH -> Color(0xFF66BB6A)
        ResourceZoneType.STONE_RICH -> Color(0xFFCFD8DC)
        ResourceZoneType.FERTILE_FARM -> Color(0xFFDCE775)
        ResourceZoneType.STANDARD -> Color(0xFFBDB39A)
    }
    val x0 = zone.centerX - zone.radius
    val y0 = zone.centerY - zone.radius
    val x1 = zone.centerX + zone.radius
    val y1 = zone.centerY + zone.radius
    val n = iso.project(x0, y0, 0.07f)
    val e = iso.project(x1, y0, 0.07f)
    val s = iso.project(x1, y1, 0.07f)
    val w = iso.project(x0, y1, 0.07f)
    val diamond = Path().apply { moveTo(n.x, n.y); lineTo(e.x, e.y); lineTo(s.x, s.y); lineTo(w.x, w.y); close() }
    val dashEffect = cachedDashEffect ?: PathEffect.dashPathEffect(floatArrayOf(12f, 10f))
    drawPath(diamond, color = zoneColor.copy(alpha = if (highlightForSettlement) 0.14f else 0.03f))
    drawPath(diamond, color = zoneColor.copy(alpha = if (highlightForSettlement) 0.85f else 0.30f), style = Stroke(if (highlightForSettlement) 2.8f else 1.4f, pathEffect = dashEffect))
    if (highlightForSettlement || iso.tilePx >= 28f) {
        val c = iso.project(zone.centerX, zone.centerY, 0.07f)
        val bx = c.x - 52f
        val by = c.y - 12f
        drawRoundRect(Color(0xCC1E1A14), Offset(bx, by), Size(104f, 22f), CornerRadius(11f, 11f))
        drawRoundRect(zoneColor.copy(alpha = 0.7f), Offset(bx, by), Size(104f, 22f), CornerRadius(11f, 11f), style = Stroke(1.2f))
        val style = TextStyle(color = zoneColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        val layout = measureCached?.invoke(zone.zoneType.labelAr, style)
        if (layout != null) {
            drawText(layout, topLeft = Offset(bx + 10f, by + 3f))
        } else {
            drawText(textMeasurer, zone.zoneType.labelAr, Offset(bx + 10f, by + 3f), style = style)
        }
    }
}

/**
 * 3D isometric resource nodes anchored directly on the diamond ground plane.
 */
fun DrawScope.drawClassicResourceNode(
    node: ResourceNode,
    pos: Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float,
    textMeasurer: TextMeasurer,
    iso: IsoProjector? = null,
    measureCached: ((String, TextStyle) -> TextLayoutResult)? = null
) {
    val hash = ((node.tileX * 374761393) xor (node.tileY * 668265263)) and 0xFF
    val sizeVar = 0.92f + (hash / 255f) * 0.24f
    val ratio = if (node.isDepleted || node.remaining <= 0) 0.35f
    else (node.remaining.toFloat() / node.maxAmount.toFloat()).coerceIn(0.42f, 1f)
    val rad = tilePx * 0.44f * ratio * sizeVar

    if (selected) {
        drawOval(BrightGold.copy(alpha = 0.22f), Offset(pos.x - tilePx * 0.56f, pos.y - tilePx * 0.24f), Size(tilePx * 1.12f, tilePx * 0.54f))
        drawOval(BrightGold, Offset(pos.x - tilePx * 0.56f, pos.y - tilePx * 0.24f), Size(tilePx * 1.12f, tilePx * 0.54f), style = Stroke(3.0f))
    }

    if (node.isFixedKingdomMine && iso != null) {
        val x0 = node.tileX + 0.05f
        val y0 = node.tileY + 0.05f
        drawIsoBox3D(iso, x0, y0, x0 + 0.90f, y0 + 0.90f, 0.02f, 0.14f, Color(0xFF5A5247), topColor = Color(0xFF7D7466), outline = RoyalGold.copy(alpha = 0.9f), drawShadow = true, strokeWidth = 1.6f)
    }

    when (node.type) {
        ResourceType.WOOD -> drawLayeredTree3D(node, pos, tilePx, rad, hash, time)
        ResourceType.STONE -> drawStoneQuarry3D(node, pos, rad, tilePx, iso)
        ResourceType.GOLD -> drawMineralMine3D(node, pos, rad, tilePx, Color(0xFFFFD54F), Color(0xFF6B5318), time)
        ResourceType.IRON -> drawMineralMine3D(node, pos, rad, tilePx, Color(0xFFB0BEC5), Color(0xFF455A64), time)
        ResourceType.COPPER -> drawMineralMine3D(node, pos, rad, tilePx, Color(0xFFDF824C), Color(0xFF5D3A24), time)
        ResourceType.COAL -> drawMineralMine3D(node, pos, rad, tilePx, Color(0xFF4F4A46), Color(0xFF211E1B), time)
        ResourceType.FOOD -> {
            drawCastShadowOval3D(pos.x, pos.y + 3f, rad * 0.9f, rad * 0.4f)
            drawSphereFast(Offset(pos.x, pos.y - rad * 0.28f), radius = rad * 0.72f, color = Color(0xFF558B2F))
            drawSphereFast(Offset(pos.x - rad * 0.26f, pos.y - rad * 0.48f), radius = rad * 0.22f, color = BrightGold)
        }
    }

    if (node.isFixedKingdomMine || node.level > 1) {
        val badge = if (node.isFixedKingdomMine) "∞ م${node.level}" else "م${node.level}"
        val bw = if (node.isFixedKingdomMine) 38f else 22f
        val bx = pos.x - bw * 0.5f
        val by = pos.y + tilePx * 0.14f
        drawRoundRect(Color(0xE81C1812), Offset(bx, by), Size(bw, 14f), CornerRadius(4f, 4f))
        val style = TextStyle(color = if (node.isFixedKingdomMine) BrightGold else Color.White, fontSize = 8.5.sp, fontWeight = FontWeight.Bold)
        val layout = measureCached?.invoke(badge, style)
        if (layout != null) {
            drawText(layout, topLeft = Offset(bx + 4f, by + 1f))
        } else {
            drawText(textMeasurer, badge, Offset(bx + 4f, by + 1f), style = style)
        }
    }
}

private fun DrawScope.drawLayeredTree3D(
    node: ResourceNode,
    pos: Offset,
    tilePx: Float,
    rad: Float,
    hash: Int,
    time: Float
) {
    if (node.isPlantedTree) {
        drawOval(Color(0xFF6B4F2C).copy(alpha = 0.88f), Offset(pos.x - tilePx * 0.34f, pos.y - tilePx * 0.08f), Size(tilePx * 0.68f, tilePx * 0.28f))
    }

    if (node.isDepleted || node.remaining <= 0) {
        drawCylinder3D(pos.x, pos.y + 4f, tilePx * 0.20f, tilePx * 0.15f, tilePx * 0.16f, bodyColor = Color(0xFF5D3C22), capColor = Color(0xFFD9B27D), drawShadow = true)
        if (node.regenerationTimerSec > 0f || node.isPlantedTree) {
            drawLine(Color(0xFF43A047), Offset(pos.x + 3f, pos.y - 2f), Offset(pos.x + 6f, pos.y - tilePx * 0.24f), strokeWidth = 2.2f)
            drawSphereFast(Offset(pos.x + 7f, pos.y - tilePx * 0.26f), radius = tilePx * 0.09f, color = Color(0xFF66BB6A))
        }
        return
    }

    val sway = sin(time * 1.7f + hash) * tilePx * 0.028f
    val baseY = pos.y + 4f
    drawCastShadowOval3D(pos.x, baseY, rad * 1.02f, rad * 0.42f, offsetX = rad * 0.64f, offsetY = rad * 0.06f, alpha = 0.38f)
    drawCylinder3D(pos.x, baseY, (tilePx * 0.12f).coerceAtLeast(3.5f), (tilePx * 0.08f).coerceAtLeast(2.5f), rad * 0.96f, bodyColor = Color(0xFF634024), capColor = Color(0xFF4A2E18), drawShadow = false)

    val isConifer = hash % 3 == 0 && !node.isPlantedTree
    if (isConifer) {
        val tones = listOf(Color(0xFF1E5225), Color(0xFF2B6F33), Color(0xFF3E8E45))
        for (tier in 0..2) {
            val tierY = baseY - rad * (0.50f + tier * 0.46f)
            val tierR = rad * (0.96f - tier * 0.22f)
            val tierH = rad * (0.90f - tier * 0.08f)
            drawCone3D(pos.x + sway * (tier + 0.5f), tierY, tierR, tierH, tones[tier], Color(0xFF112E15), ryRatio = 0.34f)
        }
    } else {
        val deep = if (node.isPlantedTree) Color(0xFF1E632B) else Color(0xFF1B4B1F)
        val mid = if (node.isPlantedTree) Color(0xFF319A45) else Color(0xFF2C7630)
        val crown = if (node.isPlantedTree) Color(0xFF64D072) else Color(0xFF56AA4B)
        drawSphereFast(Offset(pos.x + rad * 0.22f + sway * 0.4f, baseY - rad * 0.96f), radius = rad * 0.68f, color = deep, outlineColor = Color(0xFF123015), highlightAmount = 0.14f)
        drawSphereFast(Offset(pos.x - rad * 0.32f + sway * 0.7f, baseY - rad * 1.10f), radius = rad * 0.58f, color = mid, outlineColor = Color(0xFF143517), highlightAmount = 0.30f)
        drawSphereFast(Offset(pos.x + rad * 0.06f + sway * 0.8f, baseY - rad * 1.28f), radius = rad * 0.66f, color = mid, highlightAmount = 0.36f)
        drawSphereFast(Offset(pos.x - rad * 0.18f + sway, baseY - rad * 1.54f), radius = rad * 0.46f, color = crown, highlightAmount = 0.48f)
    }
}

private fun DrawScope.drawStoneQuarry3D(node: ResourceNode, pos: Offset, rad: Float, tilePx: Float, iso: IsoProjector?) {
    val alpha = if (node.isDepleted || node.remaining <= 0) 0.40f else 1f
    if (iso != null) {
        val x = node.tileX.toFloat()
        val y = node.tileY.toFloat()
        drawIsoBox3D(iso, x + 0.12f, y + 0.12f, x + 0.88f, y + 0.88f, 0.05f, 0.42f, StoneMasonryDark, topColor = Color(0xFFB5B2A8), alpha = alpha, masonryCourses = 2)
        drawIsoBox3D(iso, x + 0.24f, y + 0.24f, x + 0.72f, y + 0.72f, 0.47f, 0.36f, Color(0xFFCCC9C0), topColor = Color(0xFFE4E1D9), alpha = alpha, drawShadow = false)
    } else {
        drawExtrudedBox3D(pos.x - rad * 0.8f, pos.y - rad * 0.2f, rad * 1.6f, rad * 0.5f, rad * 0.5f, StoneMasonryDark, alpha = alpha)
    }
    if (node.isFixedKingdomMine) {
        drawMineTimberFrame3D(pos.x, pos.y + 4f, tilePx, showLantern = false)
    }
}

private fun DrawScope.drawMineralMine3D(
    node: ResourceNode,
    pos: Offset,
    rad: Float,
    tilePx: Float,
    veinColor: Color,
    rockDark: Color,
    time: Float
) {
    val alpha = if (node.isDepleted || node.remaining <= 0) 0.40f else 1f
    val baseY = pos.y + 6f
    drawCastShadowOval3D(pos.x, baseY, rad * 1.05f, rad * 0.42f, offsetX = rad * 0.48f, offsetY = rad * 0.08f, alpha = 0.38f * alpha)

    val peak = Offset(pos.x - rad * 0.10f, baseY - rad * 1.48f)
    val nwSlope = Path().apply { moveTo(pos.x - rad * 0.96f, baseY); lineTo(pos.x - rad * 0.62f, baseY - rad * 0.94f); lineTo(peak.x, peak.y); lineTo(pos.x + rad * 0.14f, baseY + rad * 0.06f); close() }
    val seSlope = Path().apply { moveTo(peak.x, peak.y); lineTo(pos.x + rad * 0.62f, baseY - rad * 0.88f); lineTo(pos.x + rad * 0.98f, baseY); lineTo(pos.x + rad * 0.14f, baseY + rad * 0.06f); close() }
    drawPath(nwSlope, color = Light3D.sunlit(rockDark, 0.24f).copy(alpha = alpha))
    drawPath(seSlope, color = Light3D.crevice(rockDark, 0.34f).copy(alpha = alpha))
    drawPath(nwSlope, color = Color(0xFF1F1A14).copy(alpha = 0.65f * alpha), style = Stroke(1.2f))
    drawPath(seSlope, color = Color(0xFF1F1A14).copy(alpha = 0.65f * alpha), style = Stroke(1.2f))

    if (node.isFixedKingdomMine) {
        drawRoundRect(Color(0xFF0E0B08), Offset(pos.x - tilePx * 0.22f, baseY - tilePx * 0.46f), Size(tilePx * 0.44f, tilePx * 0.44f), CornerRadius(tilePx * 0.14f, tilePx * 0.14f))
        drawMineTimberFrame3D(pos.x, baseY, tilePx, showLantern = true)
    }

    val glint = 0.72f + sin(time * 2.8f + pos.x * 0.05f) * 0.25f
    drawSphereFast(Offset(pos.x - rad * 0.38f, baseY - rad * 0.66f), radius = rad * 0.22f, color = veinColor, alpha = alpha * glint, highlightAmount = 0.68f)
    drawSphereFast(Offset(pos.x + rad * 0.36f, baseY - rad * 0.52f), radius = rad * 0.18f, color = veinColor, alpha = alpha, highlightAmount = 0.56f)
    drawSphereFast(Offset(pos.x - rad * 0.06f, baseY - rad * 1.08f), radius = rad * 0.15f, color = veinColor, alpha = alpha * glint, highlightAmount = 0.70f)
}

private fun DrawScope.drawMineTimberFrame3D(cx: Float, baseY: Float, tilePx: Float, showLantern: Boolean) {
    val postW = (tilePx * 0.11f).coerceAtLeast(3.5f)
    val postH = tilePx * 0.48f
    drawExtrudedBox3D(cx - tilePx * 0.30f, baseY - postW * 0.4f, postW, postW * 0.4f, postH, Color(0xFF6E4A2E), sideDepth = 2.5f)
    drawExtrudedBox3D(cx + tilePx * 0.20f, baseY - postW * 0.4f, postW, postW * 0.4f, postH, Color(0xFF6E4A2E), sideDepth = 2.5f)
    drawExtrudedBox3D(cx - tilePx * 0.34f, baseY - postH, tilePx * 0.68f, postW * 0.5f, postW * 0.9f, Color(0xFF8C6239), sideDepth = 3.0f)
    if (showLantern) {
        val ly = baseY - postH * 0.72f
        drawCircle(Color(0x38FFD54F), radius = tilePx * 0.32f, center = Offset(cx, ly))
        drawCircle(Color(0x55FFD54F), radius = tilePx * 0.18f, center = Offset(cx, ly))
        drawSphereFast(Offset(cx, ly), radius = tilePx * 0.075f, color = BrightGold, highlightAmount = 0.8f)
    }
}
