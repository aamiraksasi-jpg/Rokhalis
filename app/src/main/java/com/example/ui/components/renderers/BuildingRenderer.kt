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
import com.example.ui.theme.RoofSlate
import com.example.ui.theme.RoofTerracotta
import com.example.ui.theme.RoofTimber
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.StoneMasonry
import com.example.ui.theme.StoneMasonryDark
import kotlin.math.sin

/**
 * Procedural classic-strategy building renderer (original art).
 * Every building type evolves visibly in silhouette, materials, turrets, and banners
 * as its level increases (1 -> 2 -> 3+).
 */
fun DrawScope.drawClassicBuilding(
    b: Building,
    topLeft: Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float,
    textMeasurer: TextMeasurer? = null,
    customTeamColor: Color? = null,
    customTeamGlow: Color? = null
) {
    val w = b.sizeTiles * tilePx
    val h = b.sizeTiles * tilePx
    val teamColor = customTeamColor ?: if (b.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val teamBright = customTeamGlow ?: if (b.faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val alpha = if (b.isComplete) 1f else 0.72f
    val outline = Color(0xFF211A14).copy(alpha = alpha)

    // Selection aura ring
    if (selected) {
        drawRoundRect(
            color = BrightGold.copy(alpha = 0.24f),
            topLeft = Offset(topLeft.x - 5f, topLeft.y - 5f),
            size = Size(w + 10f, h + 10f),
            cornerRadius = CornerRadius(12f, 12f)
        )
        drawRoundRect(
            color = BrightGold,
            topLeft = Offset(topLeft.x - 5f, topLeft.y - 5f),
            size = Size(w + 10f, h + 10f),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 3.2f)
        )
    }

    // Angled sunlit ground shadow (consistent top-left sun)
    if (b.type != BuildingType.FARM) {
        drawRoundRect(
            color = Color(0x46000000),
            topLeft = Offset(topLeft.x + w * 0.08f, topLeft.y + h * 0.12f),
            size = Size(w * 0.96f, h * 0.92f),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )
    }

    // Paved yard under the main buildings
    if (b.type == BuildingType.TOWN_CENTER || b.type == BuildingType.SETTLEMENT_CENTER || b.type == BuildingType.BARRACKS) {
        val cell = w / 7f
        for (row in -1..7) {
            for (col in -1..7) {
                val k = (row * 31 + col * 17 + 100) % 3
                val tone = if (k == 0) Color(0xFF9A8F78) else if (k == 1) Color(0xFF877D68) else Color(0xFF7A715E)
                drawOval(
                    tone.copy(alpha = 0.75f * alpha),
                    Offset(topLeft.x + col * cell + (row and 1) * cell * 0.4f, topLeft.y + row * cell),
                    Size(cell * 0.92f, cell * 0.80f)
                )
            }
        }
    }

    when (b.type) {
        BuildingType.TOWN_CENTER -> drawTownCenter(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
        BuildingType.SETTLEMENT_CENTER -> drawSettlementCenter(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
        BuildingType.HOUSE -> drawHouse(topLeft, w, h, 1, teamColor, teamBright, outline, alpha)
        BuildingType.STORAGE -> drawStorage(topLeft, w, h, 1, teamColor, teamBright, outline, alpha)
        BuildingType.MARKET -> drawMarket(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
        BuildingType.FARM -> drawFarm(topLeft, w, h, 1, b.farmState?.stage ?: CropStage.EMPTY, outline, time, alpha)
        BuildingType.BARRACKS -> drawBarracks(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
        BuildingType.TOWER -> drawWatchTower(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
        BuildingType.WALL -> drawWall(topLeft, w, h, 1, teamColor, teamBright, outline, alpha)
        BuildingType.GATE -> drawGate(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
        BuildingType.ROC_NEST -> drawRocNest(topLeft, w, h, 1, teamColor, teamBright, outline, time, alpha)
    }

    // Construction scaffolding overlay
    if (!b.isComplete) {
        drawScaffolding(topLeft, w, h, b.buildProgress, outline)
    }

    // Level badge & health/progress bars
    if (b.isComplete && b.level > 1 && textMeasurer != null) {
        val lx = topLeft.x + w - 22f
        val ly = topLeft.y - 4f
        drawRoundRect(
            color = Color(0xEE221C16),
            topLeft = Offset(lx, ly),
            size = Size(24f, 15f),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = BronzeBevel,
            topLeft = Offset(lx, ly),
            size = Size(24f, 15f),
            cornerRadius = CornerRadius(4f, 4f),
            style = Stroke(width = 1.2f)
        )
        drawText(
            textMeasurer = textMeasurer,
            text = "م${b.level}",
            topLeft = Offset(lx + 4f, ly + 1f),
            style = TextStyle(color = BrightGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        )
    }

    if (b.isUpgrading && b.upgradeTotalSec > 0f) {
        val ratio = (1f - b.upgradeRemainingSec / b.upgradeTotalSec).coerceIn(0f, 1f)
        drawBuildingBar(topLeft.x + 2f, topLeft.y - 16f, w - 4f, ratio, BrightGold)
    } else if (!b.isComplete) {
        drawBuildingBar(topLeft.x + 2f, topLeft.y - 10f, w - 4f, b.buildProgress, AmberReturning)
    } else if (b.hp < b.maxHp) {
        drawBuildingBar(
            topLeft.x + 2f,
            topLeft.y - 10f,
            w - 4f,
            b.hp / b.maxHp,
            if (b.faction == Faction.PLAYER) EmeraldPeace else CrimsonGlow
        )
    }
}

private fun DrawScope.drawTownCenter(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    val wallColor = (if (level >= 2) StoneMasonry else Color(0xFFB5A992)).copy(alpha = alpha)
    val wallDark = (if (level >= 2) StoneMasonryDark else Color(0xFF7D725F)).copy(alpha = alpha)
    val roofColor = (if (level >= 3) RoofSlate else if (level == 2) RoofTerracotta else RoofTimber).copy(alpha = alpha)

    // Paved courtyard plinth
    drawRoundRect(wallDark, Offset(tl.x + w * 0.03f, tl.y + h * 0.08f), Size(w * 0.94f, h * 0.88f), CornerRadius(6f, 6f))
    drawRoundRect(outline, Offset(tl.x + w * 0.03f, tl.y + h * 0.08f), Size(w * 0.94f, h * 0.88f), CornerRadius(6f, 6f), style = Stroke(1.6f))

    // Rear stone fortress wall with sunlit face
    drawRect(
        brush = Brush.verticalGradient(listOf(wallColor, wallDark), tl.y + h * 0.24f, tl.y + h * 0.84f),
        topLeft = Offset(tl.x + w * 0.14f, tl.y + h * 0.28f),
        size = Size(w * 0.72f, h * 0.56f)
    )
    drawRect(outline, Offset(tl.x + w * 0.14f, tl.y + h * 0.28f), Size(w * 0.72f, h * 0.56f), style = Stroke(1.8f))

    // Masonry courses
    for (row in 1..3) {
        val ry = tl.y + h * (0.28f + row * 0.14f)
        drawLine(outline.copy(alpha = 0.28f), Offset(tl.x + w * 0.15f, ry), Offset(tl.x + w * 0.85f, ry), strokeWidth = 1f)
    }

    // Main grand hall pitched roof
    val hallRoof = Path().apply {
        moveTo(tl.x + w * 0.08f, tl.y + h * 0.36f)
        lineTo(tl.x + w * 0.50f, tl.y + h * 0.06f)
        lineTo(tl.x + w * 0.92f, tl.y + h * 0.36f)
        close()
    }
    drawPath(hallRoof, brush = Brush.linearGradient(listOf(roofColor.copy(alpha = alpha), roofColor.copy(alpha = alpha * 0.78f)), tl, Offset(tl.x + w, tl.y + h * 0.4f)))
    drawPath(hallRoof, color = outline, style = Stroke(2f))
    // Golden ridge beam on level 2+
    drawLine(
        if (level >= 2) BrightGold.copy(alpha = alpha) else Color(0xFF4A311E).copy(alpha = alpha),
        Offset(tl.x + w * 0.50f, tl.y + h * 0.06f),
        Offset(tl.x + w * 0.50f, tl.y + h * 0.36f),
        strokeWidth = if (level >= 3) 3.4f else 2f
    )

    // Arched royal entrance gate
    drawRoundRect(Color(0xFF3B2416).copy(alpha = alpha), Offset(tl.x + w * 0.40f, tl.y + h * 0.54f), Size(w * 0.20f, h * 0.30f), CornerRadius(w * 0.10f, w * 0.10f))
    drawRoundRect(if (level >= 2) RoyalGold.copy(alpha = alpha) else outline, Offset(tl.x + w * 0.40f, tl.y + h * 0.54f), Size(w * 0.20f, h * 0.30f), CornerRadius(w * 0.10f, w * 0.10f), style = Stroke(1.8f))

    // Glowing hall windows & front colonnade pillars
    drawWarmWindow(tl.x + w * 0.22f, tl.y + h * 0.48f, w * 0.10f, h * 0.14f, alpha)
    drawWarmWindow(tl.x + w * 0.68f, tl.y + h * 0.48f, w * 0.10f, h * 0.14f, alpha)
    if (level >= 2) {
        for (px in listOf(0.35f, 0.63f)) {
            drawRect(StoneMasonry.copy(alpha = alpha), Offset(tl.x + w * px, tl.y + h * 0.38f), Size(w * 0.045f, h * 0.46f))
            drawRect(outline, Offset(tl.x + w * px, tl.y + h * 0.38f), Size(w * 0.045f, h * 0.46f), style = Stroke(1f))
        }
    }

    // Side corner turrets (added at level 2, taller with golden domes at level 3+)
    if (level >= 2) {
        for (tx in listOf(0.06f, 0.78f)) {
            val topY = if (level >= 3) tl.y + h * 0.06f else tl.y + h * 0.20f
            val tw = w * 0.16f
            val th = (tl.y + h * 0.86f) - topY
            drawRect(wallColor, Offset(tl.x + w * tx, topY), Size(tw, th))
            drawRect(outline, Offset(tl.x + w * tx, topY), Size(tw, th), style = Stroke(1.5f))
            drawBattlements(tl.x + w * tx, topY, tw, h * 0.06f, wallColor, outline, 3)
            if (level >= 3) {
                // Conical royal spire
                val spire = Path().apply {
                    moveTo(tl.x + w * tx - 2f, topY)
                    lineTo(tl.x + w * tx + tw * 0.5f, topY - h * 0.16f)
                    lineTo(tl.x + w * tx + tw + 2f, topY)
                    close()
                }
                drawPath(spire, color = teamColor.copy(alpha = alpha))
                drawPath(spire, color = BrightGold.copy(alpha = alpha), style = Stroke(1.4f))
            }
        }
    }

    // Central imperial dome/spire on level 3+
    if (level >= 3) {
        drawCircle(RoyalGold.copy(alpha = alpha), radius = w * 0.11f, center = Offset(tl.x + w * 0.5f, tl.y + h * 0.12f))
        drawCircle(outline, radius = w * 0.11f, center = Offset(tl.x + w * 0.5f, tl.y + h * 0.12f), style = Stroke(1.6f))
    }

    // Fluttering royal banner
    drawBanner(tl.x + w * 0.50f, tl.y + h * 0.08f, h * 0.24f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    // Shield crest over gate
    drawCircle(teamColor.copy(alpha = alpha), radius = w * 0.07f, center = Offset(tl.x + w * 0.5f, tl.y + h * 0.44f))
    drawCircle(BrightGold.copy(alpha = alpha), radius = w * 0.07f, center = Offset(tl.x + w * 0.5f, tl.y + h * 0.44f), style = Stroke(1.4f))
}

private fun DrawScope.drawSettlementCenter(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    val wall = (if (level >= 2) StoneMasonry else Color(0xFFBBA888)).copy(alpha = alpha)
    val timber = RoofTimber.copy(alpha = alpha)
    val roof = (if (level >= 3) RoofTerracotta else Color(0xFF7D5030)).copy(alpha = alpha)

    // Timber palisade compound border
    drawRoundRect(Color(0xFF8C7351).copy(alpha = alpha), Offset(tl.x + w * 0.05f, tl.y + h * 0.12f), Size(w * 0.90f, h * 0.82f), CornerRadius(6f, 6f))
    drawRoundRect(timber, Offset(tl.x + w * 0.05f, tl.y + h * 0.12f), Size(w * 0.90f, h * 0.82f), CornerRadius(6f, 6f), style = Stroke(if (level >= 2) 4f else 2.5f))

    // Outpost wooden-and-stone keep
    drawRect(wall, Offset(tl.x + w * 0.16f, tl.y + h * 0.32f), Size(w * 0.68f, h * 0.50f))
    drawRect(outline, Offset(tl.x + w * 0.16f, tl.y + h * 0.32f), Size(w * 0.68f, h * 0.50f), style = Stroke(1.6f))

    // Pitched frontier roof
    val p = Path().apply {
        moveTo(tl.x + w * 0.10f, tl.y + h * 0.36f)
        lineTo(tl.x + w * 0.50f, tl.y + h * 0.12f)
        lineTo(tl.x + w * 0.90f, tl.y + h * 0.36f)
        close()
    }
    drawPath(p, color = roof)
    drawPath(p, color = outline, style = Stroke(1.8f))

    // Timber cross-beams
    drawLine(timber, Offset(tl.x + w * 0.18f, tl.y + h * 0.52f), Offset(tl.x + w * 0.82f, tl.y + h * 0.52f), strokeWidth = 2.4f)
    // Door
    drawRoundRect(Color(0xFF3A2516).copy(alpha = alpha), Offset(tl.x + w * 0.42f, tl.y + h * 0.56f), Size(w * 0.16f, h * 0.26f), CornerRadius(5f, 5f))
    // Watchtower on level 2+
    if (level >= 2) {
        drawRect(StoneMasonryDark.copy(alpha = alpha), Offset(tl.x + w * 0.72f, tl.y + h * 0.12f), Size(w * 0.19f, h * 0.70f))
        drawRect(outline, Offset(tl.x + w * 0.72f, tl.y + h * 0.12f), Size(w * 0.19f, h * 0.70f), style = Stroke(1.4f))
        drawBattlements(tl.x + w * 0.72f, tl.y + h * 0.12f, w * 0.19f, h * 0.07f, wall, outline, 3)
    }
    // Stacked supply crates outside outpost
    drawRect(Color(0xFF9E703E).copy(alpha = alpha), Offset(tl.x + w * 0.10f, tl.y + h * 0.68f), Size(w * 0.14f, h * 0.14f))
    drawRect(outline, Offset(tl.x + w * 0.10f, tl.y + h * 0.68f), Size(w * 0.14f, h * 0.14f), style = Stroke(1f))

    // Flagpole & team banner
    drawBanner(tl.x + w * 0.24f, tl.y + h * 0.22f, h * 0.28f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    // Warm beacon lantern at peak
    drawCircle(BrightGold.copy(alpha = alpha * 0.9f), radius = w * 0.055f, center = Offset(tl.x + w * 0.5f, tl.y + h * 0.24f))
}

private fun DrawScope.drawHouse(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    alpha: Float
) {
    val wall = (if (level >= 2) StoneMasonry else Color(0xFFD5C7AD)).copy(alpha = alpha)
    val roof = (if (level >= 3) RoofSlate else if (level == 2) RoofTerracotta else Color(0xFF8C5A34)).copy(alpha = alpha)

    // Wall base
    val topY = if (level >= 2) tl.y + h * 0.34f else tl.y + h * 0.42f
    drawRect(wall, Offset(tl.x + w * 0.14f, topY), Size(w * 0.72f, (tl.y + h * 0.88f) - topY))
    drawRect(outline, Offset(tl.x + w * 0.14f, topY), Size(w * 0.72f, (tl.y + h * 0.88f) - topY), style = Stroke(1.6f))

    // Timber Tudor beams on level 2+
    if (level >= 2) {
        drawLine(RoofTimber.copy(alpha = alpha), Offset(tl.x + w * 0.14f, tl.y + h * 0.60f), Offset(tl.x + w * 0.86f, tl.y + h * 0.60f), strokeWidth = 2f)
        drawLine(RoofTimber.copy(alpha = alpha), Offset(tl.x + w * 0.36f, topY), Offset(tl.x + w * 0.36f, tl.y + h * 0.88f), strokeWidth = 1.6f)
        drawLine(RoofTimber.copy(alpha = alpha), Offset(tl.x + w * 0.64f, topY), Offset(tl.x + w * 0.64f, tl.y + h * 0.88f), strokeWidth = 1.6f)
    }

    // Pitched shingle roof
    val rPath = Path().apply {
        moveTo(tl.x + w * 0.06f, topY + 2f)
        lineTo(tl.x + w * 0.50f, tl.y + h * (if (level >= 3) 0.08f else 0.15f))
        lineTo(tl.x + w * 0.94f, topY + 2f)
        close()
    }
    drawPath(rPath, color = Color(0xFFB8934F).copy(alpha = alpha))
    for (i in 0..12) {
        val t = i / 12f
        drawLine(
            Color(0xFF7A5C2C).copy(alpha = alpha * 0.8f),
            Offset(tl.x + w * 0.50f, tl.y + h * 0.16f),
            Offset(tl.x + w * (0.09f + 0.82f * t), topY),
            strokeWidth = 1.4f
        )
    }
    drawPath(rPath, color = outline, style = Stroke(1.8f))

    // Chimney on level 2+
    if (level >= 2) {
        drawRect(StoneMasonryDark.copy(alpha = alpha), Offset(tl.x + w * 0.68f, tl.y + h * 0.12f), Size(w * 0.12f, h * 0.22f))
        drawRect(outline, Offset(tl.x + w * 0.68f, tl.y + h * 0.12f), Size(w * 0.12f, h * 0.22f), style = Stroke(1.2f))
    }

    // Door & glowing windows
    drawRoundRect(Color(0xFF4A2E1A).copy(alpha = alpha), Offset(tl.x + w * 0.43f, tl.y + h * 0.64f), Size(w * 0.14f, h * 0.24f), CornerRadius(3f, 3f))
    drawWarmWindow(tl.x + w * 0.22f, tl.y + h * 0.60f, w * 0.12f, h * 0.12f, alpha)
    drawWarmWindow(tl.x + w * 0.66f, tl.y + h * 0.60f, w * 0.12f, h * 0.12f, alpha)
    if (level >= 2) {
        drawWarmWindow(tl.x + w * 0.44f, tl.y + h * 0.42f, w * 0.12f, h * 0.11f, alpha)
    }
    // Team pennant trim
    drawRect(teamColor.copy(alpha = alpha), Offset(tl.x + w * 0.14f, topY), Size(w * 0.72f, h * 0.05f))
    if (level >= 3) {
        drawCircle(teamBright.copy(alpha = alpha), radius = w * 0.05f, center = Offset(tl.x + w * 0.50f, tl.y + h * 0.10f))
    }
}

private fun DrawScope.drawStorage(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    alpha: Float
) {
    val wall = (if (level >= 3) StoneMasonry else Color(0xFFA88960)).copy(alpha = alpha)
    val roof = (if (level >= 3) RoofSlate else RoofTimber).copy(alpha = alpha)

    // Stone foundation
    drawRect(StoneMasonryDark.copy(alpha = alpha), Offset(tl.x + w * 0.06f, tl.y + h * 0.66f), Size(w * 0.88f, h * 0.26f))
    // Main granary/warehouse hall
    drawRect(wall, Offset(tl.x + w * 0.10f, tl.y + h * 0.30f), Size(w * 0.80f, h * 0.56f))
    drawRect(outline, Offset(tl.x + w * 0.10f, tl.y + h * 0.30f), Size(w * 0.80f, h * 0.56f), style = Stroke(1.8f))

    // Sloped warehouse roof
    val p = Path().apply {
        moveTo(tl.x + w * 0.04f, tl.y + h * 0.34f)
        lineTo(tl.x + w * 0.24f, tl.y + h * 0.14f)
        lineTo(tl.x + w * 0.76f, tl.y + h * 0.14f)
        lineTo(tl.x + w * 0.96f, tl.y + h * 0.34f)
        close()
    }
    drawPath(p, color = roof)
    drawPath(p, color = outline, style = Stroke(1.8f))

    // Heavy double cargo doors
    drawRect(Color(0xFF432A18).copy(alpha = alpha), Offset(tl.x + w * 0.34f, tl.y + h * 0.52f), Size(w * 0.32f, h * 0.34f))
    drawLine(outline, Offset(tl.x + w * 0.50f, tl.y + h * 0.52f), Offset(tl.x + w * 0.50f, tl.y + h * 0.86f), strokeWidth = 1.6f)

    // Visible resource crates, barrels, and grain sacks outside
    drawRect(Color(0xFFB5803F).copy(alpha = alpha), Offset(tl.x + w * 0.12f, tl.y + h * 0.68f), Size(w * 0.16f, h * 0.16f))
    drawRect(outline, Offset(tl.x + w * 0.12f, tl.y + h * 0.68f), Size(w * 0.16f, h * 0.16f), style = Stroke(1f))
    drawCircle(RoyalGold.copy(alpha = alpha), radius = w * 0.08f, center = Offset(tl.x + w * 0.80f, tl.y + h * 0.76f))
    drawCircle(outline, radius = w * 0.08f, center = Offset(tl.x + w * 0.80f, tl.y + h * 0.76f), style = Stroke(1f))

    // Extra side silo on level 2+
    if (level >= 2) {
        drawRoundRect(StoneMasonry.copy(alpha = alpha), Offset(tl.x + w * 0.78f, tl.y + h * 0.22f), Size(w * 0.18f, h * 0.62f), CornerRadius(6f, 6f))
        drawRoundRect(outline, Offset(tl.x + w * 0.78f, tl.y + h * 0.22f), Size(w * 0.18f, h * 0.62f), CornerRadius(6f, 6f), style = Stroke(1.3f))
    }
    if (level >= 4) {
        drawCircle(RoyalGold.copy(alpha = alpha), radius = w * 0.09f, center = Offset(tl.x + w * 0.50f, tl.y + h * 0.16f))
    }
    // Team stripe awning
    drawRect(teamColor.copy(alpha = alpha), Offset(tl.x + w * 0.10f, tl.y + h * 0.34f), Size(w * 0.80f, h * 0.08f))
    drawLine(teamBright.copy(alpha = alpha), Offset(tl.x + w * 0.10f, tl.y + h * 0.42f), Offset(tl.x + w * 0.90f, tl.y + h * 0.42f), strokeWidth = 1.4f)
}

private fun DrawScope.drawMarket(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    // Cobblestone bazaar square
    drawRoundRect(Color(0xFFC5B9A0).copy(alpha = alpha), Offset(tl.x + w * 0.04f, tl.y + h * 0.08f), Size(w * 0.92f, h * 0.86f), CornerRadius(6f, 6f))
    drawRoundRect(outline, Offset(tl.x + w * 0.04f, tl.y + h * 0.08f), Size(w * 0.92f, h * 0.86f), CornerRadius(6f, 6f), style = Stroke(1.5f))

    // Four striped market stall awnings (classic Empire Earth bazaar look)
    val awningColors = listOf(teamColor, RoofTerracotta, RoyalGold, EmeraldPeace)
    val stalls = listOf(
        Offset(0.08f, 0.16f),
        Offset(0.54f, 0.16f),
        Offset(0.08f, 0.54f),
        Offset(0.54f, 0.54f)
    )
    stalls.forEachIndexed { i, rel ->
        val sx = tl.x + w * rel.x
        val sy = tl.y + h * rel.y
        val sw = w * 0.38f
        val sh = h * 0.30f
        drawRect(awningColors[i % awningColors.size].copy(alpha = alpha), Offset(sx, sy), Size(sw, sh))
        // Awning stripes
        drawLine(Color.White.copy(alpha = 0.45f * alpha), Offset(sx + sw * 0.33f, sy), Offset(sx + sw * 0.33f, sy + sh), strokeWidth = 3f)
        drawLine(Color.White.copy(alpha = 0.45f * alpha), Offset(sx + sw * 0.66f, sy), Offset(sx + sw * 0.66f, sy + sh), strokeWidth = 3f)
        drawRect(outline, Offset(sx, sy), Size(sw, sh), style = Stroke(1.4f))
        // Wooden counter below awning
        drawRect(Color(0xFF6B4728).copy(alpha = alpha), Offset(sx + 2f, sy + sh), Size(sw - 4f, sh * 0.28f))
    }

    // Central golden trade fountain / coin emblem on level 2+
    drawCircle(if (level >= 2) BrightGold.copy(alpha = alpha) else BronzeBevel.copy(alpha = alpha), radius = w * 0.12f, center = Offset(tl.x + w * 0.50f, tl.y + h * 0.50f))
    drawCircle(outline, radius = w * 0.12f, center = Offset(tl.x + w * 0.50f, tl.y + h * 0.50f), style = Stroke(1.5f))
    if (level >= 3) {
        drawBanner(tl.x + w * 0.50f, tl.y + h * 0.46f, h * 0.22f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    }
}

private fun DrawScope.drawFarm(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    stage: CropStage,
    outline: Color,
    time: Float,
    alpha: Float
) {
    // Rich tilled soil plot
    val soilColor = when (stage) {
        CropStage.EMPTY -> Color(0xFF7D623C)
        CropStage.PLANTING -> Color(0xFF6E532F)
        CropStage.GROWING_1 -> Color(0xFF6A5630)
        CropStage.GROWING_2 -> Color(0xFF64512D)
        CropStage.READY_TO_HARVEST -> Color(0xFF8C7233)
    }.copy(alpha = alpha)

    drawRoundRect(soilColor, Offset(tl.x + 3f, tl.y + 3f), Size(w - 6f, h - 6f), CornerRadius(5f, 5f))

    // Split-rail wooden fence around farm
    val fenceColor = Color(0xFF5D3E22).copy(alpha = alpha)
    drawRoundRect(fenceColor, Offset(tl.x + 3f, tl.y + 3f), Size(w - 6f, h - 6f), CornerRadius(5f, 5f), style = Stroke(if (level >= 2) 3.2f else 2.2f))

    // Furrows and staged crops
    val cropSway = sin(time * 2.2f + tl.x * 0.05f) * 1.5f
    val rowCount = 4 + (level - 1).coerceAtMost(2)
    val rowSpacing = (h - 14f) / rowCount
    for (r in 0 until rowCount) {
        val ry = tl.y + 8f + r * rowSpacing
        drawLine(Color(0x553B2814), Offset(tl.x + 8f, ry + 4f), Offset(tl.x + w - 8f, ry + 4f), strokeWidth = 2f)
        when (stage) {
            CropStage.PLANTING -> {
                for (c in 0..4) {
                    val cx = tl.x + 11f + c * ((w - 22f) / 4f)
                    drawCircle(Color(0xFF7CB342).copy(alpha = alpha), radius = 2.6f, center = Offset(cx, ry + 2f))
                }
            }
            CropStage.GROWING_1 -> {
                drawLine(Color(0xFF8BC34A).copy(alpha = alpha), Offset(tl.x + 9f, ry + cropSway * 0.3f), Offset(tl.x + w - 9f, ry + cropSway * 0.3f), strokeWidth = 3.5f)
            }
            CropStage.GROWING_2 -> {
                drawLine(Color(0xFF66BB6A).copy(alpha = alpha), Offset(tl.x + 9f, ry + cropSway * 0.6f), Offset(tl.x + w - 9f, ry + cropSway * 0.6f), strokeWidth = 5.5f)
            }
            CropStage.READY_TO_HARVEST -> {
                drawLine(BrightGold.copy(alpha = alpha), Offset(tl.x + 9f, ry + cropSway), Offset(tl.x + w - 9f, ry + cropSway), strokeWidth = 7f)
                drawLine(Color(0xFFE0B44C).copy(alpha = alpha), Offset(tl.x + 9f, ry + 2f), Offset(tl.x + w - 9f, ry + 2f), strokeWidth = 2f)
            }
            CropStage.EMPTY -> Unit
        }
    }

    // Small wooden toolshed/windmill corner for level 2+
    if (level >= 2) {
        drawRect(RoofTimber.copy(alpha = alpha), Offset(tl.x + w * 0.72f, tl.y + h * 0.08f), Size(w * 0.22f, h * 0.22f))
        drawRect(outline, Offset(tl.x + w * 0.72f, tl.y + h * 0.08f), Size(w * 0.22f, h * 0.22f), style = Stroke(1.2f))
        if (level >= 3) {
            drawLine(Color.White.copy(alpha = alpha), Offset(tl.x + w * 0.72f, tl.y + h * 0.06f), Offset(tl.x + w * 0.94f, tl.y + h * 0.28f), strokeWidth = 2.2f)
            drawLine(Color.White.copy(alpha = alpha), Offset(tl.x + w * 0.94f, tl.y + h * 0.06f), Offset(tl.x + w * 0.72f, tl.y + h * 0.28f), strokeWidth = 2.2f)
        }
    }
}

private fun DrawScope.drawBarracks(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    val wall = (if (level >= 2) StoneMasonry else Color(0xFF9F9686)).copy(alpha = alpha)
    val wallDark = StoneMasonryDark.copy(alpha = alpha)
    val roof = (if (level >= 3) RoofSlate else RoofTerracotta).copy(alpha = alpha)

    // Fortified training courtyard
    drawRect(Color(0xFF8E7E63).copy(alpha = alpha), Offset(tl.x + w * 0.05f, tl.y + h * 0.12f), Size(w * 0.90f, h * 0.80f))
    // Main heavy stone garrison block
    drawRect(
        brush = Brush.verticalGradient(listOf(wall, wallDark), tl.y + h * 0.24f, tl.y + h * 0.80f),
        topLeft = Offset(tl.x + w * 0.10f, tl.y + h * 0.24f),
        size = Size(w * 0.80f, h * 0.56f)
    )
    drawRect(outline, Offset(tl.x + w * 0.10f, tl.y + h * 0.24f), Size(w * 0.80f, h * 0.56f), style = Stroke(2f))

    // Crenellations / battlements across top wall
    drawBattlements(tl.x + w * 0.10f, tl.y + h * 0.24f, w * 0.80f, h * 0.08f, wall, outline, 5)

    // Rear sloped armory roof
    val armoryRoof = Path().apply {
        moveTo(tl.x + w * 0.14f, tl.y + h * 0.24f)
        lineTo(tl.x + w * 0.50f, tl.y + h * 0.08f)
        lineTo(tl.x + w * 0.86f, tl.y + h * 0.24f)
        close()
    }
    drawPath(armoryRoof, color = roof)
    drawPath(armoryRoof, color = outline, style = Stroke(1.6f))

    // Iron-barred garrison gate
    drawRoundRect(Color(0xFF2B1D14).copy(alpha = alpha), Offset(tl.x + w * 0.36f, tl.y + h * 0.50f), Size(w * 0.28f, h * 0.30f), CornerRadius(6f, 6f))
    drawLine(Color(0xFFB0BEC5).copy(alpha = alpha), Offset(tl.x + w * 0.45f, tl.y + h * 0.52f), Offset(tl.x + w * 0.45f, tl.y + h * 0.79f), strokeWidth = 1.6f)
    drawLine(Color(0xFFB0BEC5).copy(alpha = alpha), Offset(tl.x + w * 0.55f, tl.y + h * 0.52f), Offset(tl.x + w * 0.55f, tl.y + h * 0.79f), strokeWidth = 1.6f)

    // Crossed swords emblem above gate
    drawLine(Color(0xFFECEFF1).copy(alpha = alpha), Offset(tl.x + w * 0.40f, tl.y + h * 0.32f), Offset(tl.x + w * 0.60f, tl.y + h * 0.46f), strokeWidth = 2.6f)
    drawLine(Color(0xFFECEFF1).copy(alpha = alpha), Offset(tl.x + w * 0.60f, tl.y + h * 0.32f), Offset(tl.x + w * 0.40f, tl.y + h * 0.46f), strokeWidth = 2.6f)

    // Corner bastions on level 2+
    if (level >= 2) {
        for (bx in listOf(0.05f, 0.79f)) {
            drawRect(wallDark, Offset(tl.x + w * bx, tl.y + h * 0.16f), Size(w * 0.16f, h * 0.68f))
            drawRect(outline, Offset(tl.x + w * bx, tl.y + h * 0.16f), Size(w * 0.16f, h * 0.68f), style = Stroke(1.4f))
            drawBattlements(tl.x + w * bx, tl.y + h * 0.16f, w * 0.16f, h * 0.06f, wall, outline, 2)
        }
    }
    // Banners flanking entrance
    drawBanner(tl.x + w * 0.22f, tl.y + h * 0.28f, h * 0.22f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    if (level >= 3) {
        drawBanner(tl.x + w * 0.78f, tl.y + h * 0.28f, h * 0.22f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time + 1.2f, outline)
    }
}

private fun DrawScope.drawWatchTower(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    val wall = (if (level >= 2) StoneMasonry else Color(0xFFA79C87)).copy(alpha = alpha)
    val wallDark = StoneMasonryDark.copy(alpha = alpha)
    val heightBoost = (level - 1) * h * 0.08f

    // Stone tower shaft tapering slightly upward
    val shaft = Path().apply {
        moveTo(tl.x + w * 0.18f, tl.y + h * 0.90f)
        lineTo(tl.x + w * 0.26f, tl.y + h * 0.28f - heightBoost)
        lineTo(tl.x + w * 0.74f, tl.y + h * 0.28f - heightBoost)
        lineTo(tl.x + w * 0.82f, tl.y + h * 0.90f)
        close()
    }
    drawPath(shaft, brush = Brush.horizontalGradient(listOf(wall, wallDark), tl.x + w * 0.2f, tl.x + w * 0.8f))
    drawPath(shaft, color = outline, style = Stroke(1.8f))

    for (row in 1..6) {
        val y = tl.y + h * (0.90f - row * 0.09f)
        drawLine(outline.copy(alpha = 0.30f), Offset(tl.x + w * 0.25f, y), Offset(tl.x + w * 0.75f, y), strokeWidth = 1f)
    }

    // Arrow slit windows
    drawRect(Color(0xFF1F1711).copy(alpha = alpha), Offset(tl.x + w * 0.47f, tl.y + h * 0.46f - heightBoost * 0.4f), Size(w * 0.06f, h * 0.20f))

    // Overhanging wooden/stone turret crown
    val crownY = tl.y + h * 0.16f - heightBoost
    drawRect(if (level >= 2) wall else RoofTimber.copy(alpha = alpha), Offset(tl.x + w * 0.14f, crownY), Size(w * 0.72f, h * 0.18f))
    drawRect(outline, Offset(tl.x + w * 0.14f, crownY), Size(w * 0.72f, h * 0.18f), style = Stroke(1.6f))
    drawBattlements(tl.x + w * 0.14f, crownY, w * 0.72f, h * 0.08f, wall, outline, 4)

    // Conical roof on level 3+
    if (level >= 3) {
        val spire = Path().apply {
            moveTo(tl.x + w * 0.12f, crownY - h * 0.04f)
            lineTo(tl.x + w * 0.50f, crownY - h * 0.28f)
            lineTo(tl.x + w * 0.88f, crownY - h * 0.04f)
            close()
        }
        drawPath(spire, color = teamColor.copy(alpha = alpha))
        drawPath(spire, color = BrightGold.copy(alpha = alpha), style = Stroke(1.5f))
    }

    // Team banner at top
    drawBanner(tl.x + w * 0.50f, crownY - (if (level >= 3) h * 0.24f else h * 0.04f), h * 0.22f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
}

private fun DrawScope.drawRocNest(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    val cx = tl.x + w * 0.5f
    val cy = tl.y + h * 0.5f
    val r = w * 0.45f

    // Stone mountain-top landing ring
    drawCircle(StoneMasonryDark.copy(alpha = alpha), radius = r, center = Offset(cx, cy))
    drawCircle(outline, radius = r, center = Offset(cx, cy), style = Stroke(2f))
    // Woven golden twig nest ring
    drawCircle(Color(0xFF7D5324).copy(alpha = alpha), radius = r * 0.84f, center = Offset(cx, cy))
    drawCircle(BronzeBevel.copy(alpha = alpha), radius = r * 0.84f, center = Offset(cx, cy), style = Stroke(if (level >= 2) 5f else 3f))
    // Inner glowing royal perch pad
    drawCircle(
        brush = Brush.radialGradient(listOf(BrightGold.copy(alpha = 0.85f * alpha), Color(0xFF473316).copy(alpha = alpha))),
        radius = r * 0.52f,
        center = Offset(cx, cy)
    )
    // Wing emblem carved in center
    val pulse = sin(time * 3f) * 2f
    drawLine(teamBright.copy(alpha = alpha), Offset(cx - r * 0.34f, cy - pulse), Offset(cx, cy + r * 0.14f), strokeWidth = 3f)
    drawLine(teamBright.copy(alpha = alpha), Offset(cx + r * 0.34f, cy - pulse), Offset(cx, cy + r * 0.14f), strokeWidth = 3f)
    // Four golden corner braziers on level 2+
    if (level >= 2) {
        val offsets = listOf(-0.68f to -0.68f, 0.68f to -0.68f, -0.68f to 0.68f, 0.68f to 0.68f)
        offsets.forEach { (ox, oy) ->
            val p = Offset(cx + r * ox, cy + r * oy)
            drawCircle(teamColor.copy(alpha = alpha), radius = w * 0.06f, center = p)
            drawCircle(BrightGold.copy(alpha = alpha), radius = w * 0.03f, center = p)
        }
    }
}

private fun DrawScope.drawWall(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    alpha: Float
) {
    val bodyColor = (if (level >= 3) Color(0xFF8E8D8A) else if (level >= 2) StoneMasonry else Color(0xFFA0957E)).copy(alpha = alpha)
    val baseColor = StoneMasonryDark.copy(alpha = alpha)

    // Heavy stone base plinth
    drawRect(baseColor, Offset(tl.x + w * 0.02f, tl.y + h * 0.62f), Size(w * 0.96f, h * 0.34f))
    // Main masonry wall block
    drawRect(bodyColor, Offset(tl.x + w * 0.04f, tl.y + h * 0.16f), Size(w * 0.92f, h * 0.66f))
    drawRect(outline, Offset(tl.x + w * 0.04f, tl.y + h * 0.16f), Size(w * 0.92f, h * 0.66f), style = Stroke(1.8f))

    // Mortar lines / stone courses
    drawLine(outline.copy(alpha = 0.45f), Offset(tl.x + w * 0.06f, tl.y + h * 0.42f), Offset(tl.x + w * 0.94f, tl.y + h * 0.42f), strokeWidth = 1.2f)
    drawLine(outline.copy(alpha = 0.45f), Offset(tl.x + w * 0.50f, tl.y + h * 0.18f), Offset(tl.x + w * 0.50f, tl.y + h * 0.42f), strokeWidth = 1.2f)
    drawLine(outline.copy(alpha = 0.45f), Offset(tl.x + w * 0.28f, tl.y + h * 0.42f), Offset(tl.x + w * 0.28f, tl.y + h * 0.72f), strokeWidth = 1.2f)
    drawLine(outline.copy(alpha = 0.45f), Offset(tl.x + w * 0.74f, tl.y + h * 0.42f), Offset(tl.x + w * 0.74f, tl.y + h * 0.72f), strokeWidth = 1.2f)

    for (row in 0..4) {
        val y = tl.y + h * (0.40f + row * 0.08f)
        drawLine(outline.copy(alpha = 0.30f), Offset(tl.x + w * 0.05f, y), Offset(tl.x + w * 0.95f, y), strokeWidth = 1f)
        for (col in 0..4) {
            val x = tl.x + w * (0.10f + col * 0.19f + (row % 2) * 0.09f)
            drawLine(outline.copy(alpha = 0.30f), Offset(x, y), Offset(x, y + h * 0.08f), strokeWidth = 1f)
        }
    }

    // Battlements / crenellations
    drawBattlements(tl.x + w * 0.04f, tl.y + h * 0.18f, w * 0.92f, h * 0.16f, bodyColor, outline, if (level >= 2) 3 else 2)

    // Iron reinforcement band on level 3
    if (level >= 3) {
        drawRect(Color(0xFF455A64).copy(alpha = alpha), Offset(tl.x + w * 0.04f, tl.y + h * 0.58f), Size(w * 0.92f, h * 0.09f))
    }
    // Team color trim stripe
    drawRect(teamColor.copy(alpha = alpha), Offset(tl.x + w * 0.06f, tl.y + h * 0.28f), Size(w * 0.88f, h * 0.08f))
    drawLine(teamBright.copy(alpha = alpha), Offset(tl.x + w * 0.06f, tl.y + h * 0.36f), Offset(tl.x + w * 0.94f, tl.y + h * 0.36f), strokeWidth = 1.1f)
}

private fun DrawScope.drawGate(
    tl: Offset,
    w: Float,
    h: Float,
    level: Int,
    teamColor: Color,
    teamBright: Color,
    outline: Color,
    time: Float,
    alpha: Float
) {
    val stone = (if (level >= 3) Color(0xFF8C8C88) else StoneMasonry).copy(alpha = alpha)
    val towerDark = StoneMasonryDark.copy(alpha = alpha)

    // Left and right flanking gatehouse bastions
    val pillarW = w * 0.26f
    drawRect(towerDark, Offset(tl.x + w * 0.02f, tl.y + h * 0.14f), Size(pillarW, h * 0.78f))
    drawRect(stone, Offset(tl.x + w * 0.04f, tl.y + h * 0.12f), Size(pillarW - 2f, h * 0.72f))
    drawRect(outline, Offset(tl.x + w * 0.04f, tl.y + h * 0.12f), Size(pillarW - 2f, h * 0.72f), style = Stroke(1.8f))
    drawBattlements(tl.x + w * 0.04f, tl.y + h * 0.14f, pillarW - 2f, h * 0.12f, stone, outline, 2)

    val rx = tl.x + w * 0.72f
    drawRect(towerDark, Offset(rx, tl.y + h * 0.14f), Size(pillarW, h * 0.78f))
    drawRect(stone, Offset(rx + 2f, tl.y + h * 0.12f), Size(pillarW - 2f, h * 0.72f))
    drawRect(outline, Offset(rx + 2f, tl.y + h * 0.12f), Size(pillarW - 2f, h * 0.72f), style = Stroke(1.8f))
    drawBattlements(rx + 2f, tl.y + h * 0.14f, pillarW - 2f, h * 0.12f, stone, outline, 2)

    // Overhead stone bridge arch connecting the two bastions
    drawRect(stone, Offset(tl.x + w * 0.24f, tl.y + h * 0.16f), Size(w * 0.52f, h * 0.24f))
    drawRect(outline, Offset(tl.x + w * 0.24f, tl.y + h * 0.16f), Size(w * 0.52f, h * 0.24f), style = Stroke(1.6f))
    drawRect(teamColor.copy(alpha = alpha), Offset(tl.x + w * 0.24f, tl.y + h * 0.24f), Size(w * 0.52f, h * 0.09f))

    // Openable timber/iron portcullis archway (distinct from solid wall)
    val gateX = tl.x + w * 0.28f
    val gateY = tl.y + h * 0.40f
    val gateW = w * 0.44f
    val gateH = h * 0.46f
    drawRoundRect(Color(0xFF3E2716).copy(alpha = 0.88f * alpha), Offset(gateX, gateY), Size(gateW, gateH), CornerRadius(6f, 6f))
    // Iron portcullis bars
    val barColor = (if (level >= 2) Color(0xFFB0BEC5) else Color(0xFF6D4C41)).copy(alpha = alpha)
    for (i in 1..3) {
        val bx = gateX + gateW * (i / 4f)
        drawLine(barColor, Offset(bx, gateY), Offset(bx, gateY + gateH * 0.72f), strokeWidth = 2.2f)
    }
    drawLine(barColor, Offset(gateX, gateY + gateH * 0.32f), Offset(gateX + gateW, gateY + gateH * 0.32f), strokeWidth = 2.2f)
    drawLine(teamBright.copy(alpha = 0.85f * alpha), Offset(gateX, gateY + gateH * 0.74f), Offset(gateX + gateW, gateY + gateH * 0.74f), strokeWidth = 2.0f)

    // Friendly twin banners on top of gatehouse
    if (level >= 2) {
        drawBanner(tl.x + w * 0.16f, tl.y + h * 0.12f, h * 0.24f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
        drawBanner(tl.x + w * 0.84f, tl.y + h * 0.12f, h * 0.24f, teamColor.copy(alpha = alpha), teamBright.copy(alpha = alpha), time, outline)
    }
}

private fun DrawScope.drawBattlements(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    color: Color,
    outline: Color,
    count: Int
) {
    val merlonW = width / (count * 2f - 1f)
    for (i in 0 until count) {
        val mx = x + i * merlonW * 2f
        drawRect(color, Offset(mx, y - height), Size(merlonW, height))
        drawRect(outline, Offset(mx, y - height), Size(merlonW, height), style = Stroke(1f))
    }
}

private fun DrawScope.drawWarmWindow(x: Float, y: Float, w: Float, h: Float, alpha: Float) {
    drawRoundRect(Color(0xFFFFD56B).copy(alpha = 0.85f * alpha), Offset(x, y), Size(w, h), CornerRadius(2f, 2f))
    drawRoundRect(Color(0xFF3E2723).copy(alpha = alpha), Offset(x, y), Size(w, h), CornerRadius(2f, 2f), style = Stroke(1.1f))
}

private fun DrawScope.drawBanner(
    poleX: Float,
    poleBaseY: Float,
    poleH: Float,
    teamColor: Color,
    trimColor: Color,
    time: Float,
    outline: Color
) {
    val topY = poleBaseY - poleH
    drawLine(Color(0xFF4A311E), Offset(poleX, poleBaseY), Offset(poleX, topY), strokeWidth = 2.2f)
    val flutter = sin(time * 5.2f + poleX * 0.1f) * 3f
    val flag = Path().apply {
        moveTo(poleX, topY)
        lineTo(poleX + poleH * 0.78f, topY + poleH * 0.16f + flutter)
        lineTo(poleX + poleH * 0.56f, topY + poleH * 0.30f + flutter * 0.5f)
        lineTo(poleX + poleH * 0.78f, topY + poleH * 0.44f + flutter)
        lineTo(poleX, topY + poleH * 0.46f)
        close()
    }
    drawPath(flag, color = teamColor)
    drawPath(flag, color = trimColor, style = Stroke(1.2f))
    drawCircle(BrightGold, radius = 2.3f, center = Offset(poleX, topY))
    drawLine(outline.copy(alpha = 0.4f), Offset(poleX, poleBaseY), Offset(poleX, topY), strokeWidth = 0.8f)
}

private fun DrawScope.drawScaffolding(tl: Offset, w: Float, h: Float, progress: Float, outline: Color) {
    val timber = Color(0xFF8D6E48).copy(alpha = 0.85f)
    drawLine(timber, Offset(tl.x + 4f, tl.y + h - 4f), Offset(tl.x + 4f, tl.y + h * (1f - progress)), strokeWidth = 3f)
    drawLine(timber, Offset(tl.x + w - 4f, tl.y + h - 4f), Offset(tl.x + w - 4f, tl.y + h * (1f - progress)), strokeWidth = 3f)
    drawLine(outline, Offset(tl.x + 4f, tl.y + h * 0.65f), Offset(tl.x + w - 4f, tl.y + h * 0.40f), strokeWidth = 1.6f)
}

private fun DrawScope.drawBuildingBar(x: Float, y: Float, width: Float, ratio: Float, color: Color) {
    val r = ratio.coerceIn(0f, 1f)
    drawRoundRect(Color(0xCC0E0C0A), Offset(x, y), Size(width, 6f), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(x + 1f, y + 1f), Size((width - 2f) * r, 4f), CornerRadius(2f, 2f))
}
