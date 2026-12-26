package com.example.ui.components.renderers

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.game.model.Faction
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.LapisPlayer
import com.example.ui.theme.RoyalGold
import kotlin.math.sin

/**
 * Historical classic RTS unit renderer inspired by Empire Earth 2001.
 * Distinct human proportions, period attire/hats, tools, carried resource bundles,
 * and task-matched animations (walking, chopping, mining, building, farming, carrying).
 */
fun DrawScope.drawClassicUnit(
    u: UnitEntity,
    pos: Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float,
    customTeamColor: Color? = null,
    customTeamGlow: Color? = null
) {
    val teamColor = customTeamColor ?: if (u.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val teamBright = customTeamGlow ?: if (u.faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val dir = if (u.facingRight) 1f else -1f
    val outline = Color(0xFF1E1812)
    val rad = tilePx * (if (u.type == UnitType.DEMOLITION) 0.42f else if (u.type == UnitType.WORKER) 0.36f else 0.38f)

    // Selection ring on ground
    if (selected) {
        drawOval(
            color = BrightGold.copy(alpha = 0.25f),
            topLeft = Offset(pos.x - rad * 1.25f, pos.y - rad * 0.45f),
            size = Size(rad * 2.5f, rad * 1.1f)
        )
        drawOval(
            color = BrightGold,
            topLeft = Offset(pos.x - rad * 1.25f, pos.y - rad * 0.45f),
            size = Size(rad * 2.5f, rad * 1.1f),
            style = Stroke(width = 2.6f)
        )
    }

    // Soft team-colored foot base
    drawOval(
        color = Color(0x42000000),
        topLeft = Offset(pos.x - rad * 0.90f, pos.y + rad * 0.16f),
        size = Size(rad * 1.80f, rad * 0.72f)
    )

    val phase = u.animPhase + time * 0.5f
    val walking = u.activity == UnitActivity.MOVING ||
        u.activity == UnitActivity.RETURNING_RESOURCE ||
        u.activity == UnitActivity.RETREATING
    val bob = when {
        walking -> sin(phase * 10f) * rad * 0.12f
        u.activity == UnitActivity.GATHERING || u.activity == UnitActivity.BUILDING || u.activity == UnitActivity.REPAIRING ->
            sin(phase * 14f) * rad * 0.08f
        else -> sin(phase * 2.4f) * rad * 0.04f
    }
    val stride = if (walking) sin(phase * 10f) * rad * 0.28f else 0f
    val swingAngle = when (u.activity) {
        UnitActivity.GATHERING, UnitActivity.BUILDING, UnitActivity.REPAIRING, UnitActivity.FARMING ->
            sin(phase * 12f) * 38f * dir
        UnitActivity.ATTACKING -> sin(phase * 16f) * 32f * dir
        else -> 0f
    }

    val cx = pos.x
    val cy = pos.y + bob

    when (u.type) {
        UnitType.WORKER -> drawWorkerFigure(u, cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
        UnitType.INFANTRY -> drawInfantryFigure(cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
        UnitType.ARCHER -> drawArcherFigure(cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
        UnitType.DEMOLITION -> drawDemolitionFigure(cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
    }

    // Crisp health bar only when damaged
    if (u.hp < u.maxHp) {
        val bw = rad * 2.2f
        val r = (u.hp / u.maxHp).coerceIn(0f, 1f)
        drawRoundRect(Color(0xBB000000), Offset(cx - bw * 0.5f, cy - rad * 1.95f), Size(bw, 5.5f), CornerRadius(3f, 3f))
        drawRoundRect(
            if (u.faction == Faction.PLAYER) EmeraldPeace else CrimsonGlow,
            Offset(cx - bw * 0.5f + 1f, cy - rad * 1.95f + 1f),
            Size((bw - 2f) * r, 3.5f),
            CornerRadius(2f, 2f)
        )
    }
}

private fun DrawScope.drawWorkerFigure(
    u: UnitEntity,
    cx: Float,
    cy: Float,
    rad: Float,
    dir: Float,
    stride: Float,
    swingAngle: Float,
    teamColor: Color,
    teamBright: Color,
    outline: Color
) {
    val skin = Color(0xFFE5BC95)
    val tunic = Color(0xFFD5C4A0)
    val trousers = Color(0xFF5D4632)

    // Animated legs
    drawLine(trousers, Offset(cx - rad * 0.22f, cy + rad * 0.25f), Offset(cx - rad * 0.22f - stride, cy + rad * 0.85f), strokeWidth = 4.2f)
    drawLine(trousers, Offset(cx + rad * 0.22f, cy + rad * 0.25f), Offset(cx + rad * 0.22f + stride, cy + rad * 0.85f), strokeWidth = 4.2f)

    // Historical civilian tunic + team sash/apron
    drawRoundRect(tunic, Offset(cx - rad * 0.44f, cy - rad * 0.34f), Size(rad * 0.88f, rad * 0.82f), CornerRadius(5f, 5f))
    drawRect(teamColor, Offset(cx - rad * 0.44f, cy + rad * 0.08f), Size(rad * 0.88f, rad * 0.24f))
    drawRoundRect(outline, Offset(cx - rad * 0.44f, cy - rad * 0.34f), Size(rad * 0.88f, rad * 0.82f), CornerRadius(5f, 5f), style = Stroke(1.5f))

    // Leather belt
    drawLine(Color(0xFF4E342E), Offset(cx - rad * 0.44f, cy + rad * 0.08f), Offset(cx + rad * 0.44f, cy + rad * 0.08f), strokeWidth = 2.4f)

    // Head + worker straw/linen cap
    drawCircle(skin, radius = rad * 0.34f, center = Offset(cx, cy - rad * 0.62f))
    drawCircle(outline, radius = rad * 0.34f, center = Offset(cx, cy - rad * 0.62f), style = Stroke(1.2f))
    // Wide-brim sun hat / cloth cap with team ribbon
    drawOval(Color(0xFFB59457), Offset(cx - rad * 0.56f, cy - rad * 0.96f), Size(rad * 1.12f, rad * 0.34f))
    drawArc(teamBright, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cx - rad * 0.34f, cy - rad * 1.08f), size = Size(rad * 0.68f, rad * 0.46f))
    drawOval(outline, Offset(cx - rad * 0.56f, cy - rad * 0.96f), Size(rad * 1.12f, rad * 0.34f), style = Stroke(1.2f))

    // Carried resource bundle (clearly visible above shoulder when returning resources!)
    if (u.carryingType != null && u.carryingAmount > 0) {
        val bx = cx - dir * rad * 0.36f
        val by = cy - rad * 0.14f
        when (u.carryingType) {
            ResourceType.WOOD -> {
                drawRoundRect(Color(0xFF6D4C41), Offset(bx - rad * 0.46f, by - rad * 0.24f), Size(rad * 0.92f, rad * 0.44f), CornerRadius(4f, 4f))
                drawCircle(Color(0xFFD2AC78), radius = rad * 0.18f, center = Offset(bx + dir * rad * 0.40f, by - rad * 0.02f))
            }
            ResourceType.GOLD -> {
                drawRoundRect(Color(0xFF8C6239), Offset(bx - rad * 0.36f, by - rad * 0.28f), Size(rad * 0.72f, rad * 0.48f), CornerRadius(4f, 4f))
                drawCircle(BrightGold, radius = rad * 0.24f, center = Offset(bx, by - rad * 0.18f))
            }
            ResourceType.FOOD -> {
                drawRoundRect(Color(0xFFE0B44C), Offset(bx - rad * 0.38f, by - rad * 0.34f), Size(rad * 0.76f, rad * 0.58f), CornerRadius(8f, 8f))
            }
            ResourceType.STONE -> {
                drawRoundRect(Color(0xFFB5B2A8), Offset(bx - rad * 0.36f, by - rad * 0.28f), Size(rad * 0.72f, rad * 0.52f), CornerRadius(5f, 5f))
            }
            ResourceType.IRON, ResourceType.COPPER, ResourceType.COAL -> {
                val oreColor = when (u.carryingType) {
                    ResourceType.IRON -> Color(0xFF90A4AE)
                    ResourceType.COPPER -> Color(0xFFCF7744)
                    else -> Color(0xFF3E3A37)
                }
                drawCircle(oreColor, radius = rad * 0.32f, center = Offset(bx, by - rad * 0.08f))
            }
        }
        return
    }

    // Animated task-matched working tool
    val pivot = Offset(cx + dir * rad * 0.34f, cy - rad * 0.06f)
    rotate(degrees = swingAngle, pivot = pivot) {
        val handleEnd = Offset(pivot.x + dir * rad * 0.78f, pivot.y - rad * 0.58f)
        drawLine(Color(0xFF5D4037), pivot, handleEnd, strokeWidth = 3.2f)
        when {
            u.activity == UnitActivity.BUILDING || u.activity == UnitActivity.REPAIRING -> {
                // Carpenter hammer head
                drawRoundRect(Color(0xFFCFD8DC), Offset(handleEnd.x - rad * 0.20f, handleEnd.y - rad * 0.18f), Size(rad * 0.40f, rad * 0.28f), CornerRadius(3f, 3f))
            }
            u.activity == UnitActivity.FARMING -> {
                // Wooden hoe blade
                drawLine(Color(0xFFB0BEC5), handleEnd, Offset(handleEnd.x - dir * rad * 0.16f, handleEnd.y + rad * 0.34f), strokeWidth = 3.6f)
            }
            else -> {
                // Woodcutter axe / miner pickaxe gleaming curved blade
                val blade = Path().apply {
                    moveTo(handleEnd.x, handleEnd.y)
                    lineTo(handleEnd.x + dir * rad * 0.28f, handleEnd.y - rad * 0.16f)
                    lineTo(handleEnd.x + dir * rad * 0.20f, handleEnd.y + rad * 0.24f)
                    close()
                }
                drawPath(blade, color = Color(0xFFECEFF1))
                drawPath(blade, color = outline, style = Stroke(1.0f))
            }
        }
    }
}

private fun DrawScope.drawInfantryFigure(
    cx: Float,
    cy: Float,
    rad: Float,
    dir: Float,
    stride: Float,
    swingAngle: Float,
    teamColor: Color,
    teamBright: Color,
    outline: Color
) {
    // Striding armored legs
    drawLine(Color(0xFF455A64), Offset(cx - rad * 0.24f, cy + rad * 0.28f), Offset(cx - rad * 0.24f - stride, cy + rad * 0.88f), strokeWidth = 4.8f)
    drawLine(Color(0xFF455A64), Offset(cx + rad * 0.24f, cy + rad * 0.28f), Offset(cx + rad * 0.24f + stride, cy + rad * 0.88f), strokeWidth = 4.8f)

    // Gleaming steel breastplate + team tabard
    drawRoundRect(Color(0xFFB0BEC5), Offset(cx - rad * 0.56f, cy - rad * 0.32f), Size(rad * 1.12f, rad * 0.90f), CornerRadius(6f, 6f))
    drawRect(teamColor, Offset(cx - rad * 0.34f, cy - rad * 0.18f), Size(rad * 0.68f, rad * 0.72f))
    drawRoundRect(outline, Offset(cx - rad * 0.56f, cy - rad * 0.32f), Size(rad * 1.12f, rad * 0.90f), CornerRadius(6f, 6f), style = Stroke(1.7f))

    // Crested iron war-helmet + flowing plume
    drawCircle(Color(0xFFCFD8DC), radius = rad * 0.42f, center = Offset(cx, cy - rad * 0.64f))
    drawCircle(outline, radius = rad * 0.42f, center = Offset(cx, cy - rad * 0.64f), style = Stroke(1.6f))
    val plume = Path().apply {
        moveTo(cx, cy - rad * 1.04f)
        quadraticTo(cx - dir * rad * 0.52f, cy - rad * 1.30f, cx - dir * rad * 0.70f, cy - rad * 0.78f)
        lineTo(cx - dir * rad * 0.20f, cy - rad * 0.86f)
        close()
    }
    drawPath(plume, color = teamBright)
    drawPath(plume, color = outline, style = Stroke(1.1f))

    // Tall kite shield with golden cross emblem
    val sw = rad * 0.62f
    val sh = rad * 1.04f
    val sx = cx - dir * rad * 0.70f - sw * 0.5f
    val sy = cy - rad * 0.26f
    drawRoundRect(teamColor, Offset(sx, sy), Size(sw, sh), CornerRadius(6f, 6f))
    drawRoundRect(BrightGold, Offset(sx, sy), Size(sw, sh), CornerRadius(6f, 6f), style = Stroke(1.9f))
    drawLine(BrightGold, Offset(sx + sw * 0.5f, sy + 3f), Offset(sx + sw * 0.5f, sy + sh - 3f), strokeWidth = 1.8f)

    // Animated upright spear / halberd
    val pivot = Offset(cx + dir * rad * 0.68f, cy + rad * 0.25f)
    rotate(degrees = swingAngle * 0.6f, pivot = pivot) {
        drawLine(Color(0xFF4E342E), Offset(pivot.x, pivot.y + rad * 0.45f), Offset(pivot.x, pivot.y - rad * 1.55f), strokeWidth = 3.2f)
        val tip = Path().apply {
            moveTo(pivot.x, pivot.y - rad * 1.88f)
            lineTo(pivot.x + rad * 0.20f, pivot.y - rad * 1.38f)
            lineTo(pivot.x - rad * 0.20f, pivot.y - rad * 1.38f)
            close()
        }
        drawPath(tip, color = Color(0xFFECEFF1))
        drawPath(tip, color = outline, style = Stroke(1.2f))
    }
}

private fun DrawScope.drawArcherFigure(
    cx: Float,
    cy: Float,
    rad: Float,
    dir: Float,
    stride: Float,
    swingAngle: Float,
    teamColor: Color,
    teamBright: Color,
    outline: Color
) {
    // Striding ranger boots
    drawLine(Color(0xFF4E342E), Offset(cx - rad * 0.22f, cy + rad * 0.26f), Offset(cx - rad * 0.22f - stride, cy + rad * 0.86f), strokeWidth = 4.0f)
    drawLine(Color(0xFF4E342E), Offset(cx + rad * 0.22f, cy + rad * 0.26f), Offset(cx + rad * 0.22f + stride, cy + rad * 0.86f), strokeWidth = 4.0f)

    // Forest-green jerkin + team cloak
    drawRoundRect(Color(0xFF3E6837), Offset(cx - rad * 0.50f, cy - rad * 0.26f), Size(rad * 1.00f, rad * 0.96f), CornerRadius(5f, 5f))
    drawRoundRect(teamColor, Offset(cx - rad * 0.58f, cy - rad * 0.30f), Size(rad * 1.16f, rad * 0.38f), CornerRadius(5f, 5f))
    drawRoundRect(outline, Offset(cx - rad * 0.50f, cy - rad * 0.26f), Size(rad * 1.00f, rad * 0.96f), CornerRadius(5f, 5f), style = Stroke(1.4f))

    // Back quiver with fletched arrows
    drawLine(Color(0xFF6D4C41), Offset(cx - dir * rad * 0.58f, cy - rad * 0.72f), Offset(cx - dir * rad * 0.14f, cy + rad * 0.32f), strokeWidth = 4.6f)
    drawLine(Color.White, Offset(cx - dir * rad * 0.68f, cy - rad * 0.86f), Offset(cx - dir * rad * 0.52f, cy - rad * 0.66f), strokeWidth = 2.4f)

    // Pointed ranger hood
    val hood = Path().apply {
        moveTo(cx - dir * rad * 0.54f, cy - rad * 0.86f)
        lineTo(cx + dir * rad * 0.42f, cy - rad * 0.58f)
        lineTo(cx + dir * rad * 0.26f, cy - rad * 0.20f)
        lineTo(cx - dir * rad * 0.44f, cy - rad * 0.26f)
        close()
    }
    drawPath(hood, color = teamColor)
    drawPath(hood, color = teamBright, style = Stroke(1.2f))

    // Prominent recurve longbow + nocked arrow
    val bowX = cx + dir * rad * 0.38f
    val drawPull = if (swingAngle != 0f) rad * 0.14f else 0f
    drawArc(
        color = Color(0xFFD9A05B),
        startAngle = if (dir > 0) -78f else 102f,
        sweepAngle = 156f,
        useCenter = false,
        topLeft = Offset(bowX - rad * 0.48f, cy - rad * 0.88f),
        size = Size(rad * 1.10f, rad * 1.76f),
        style = Stroke(width = 4.0f)
    )
    drawLine(Color.White.copy(alpha = 0.9f), Offset(bowX + dir * (rad * 0.10f - drawPull), cy - rad * 0.80f), Offset(bowX + dir * (rad * 0.10f - drawPull), cy + rad * 0.80f), strokeWidth = 1.4f)
    drawLine(Color(0xFFECEFF1), Offset(cx + dir * rad * 0.10f, cy), Offset(bowX + dir * rad * 1.12f, cy), strokeWidth = 2.2f)
    drawCircle(BrightGold, radius = 2.4f, center = Offset(bowX + dir * rad * 1.12f, cy))
}

private fun DrawScope.drawDemolitionFigure(
    cx: Float,
    cy: Float,
    rad: Float,
    dir: Float,
    stride: Float,
    swingAngle: Float,
    teamColor: Color,
    teamBright: Color,
    outline: Color
) {
    // Heavy boots
    drawLine(Color(0xFF2B2622), Offset(cx - rad * 0.30f, cy + rad * 0.32f), Offset(cx - rad * 0.30f - stride, cy + rad * 0.88f), strokeWidth = 5.4f)
    drawLine(Color(0xFF2B2622), Offset(cx + rad * 0.30f, cy + rad * 0.32f), Offset(cx + rad * 0.30f + stride, cy + rad * 0.88f), strokeWidth = 5.4f)

    // Bulky riveted siege armor + team shoulder stripe
    drawRoundRect(Color(0xFF3A3531), Offset(cx - rad * 0.72f, cy - rad * 0.32f), Size(rad * 1.44f, rad * 1.14f), CornerRadius(7f, 7f))
    drawRect(teamColor, Offset(cx - rad * 0.72f, cy - rad * 0.10f), Size(rad * 1.44f, rad * 0.28f))
    drawRoundRect(outline, Offset(cx - rad * 0.72f, cy - rad * 0.32f), Size(rad * 1.44f, rad * 1.14f), CornerRadius(7f, 7f), style = Stroke(1.9f))

    // Iron siege helm
    drawCircle(Color(0xFF78909C), radius = rad * 0.44f, center = Offset(cx, cy - rad * 0.56f))
    drawCircle(outline, radius = rad * 0.44f, center = Offset(cx, cy - rad * 0.56f), style = Stroke(1.6f))
    drawLine(outline, Offset(cx - rad * 0.26f, cy - rad * 0.54f), Offset(cx + rad * 0.26f, cy - rad * 0.54f), strokeWidth = 2.6f)

    // Glowing powder keg on chest
    drawRoundRect(Color(0xFFE65100), Offset(cx - rad * 0.42f, cy + rad * 0.12f), Size(rad * 0.84f, rad * 0.60f), CornerRadius(5f, 5f))
    drawRoundRect(RoyalGold, Offset(cx - rad * 0.42f, cy + rad * 0.12f), Size(rad * 0.84f, rad * 0.60f), CornerRadius(5f, 5f), style = Stroke(1.5f))
    drawCircle(Color(0xFFFFEE58), radius = rad * 0.16f, center = Offset(cx, cy + rad * 0.06f))

    // Animated giant iron siege maul
    val pivot = Offset(cx + dir * rad * 0.38f, cy + rad * 0.36f)
    rotate(degrees = swingAngle, pivot = pivot) {
        val hTop = Offset(pivot.x + dir * rad * 0.58f, pivot.y - rad * 1.24f)
        drawLine(Color(0xFF4E342E), pivot, hTop, strokeWidth = 4.2f)
        drawRoundRect(Color(0xFFB0BEC5), Offset(hTop.x - rad * 0.44f, hTop.y - rad * 0.24f), Size(rad * 0.88f, rad * 0.48f), CornerRadius(4f, 4f))
        drawRoundRect(teamBright, Offset(hTop.x - rad * 0.44f, hTop.y - rad * 0.24f), Size(rad * 0.88f, rad * 0.48f), CornerRadius(4f, 4f), style = Stroke(1.6f))
    }
}
