package com.example.ui.components.renderers

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.CropStage
import com.example.game.model.Faction
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeBevel
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.LapisPlayer
import com.example.ui.theme.RoofTerracotta
import com.example.ui.theme.RoofTimber
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.StoneMasonry
import com.example.ui.theme.StoneMasonryDark
import kotlin.math.sin

/**
 * TRUE 2:1 Isometric 3D RTS building renderer.
 * Every structure sits on a rotated diamond footprint with a warm sunlit Left (SW) wall,
 * deeply shaded Right (SE) wall, sharp vertical corner edge, diamond-aligned 3D roofs,
 * and perspective-skewed windows/doors flushed onto the angled walls.
 * Silhouettes remain strictly level-1 across upgrades (level shown via compact badge).
 */
fun DrawScope.drawIsoBuilding(
    iso: IsoProjector,
    b: Building,
    baseZ: Float,
    selected: Boolean,
    time: Float,
    textMeasurer: TextMeasurer? = null,
    customTeamColor: Color? = null,
    customTeamGlow: Color? = null
) {
    val x0 = b.tileX.toFloat()
    val y0 = b.tileY.toFloat()
    val sz = b.sizeTiles.toFloat()
    val x1 = x0 + sz
    val y1 = y0 + sz

    val teamColor = customTeamColor ?: if (b.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val teamBright = customTeamGlow ?: if (b.faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val alpha = if (b.isComplete) 1f else 0.78f
    val outline = Color(0xFF1A1410).copy(alpha = alpha)

    // True isometric diamond selection halo
    if (selected) {
        drawIsoQuad(
            iso, x0 - 0.14f, y0 - 0.14f, x1 + 0.14f, y1 + 0.14f, baseZ + 0.02f,
            color = BrightGold.copy(alpha = 0.24f),
            strokeColor = BrightGold,
            strokeWidth = 3.0f
        )
    }

    when (b.type) {
        BuildingType.TOWN_CENTER -> drawIsoTownCenter(iso, x0, y0, x1, y1, baseZ, teamColor, teamBright, outline, time, alpha)
        BuildingType.SETTLEMENT_CENTER -> drawIsoSettlementCenter(iso, x0, y0, x1, y1, baseZ, teamColor, teamBright, outline, time, alpha)
        BuildingType.HOUSE -> drawIsoHouse(iso, x0, y0, x1, y1, baseZ, teamColor, outline, time, alpha)
        BuildingType.STORAGE -> drawIsoStorage(iso, x0, y0, x1, y1, baseZ, teamColor, outline, alpha)
        BuildingType.MARKET -> drawIsoMarket(iso, x0, y0, x1, y1, baseZ, teamColor, outline, time, alpha)
        BuildingType.FARM -> drawIsoFarm(iso, x0, y0, x1, y1, baseZ, b.farmState?.stage ?: CropStage.EMPTY, time, alpha)
        BuildingType.BARRACKS -> drawIsoBarracks(iso, x0, y0, x1, y1, baseZ, teamColor, teamBright, outline, time, alpha)
        BuildingType.TOWER -> drawIsoWatchTower(iso, x0, y0, x1, y1, baseZ, teamColor, teamBright, outline, time, alpha)
        BuildingType.WALL -> drawIsoWall(iso, x0, y0, x1, y1, baseZ, teamColor, outline, alpha)
        BuildingType.GATE -> drawIsoGate(iso, x0, y0, x1, y1, baseZ, teamColor, teamBright, outline, time, alpha)
        BuildingType.ROC_NEST -> drawIsoRocNest(iso, x0, y0, x1, y1, baseZ, teamColor, teamBright, outline, time, alpha)
    }

    // Timber construction scaffolding
    if (!b.isComplete) {
        val hZ = sz * 0.65f * b.buildProgress.coerceAtLeast(0.2f)
        val corners = listOf(x0 + 0.08f to y0 + 0.08f, x1 - 0.08f to y0 + 0.08f, x1 - 0.08f to y1 - 0.08f, x0 + 0.08f to y1 - 0.08f)
        corners.forEach { (cx, cy) ->
            drawLine(Color(0xFF9C7245), iso.project(cx, cy, baseZ), iso.project(cx, cy, baseZ + hZ), strokeWidth = 2.6f)
        }
    }

    // Level badge & HP/build/upgrade bars anchored cleanly above the 3D apex
    val apexZ = baseZ + when (b.type) {
        BuildingType.TOWN_CENTER -> 2.15f
        BuildingType.SETTLEMENT_CENTER -> 1.68f
        BuildingType.TOWER -> 2.45f
        BuildingType.BARRACKS -> 1.65f
        BuildingType.GATE -> 1.55f
        BuildingType.HOUSE, BuildingType.STORAGE -> 1.48f
        BuildingType.MARKET -> 1.05f
        BuildingType.WALL -> 1.15f
        BuildingType.ROC_NEST -> 0.85f
        BuildingType.FARM -> 0.40f
    }
    val apex = iso.project((x0 + x1) * 0.5f, (y0 + y1) * 0.5f, apexZ)
    val barW = (iso.tilePx * sz * 0.82f).coerceIn(30f, 84f)

    if (selected && b.isComplete && b.level > 1 && textMeasurer != null) {
        val lx = apex.x + barW * 0.25f
        val ly = apex.y - 16f
        drawRoundRect(Color(0xEE1E1812), Offset(lx, ly), Size(25f, 15f), CornerRadius(4f, 4f))
        drawRoundRect(BronzeBevel, Offset(lx, ly), Size(25f, 15f), CornerRadius(4f, 4f), style = Stroke(1.2f))
        drawText(textMeasurer, "م${b.level}", Offset(lx + 4f, ly + 1f), style = TextStyle(color = BrightGold, fontSize = 9.sp, fontWeight = FontWeight.Bold))
    }

    if (b.isUpgrading && b.upgradeTotalSec > 0f) {
        val ratio = (1f - b.upgradeRemainingSec / b.upgradeTotalSec).coerceIn(0f, 1f)
        drawIsoBar(apex.x - barW * 0.5f, apex.y - 10f, barW, ratio, BrightGold)
    } else if (!b.isComplete) {
        drawIsoBar(apex.x - barW * 0.5f, apex.y - 8f, barW, b.buildProgress, AmberReturning)
    } else if (b.hp < b.maxHp) {
        drawIsoBar(apex.x - barW * 0.5f, apex.y - 8f, barW, b.hp / b.maxHp, if (b.faction == Faction.PLAYER) EmeraldPeace else CrimsonGlow)
    }
}

private fun DrawScope.drawIsoTownCenter(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, teamBright: Color, outline: Color, time: Float, alpha: Float
) {
    // 1. Stepped stone courtyard terrace
    drawIsoBox3D(iso, x0 + 0.04f, y0 + 0.04f, x1 - 0.04f, y1 - 0.04f, baseZ, 0.22f, Color(0xFF948A78), topColor = Color(0xFFBDB19A), outline = outline, alpha = alpha, masonryCourses = 2)

    // 2. Main lower stone hall wing
    drawIsoBox3D(iso, x0 + 0.24f, y0 + 0.24f, x1 - 0.24f, y1 - 0.24f, baseZ + 0.22f, 0.72f, Color(0xFFC2B59C), outline = outline, alpha = alpha, drawShadow = false, masonryCourses = 3)
    drawIsoRoof3D(iso, x0 + 0.24f, y0 + 0.24f, x1 - 0.24f, y1 - 0.24f, baseZ + 0.94f, 0.58f, Color(0xFF8C4C2F), outline = outline, alpha = alpha, overhang = 0.14f)

    // 3. Central elevated royal keep tower
    val cx0 = x0 + 0.85f; val cy0 = y0 + 0.85f; val cx1 = x1 - 0.85f; val cy1 = y1 - 0.85f
    drawIsoBox3D(iso, cx0, cy0, cx1, cy1, baseZ + 0.94f, 0.72f, Color(0xFFD0C3AB), outline = outline, alpha = alpha, drawShadow = false, masonryCourses = 3)
    drawIsoRoof3D(iso, cx0, cy0, cx1, cy1, baseZ + 1.66f, 0.62f, teamColor, outline = outline, alpha = alpha, overhang = 0.12f, pyramid = true)

    // 4. Perspective-skewed grand royal gate & warm windows on angled walls
    val midX = (x0 + x1) * 0.5f; val midY = (y0 + y1) * 0.5f
    drawIsoWallOpeningLeft(iso, midX - 0.28f, midX + 0.28f, y1 - 0.24f, baseZ + 0.22f, baseZ + 0.68f, Color(0xFF1F140D), RoyalGold, alpha)
    drawIsoWallOpeningLeft(iso, x0 + 0.42f, x0 + 0.70f, y1 - 0.24f, baseZ + 0.52f, baseZ + 0.76f, Color(0xFFFFD56B), outline, alpha)
    drawIsoWallOpeningRight(iso, x1 - 0.24f, midY - 0.16f, midY + 0.16f, baseZ + 0.50f, baseZ + 0.74f, Color(0xFFFFB74D), outline, alpha)

    // 5. Team royal banners & glowing crest atop keep spire
    val topPeak = iso.project(midX, midY, baseZ + 2.28f)
    drawBanner3D(topPeak.x, topPeak.y, iso.tilePx * 0.64f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    val gateLamp = iso.project(midX, y1 - 0.20f, baseZ + 0.78f)
    drawSphere3D(gateLamp, radius = iso.tilePx * 0.11f, color = BrightGold, alpha = alpha, highlightAmount = 0.8f)
}

private fun DrawScope.drawIsoSettlementCenter(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, teamBright: Color, outline: Color, time: Float, alpha: Float
) {
    // Timber & earth frontier compound plinth
    drawIsoBox3D(iso, x0 + 0.06f, y0 + 0.06f, x1 - 0.06f, y1 - 0.06f, baseZ, 0.18f, Color(0xFF8A6E4B), topColor = Color(0xFFAB8F67), outline = outline, alpha = alpha)

    // Outpost hall with 3D pitched roof
    drawIsoBox3D(iso, x0 + 0.28f, y0 + 0.28f, x1 - 0.28f, y1 - 0.28f, baseZ + 0.18f, 0.78f, Color(0xFFC4B294), outline = outline, alpha = alpha, drawShadow = false, masonryCourses = 2)
    drawIsoRoof3D(iso, x0 + 0.28f, y0 + 0.28f, x1 - 0.28f, y1 - 0.28f, baseZ + 0.96f, 0.56f, Color(0xFF7D4E2E), outline = outline, alpha = alpha, overhang = 0.12f)

    // Stacked supply crate outside front-left wall
    drawIsoBox3D(iso, x0 + 0.18f, y1 - 0.42f, x0 + 0.48f, y1 - 0.12f, baseZ + 0.18f, 0.26f, Color(0xFFA6733E), outline = outline, alpha = alpha, drawShadow = false)

    // Front angled wooden doorway
    val midX = (x0 + x1) * 0.5f
    drawIsoWallOpeningLeft(iso, midX - 0.20f, midX + 0.20f, y1 - 0.28f, baseZ + 0.18f, baseZ + 0.62f, Color(0xFF28190E), outline, alpha)

    // Frontier banner + warm beacon
    val p = iso.project(x0 + 0.42f, y0 + 0.42f, baseZ + 1.46f)
    drawBanner3D(p.x, p.y, iso.tilePx * 0.58f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    val beacon = iso.project(midX, y1 - 0.24f, baseZ + 0.84f)
    drawSphere3D(beacon, radius = iso.tilePx * 0.10f, color = BrightGold, alpha = alpha, highlightAmount = 0.85f)
}

private fun DrawScope.drawIsoHouse(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, outline: Color, time: Float, alpha: Float
) {
    val px0 = x0 + 0.18f; val py0 = y0 + 0.18f; val px1 = x1 - 0.18f; val py1 = y1 - 0.18f
    // Stone base step
    drawIsoBox3D(iso, px0 - 0.04f, py0 - 0.04f, px1 + 0.04f, py1 + 0.04f, baseZ, 0.14f, StoneMasonryDark, outline = outline, alpha = alpha)
    // Stucco Tudor cottage walls
    drawIsoBox3D(iso, px0, py0, px1, py1, baseZ + 0.14f, 0.64f, Color(0xFFDDD0B4), outline = outline, alpha = alpha, drawShadow = false)
    // Team stripe trim near roof eave
    val tl = iso.project(px0, py1, baseZ + 0.76f)
    val tr = iso.project(px1, py1, baseZ + 0.76f)
    drawLine(teamColor.copy(alpha = alpha), tl, tr, strokeWidth = 3.2f)
    // Deep pitched 3D terracotta roof
    drawIsoRoof3D(iso, px0, py0, px1, py1, baseZ + 0.78f, 0.56f, Color(0xFF9C5834), outline = outline, alpha = alpha, overhang = 0.12f)
    // Brick chimney + gentle smoke puff
    drawIsoBox3D(iso, px1 - 0.42f, py0 + 0.12f, px1 - 0.14f, py0 + 0.40f, baseZ + 1.04f, 0.48f, Color(0xFF8C5346), outline = outline, alpha = alpha, drawShadow = false)
    val smokeOrigin = iso.project(px1 - 0.28f, py0 + 0.26f, baseZ + 1.62f)
    val drift = sin(time * 2.2f + x0) * 3f
    drawCircle(Color(0x48EAE6DC).copy(alpha = alpha * 0.55f), radius = iso.tilePx * 0.12f, center = Offset(smokeOrigin.x + drift, smokeOrigin.y))
    // Perspective-skewed door & warm windows
    val midX = (px0 + px1) * 0.5f; val midY = (py0 + py1) * 0.5f
    drawIsoWallOpeningLeft(iso, midX - 0.15f, midX + 0.15f, py1, baseZ + 0.14f, baseZ + 0.52f, Color(0xFF3E2414), outline, alpha)
    drawIsoWallOpeningRight(iso, px1, midY - 0.16f, midY + 0.16f, baseZ + 0.36f, baseZ + 0.62f, Color(0xFFFFD56B), outline, alpha)
}

private fun DrawScope.drawIsoStorage(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, outline: Color, alpha: Float
) {
    drawIsoBox3D(iso, x0 + 0.08f, y0 + 0.08f, x1 - 0.08f, y1 - 0.08f, baseZ, 0.14f, StoneMasonryDark, outline = outline, alpha = alpha)
    drawIsoBox3D(iso, x0 + 0.16f, y0 + 0.16f, x1 - 0.16f, y1 - 0.16f, baseZ + 0.14f, 0.68f, Color(0xFFB39063), outline = outline, alpha = alpha, drawShadow = false, masonryCourses = 2)
    drawIsoRoof3D(iso, x0 + 0.16f, y0 + 0.16f, x1 - 0.16f, y1 - 0.16f, baseZ + 0.82f, 0.54f, RoofTimber, outline = outline, alpha = alpha, overhang = 0.12f, ridgeAlongX = false)
    val midX = (x0 + x1) * 0.5f
    drawIsoWallOpeningLeft(iso, midX - 0.24f, midX + 0.24f, y1 - 0.16f, baseZ + 0.14f, baseZ + 0.60f, Color(0xFF3A2313), outline, alpha)
    // Team stripe awning
    drawLine(teamColor.copy(alpha = alpha), iso.project(x0 + 0.16f, y1 - 0.16f, baseZ + 0.78f), iso.project(x1 - 0.16f, y1 - 0.16f, baseZ + 0.78f), strokeWidth = 3.5f)
    // Stacked cargo crate outside
    drawIsoBox3D(iso, x0 + 0.12f, y1 - 0.42f, x0 + 0.44f, y1 - 0.10f, baseZ + 0.14f, 0.26f, Color(0xFFBA8440), outline = outline, alpha = alpha, drawShadow = false)
}

private fun DrawScope.drawIsoMarket(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, outline: Color, time: Float, alpha: Float
) {
    // Raised cobblestone bazaar plaza
    drawIsoBox3D(iso, x0 + 0.06f, y0 + 0.06f, x1 - 0.06f, y1 - 0.06f, baseZ, 0.16f, Color(0xFFADA087), topColor = Color(0xFFD1C5AC), outline = outline, alpha = alpha)
    val midX = (x0 + x1) * 0.5f; val midY = (y0 + y1) * 0.5f

    // Four 3D colorful striped bazaar stalls
    val colors = listOf(teamColor, RoofTerracotta, RoyalGold, EmeraldPeace)
    val stalls = listOf(
        Triple(x0 + 0.18f, y0 + 0.18f, 0.62f),
        Triple(midX + 0.10f, y0 + 0.18f, 0.62f),
        Triple(x0 + 0.18f, midY + 0.10f, 0.62f),
        Triple(midX + 0.10f, midY + 0.10f, 0.62f)
    )
    stalls.forEachIndexed { idx, (sx, sy, sw) ->
        drawIsoBox3D(iso, sx, sy, sx + sw, sy + sw, baseZ + 0.16f, 0.22f, Color(0xFF7D532B), outline = outline, alpha = alpha, drawShadow = false)
        drawIsoRoof3D(iso, sx, sy, sx + sw, sy + sw, baseZ + 0.38f, 0.32f, colors[idx], outline = outline, alpha = alpha, overhang = 0.06f, pyramid = true)
    }

    // Central circular 3D stone fountain with gleaming water
    val fc = iso.project(midX, midY, baseZ + 0.18f)
    drawCylinder3D(fc.x, fc.y, iso.tilePx * 0.28f, iso.tilePx * 0.28f, iso.tilePx * 0.22f, bodyColor = StoneMasonry, capColor = Color(0xFF42A5C5), alpha = alpha)
    val pulse = 0.72f + sin(time * 4f) * 0.28f
    drawSphere3D(Offset(fc.x, fc.y - iso.tilePx * 0.26f), radius = iso.tilePx * 0.09f, color = BrightGold, alpha = alpha * pulse, highlightAmount = 0.8f)
}

private fun DrawScope.drawIsoFarm(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    stage: CropStage, time: Float, alpha: Float
) {
    val soilColor = when (stage) {
        CropStage.EMPTY -> Color(0xFF7D623C)
        CropStage.PLANTING -> Color(0xFF6E532F)
        CropStage.GROWING_1 -> Color(0xFF6A5630)
        CropStage.GROWING_2 -> Color(0xFF64512D)
        CropStage.READY_TO_HARVEST -> Color(0xFF8C7233)
    }
    drawIsoBox3D(iso, x0 + 0.06f, y0 + 0.06f, x1 - 0.06f, y1 - 0.06f, baseZ, 0.08f, Color(0xFF5D4629), topColor = soilColor, outline = Color(0xFF3F2B16), alpha = alpha, drawShadow = false)

    // Raised 3D crop rows aligned to isometric diamond plane
    val sway = sin(time * 2.3f + x0) * 1.5f
    val rowCount = 4
    for (r in 0 until rowCount) {
        val ry = y0 + 0.28f + r * ((y1 - y0 - 0.56f) / (rowCount - 1).coerceAtLeast(1))
        val p0 = iso.project(x0 + 0.20f, ry, baseZ + 0.12f)
        val p1 = iso.project(x1 - 0.20f, ry, baseZ + 0.12f)
        when (stage) {
            CropStage.PLANTING -> drawLine(Color(0xFF7CB342).copy(alpha = alpha), p0, p1, strokeWidth = 2.8f)
            CropStage.GROWING_1 -> drawLine(Color(0xFF8BC34A).copy(alpha = alpha), p0, p1, strokeWidth = 4.2f)
            CropStage.GROWING_2 -> drawLine(Color(0xFF55AA48).copy(alpha = alpha), Offset(p0.x + sway * 0.4f, p0.y - 2f), Offset(p1.x + sway * 0.4f, p1.y - 2f), strokeWidth = 6.0f)
            CropStage.READY_TO_HARVEST -> drawLine(BrightGold.copy(alpha = alpha), Offset(p0.x + sway, p0.y - 3f), Offset(p1.x + sway, p1.y - 3f), strokeWidth = 7.0f)
            CropStage.EMPTY -> Unit
        }
    }
}

private fun DrawScope.drawIsoBarracks(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, teamBright: Color, outline: Color, time: Float, alpha: Float
) {
    drawIsoBox3D(iso, x0 + 0.06f, y0 + 0.06f, x1 - 0.06f, y1 - 0.06f, baseZ, 0.16f, Color(0xFF7D7059), outline = outline, alpha = alpha)
    drawIsoBox3D(iso, x0 + 0.18f, y0 + 0.18f, x1 - 0.18f, y1 - 0.18f, baseZ + 0.16f, 0.84f, Color(0xFFA9A08F), outline = outline, alpha = alpha, drawShadow = false, masonryCourses = 3)
    drawIsoRoof3D(iso, x0 + 0.30f, y0 + 0.30f, x1 - 0.30f, y1 - 0.30f, baseZ + 1.00f, 0.48f, RoofTerracotta, outline = outline, alpha = alpha, overhang = 0.08f)

    // 3D crenellated merlon blocks on front corners
    val merlonPositions = listOf(x0 + 0.18f to y1 - 0.36f, x1 - 0.36f to y1 - 0.36f, x1 - 0.36f to y0 + 0.18f)
    merlonPositions.forEach { (mx, my) ->
        drawIsoBox3D(iso, mx, my, mx + 0.18f, my + 0.18f, baseZ + 1.00f, 0.22f, Color(0xFFB5AC9B), outline = outline, alpha = alpha, drawShadow = false)
    }

    // Iron-barred garrison gate
    val midX = (x0 + x1) * 0.5f
    drawIsoWallOpeningLeft(iso, midX - 0.28f, midX + 0.28f, y1 - 0.18f, baseZ + 0.16f, baseZ + 0.68f, Color(0xFF1A120D), Color(0xFFCFD8DC), alpha)
    val flagPt = iso.project(x0 + 0.36f, y0 + 0.36f, baseZ + 1.48f)
    drawBanner3D(flagPt.x, flagPt.y, iso.tilePx * 0.58f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
}

private fun DrawScope.drawIsoWatchTower(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, teamBright: Color, outline: Color, time: Float, alpha: Float
) {
    val midX = (x0 + x1) * 0.5f; val midY = (y0 + y1) * 0.5f
    val basePt = iso.project(midX, midY, baseZ)

    // Tall soaring 3D stone tower cylinder
    drawCylinder3D(basePt.x, basePt.y + 3f, iso.tilePx * 0.44f, iso.tilePx * 0.34f, iso.tilePx * 1.42f, bodyColor = Color(0xFFB3A792), capColor = Color(0xFF9E927E), alpha = alpha)
    val crownY = basePt.y + 3f - iso.tilePx * 1.38f
    drawOval(Color(0x55090A12).copy(alpha = alpha), Offset(basePt.x - iso.tilePx * 0.42f, crownY - iso.tilePx * 0.12f), Size(iso.tilePx * 0.84f, iso.tilePx * 0.28f))
    // Overhanging timber/stone watch crown
    drawCylinder3D(basePt.x, crownY, iso.tilePx * 0.46f, iso.tilePx * 0.48f, iso.tilePx * 0.34f, bodyColor = RoofTimber, capColor = Color(0xFFA09582), drawShadow = false, alpha = alpha)
    // Dark arrow slit
    drawRoundRect(Color(0xFF14100C).copy(alpha = alpha), Offset(basePt.x - 3f, basePt.y - iso.tilePx * 0.88f), Size(6f, iso.tilePx * 0.28f), CornerRadius(2f, 2f))
    // Watch brazier + banner
    val flicker = 0.78f + sin(time * 7.2f + x0) * 0.22f
    drawCircle(Brush.radialGradient(listOf(Color(0xCCFF8F00).copy(alpha = flicker * alpha), Color.Transparent), Offset(basePt.x + 6f, crownY - iso.tilePx * 0.34f), iso.tilePx * 0.32f), radius = iso.tilePx * 0.32f, center = Offset(basePt.x + 6f, crownY - iso.tilePx * 0.34f))
    drawSphere3D(Offset(basePt.x + 6f, crownY - iso.tilePx * 0.34f), radius = iso.tilePx * 0.09f, color = BrightGold, alpha = alpha, highlightAmount = 0.85f)
    drawBanner3D(basePt.x - 6f, crownY - iso.tilePx * 0.36f, iso.tilePx * 0.56f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
}

private fun DrawScope.drawIsoWall(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, outline: Color, alpha: Float
) {
    drawIsoBox3D(iso, x0 + 0.04f, y0 + 0.04f, x1 - 0.04f, y1 - 0.04f, baseZ, 0.72f, Color(0xFFADA18A), outline = outline, alpha = alpha, masonryCourses = 3)
    // Corner crenellated stone merlons
    val merlons = listOf(x0 + 0.06f to y1 - 0.30f, x1 - 0.30f to y1 - 0.30f, x1 - 0.30f to y0 + 0.06f)
    merlons.forEach { (mx, my) ->
        drawIsoBox3D(iso, mx, my, mx + 0.22f, my + 0.22f, baseZ + 0.72f, 0.20f, Color(0xFFBDB19A), outline = outline, alpha = alpha, drawShadow = false)
    }
    drawLine(teamColor.copy(alpha = alpha), iso.project(x0 + 0.04f, y1 - 0.04f, baseZ + 0.56f), iso.project(x1 - 0.04f, y1 - 0.04f, baseZ + 0.56f), strokeWidth = 3.2f)
}

private fun DrawScope.drawIsoGate(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, teamBright: Color, outline: Color, time: Float, alpha: Float
) {
    // Left and right flanking tall gatehouse bastions
    drawIsoBox3D(iso, x0 + 0.04f, y1 - 0.42f, x0 + 0.44f, y1 - 0.04f, baseZ, 1.15f, StoneMasonry, outline = outline, alpha = alpha, masonryCourses = 3)
    drawIsoBox3D(iso, x1 - 0.44f, y0 + 0.04f, x1 - 0.04f, y0 + 0.44f, baseZ, 1.15f, StoneMasonry, outline = outline, alpha = alpha, masonryCourses = 3)
    // Connecting overhead stone gate arch bridge
    drawIsoBox3D(iso, x0 + 0.14f, y0 + 0.14f, x1 - 0.14f, y1 - 0.14f, baseZ + 0.62f, 0.38f, StoneMasonryDark, outline = outline, alpha = alpha, drawShadow = false)
    val midX = (x0 + x1) * 0.5f; val midY = (y0 + y1) * 0.5f
    val glow = 0.78f + sin(time * 5f) * 0.2f
    drawSphere3D(iso.project(midX, midY, baseZ + 1.10f), radius = iso.tilePx * 0.09f, color = teamBright, alpha = glow * alpha)
    drawLine(teamColor.copy(alpha = alpha), iso.project(x0 + 0.14f, y1 - 0.14f, baseZ + 0.90f), iso.project(x1 - 0.14f, y1 - 0.14f, baseZ + 0.90f), strokeWidth = 3.6f)
}

private fun DrawScope.drawIsoRocNest(
    iso: IsoProjector,
    x0: Float, y0: Float, x1: Float, y1: Float, baseZ: Float,
    teamColor: Color, teamBright: Color, outline: Color, time: Float, alpha: Float
) {
    val c = iso.project((x0 + x1) * 0.5f, (y0 + y1) * 0.5f, baseZ)
    drawCylinder3D(c.x, c.y + 4f, iso.tilePx * 0.88f, iso.tilePx * 0.82f, iso.tilePx * 0.36f, ryRatio = 0.50f, bodyColor = StoneMasonryDark, capColor = Color(0xFF7D5324), alpha = alpha)
    val perchY = c.y + 4f - iso.tilePx * 0.36f
    val pulse = 0.76f + sin(time * 3.0f) * 0.24f
    drawOval(Brush.radialGradient(listOf(BrightGold.copy(alpha = pulse * alpha), teamColor.copy(alpha = 0.55f * alpha), Color.Transparent), Offset(c.x, perchY), iso.tilePx * 0.58f), Offset(c.x - iso.tilePx * 0.55f, perchY - iso.tilePx * 0.26f), Size(iso.tilePx * 1.10f, iso.tilePx * 0.52f))
    drawOval(outline.copy(alpha = 0.5f), Offset(c.x - iso.tilePx * 0.72f, perchY - iso.tilePx * 0.34f), Size(iso.tilePx * 1.44f, iso.tilePx * 0.68f), style = Stroke(2.2f))
    drawLine(teamBright.copy(alpha = alpha), Offset(c.x - iso.tilePx * 0.26f, perchY), Offset(c.x, perchY + 6f), strokeWidth = 2.6f)
    drawLine(teamBright.copy(alpha = alpha), Offset(c.x + iso.tilePx * 0.26f, perchY), Offset(c.x, perchY + 6f), strokeWidth = 2.6f)
}

private fun DrawScope.drawIsoBar(x: Float, y: Float, width: Float, ratio: Float, color: Color) {
    val r = ratio.coerceIn(0f, 1f)
    drawRoundRect(Color(0xDD0E0C0A), Offset(x, y), Size(width, 6f), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(x + 1f, y + 1f), Size((width - 2f) * r, 4f), CornerRadius(2f, 2f))
}
