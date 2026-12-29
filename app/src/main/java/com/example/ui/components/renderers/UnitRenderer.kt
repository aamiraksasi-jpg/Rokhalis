package com.example.ui.components.renderers

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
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
 * Volumetric 3D-shaded classic RTS unit renderer with directional NW sunlight,
 * angled SE ground contact shadows, metallic armor specular highlights,
 * beveled shields, and task-matched animations.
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
    val outline = Color(0xFF1A1410)
    val rad = tilePx * when (u.type) {
        UnitType.DEMOLITION -> 0.50f
        UnitType.INFANTRY -> 0.47f
        UnitType.ARCHER -> 0.45f
        UnitType.WORKER -> 0.39f
    }

    // Raised selection ring on ground
    if (selected) {
        drawOval(
            color = BrightGold.copy(alpha = 0.24f),
            topLeft = Offset(pos.x - rad * 1.28f, pos.y - rad * 0.44f),
            size = Size(rad * 2.56f, rad * 1.12f)
        )
        drawOval(
            color = BrightGold,
            topLeft = Offset(pos.x - rad * 1.28f, pos.y - rad * 0.44f),
            size = Size(rad * 2.56f, rad * 1.12f),
            style = Stroke(width = 2.6f)
        )
    }

    // Long soft SE directional ground cast shadow synced to NW sun
    drawCastShadowOval3D(pos.x, pos.y + rad * 0.62f, rad * 0.96f, rad * 0.38f, offsetX = rad * 0.36f, offsetY = rad * 0.08f, alpha = 0.40f)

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
        UnitType.WORKER -> drawWorkerFigure3D(u, cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
        UnitType.INFANTRY -> drawInfantryFigure3D(cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
        UnitType.ARCHER -> drawArcherFigure3D(cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
        UnitType.DEMOLITION -> drawDemolitionFigure3D(cx, cy, rad, dir, stride, swingAngle, teamColor, teamBright, outline)
    }

    if (u.hp < u.maxHp) {
        val bw = rad * 2.2f
        val r = (u.hp / u.maxHp).coerceIn(0f, 1f)
        drawRoundRect(Color(0xCC000000), Offset(cx - bw * 0.5f, cy - rad * 1.98f), Size(bw, 5.5f), CornerRadius(3f, 3f))
        drawRoundRect(
            if (u.faction == Faction.PLAYER) EmeraldPeace else CrimsonGlow,
            Offset(cx - bw * 0.5f + 1f, cy - rad * 1.98f + 1f),
            Size((bw - 2f) * r, 3.5f),
            CornerRadius(2f, 2f)
        )
    }
}

private fun DrawScope.drawTorso3D(cx: Float, cy: Float, w: Float, h: Float, baseColor: Color, outline: Color) {
    drawRoundRect(
        brush = Brush.horizontalGradient(
            listOf(Light3D.sunlit(baseColor, 0.24f), baseColor, Light3D.shaded(baseColor, 0.36f)),
            startX = cx - w * 0.5f,
            endX = cx + w * 0.5f
        ),
        topLeft = Offset(cx - w * 0.5f, cy),
        size = Size(w, h),
        cornerRadius = CornerRadius(6f, 6f)
    )
    drawRoundRect(outline, Offset(cx - w * 0.5f, cy), Size(w, h), CornerRadius(6f, 6f), style = Stroke(1.4f))
}

private fun DrawScope.drawWorkerFigure3D(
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
    val trousers = Color(0xFF5D4632)
    drawLine(trousers, Offset(cx - rad * 0.22f, cy + rad * 0.25f), Offset(cx - rad * 0.22f - stride, cy + rad * 0.85f), strokeWidth = 4.4f)
    drawLine(trousers, Offset(cx + rad * 0.22f, cy + rad * 0.25f), Offset(cx + rad * 0.22f + stride, cy + rad * 0.85f), strokeWidth = 4.4f)

    // Volumetric linen tunic + team sash
    drawTorso3D(cx, cy - rad * 0.34f, rad * 0.92f, rad * 0.82f, Color(0xFFD5C4A0), outline)
    drawRect(teamColor, Offset(cx - rad * 0.44f, cy + rad * 0.08f), Size(rad * 0.88f, rad * 0.24f))
    drawLine(Color(0xFF4E342E), Offset(cx - rad * 0.44f, cy + rad * 0.08f), Offset(cx + rad * 0.44f, cy + rad * 0.08f), strokeWidth = 2.4f)

    // Shaded 3D head & wide-brim straw cap
    drawSphere3D(Offset(cx, cy - rad * 0.62f), radius = rad * 0.35f, color = Color(0xFFE5BC95), outlineColor = outline)
    drawOval(
        brush = Brush.linearGradient(
            listOf(Color(0xFFD9B875), Color(0xFF8C6B32)),
            Offset(cx - rad * 0.56f, cy - rad * 0.96f),
            Offset(cx + rad * 0.56f, cy - rad * 0.62f)
        ),
        topLeft = Offset(cx - rad * 0.58f, cy - rad * 0.96f),
        size = Size(rad * 1.16f, rad * 0.34f)
    )
    drawArc(teamBright, startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = Offset(cx - rad * 0.34f, cy - rad * 1.08f), size = Size(rad * 0.68f, rad * 0.46f))
    drawOval(outline, Offset(cx - rad * 0.58f, cy - rad * 0.96f), Size(rad * 1.16f, rad * 0.34f), style = Stroke(1.1f))

    // Volumetric carried resource bundle
    if (u.carryingType != null && u.carryingAmount > 0) {
        val bx = cx - dir * rad * 0.36f
        val by = cy - rad * 0.14f
        when (u.carryingType) {
            ResourceType.WOOD -> {
                drawExtrudedBox3D(bx - rad * 0.46f, by - rad * 0.10f, rad * 0.92f, rad * 0.28f, rad * 0.22f, Color(0xFF6D4C41), sideDepth = 3f, drawShadow = false)
                drawSphere3D(Offset(bx + dir * rad * 0.40f, by - rad * 0.08f), radius = rad * 0.18f, color = Color(0xFFD2AC78))
            }
            ResourceType.GOLD -> {
                drawExtrudedBox3D(bx - rad * 0.36f, by - rad * 0.12f, rad * 0.72f, rad * 0.30f, rad * 0.24f, Color(0xFF8C6239), sideDepth = 3f, drawShadow = false)
                drawSphere3D(Offset(bx, by - rad * 0.24f), radius = rad * 0.24f, color = BrightGold, highlightAmount = 0.75f)
            }
            ResourceType.FOOD -> drawSphere3D(Offset(bx, by - rad * 0.10f), radius = rad * 0.36f, color = Color(0xFFE0B44C), outlineColor = outline)
            ResourceType.STONE -> drawExtrudedBox3D(bx - rad * 0.36f, by - rad * 0.12f, rad * 0.72f, rad * 0.34f, rad * 0.24f, Color(0xFFB5B2A8), sideDepth = 3f, drawShadow = false)
            ResourceType.IRON, ResourceType.COPPER, ResourceType.COAL -> {
                val oreColor = when (u.carryingType) {
                    ResourceType.IRON -> Color(0xFFB0BEC5)
                    ResourceType.COPPER -> Color(0xFFDF824C)
                    else -> Color(0xFF45403C)
                }
                drawSphere3D(Offset(bx, by - rad * 0.10f), radius = rad * 0.32f, color = oreColor, outlineColor = outline, highlightAmount = 0.6f)
            }
        }
        return
    }

    val pivot = Offset(cx + dir * rad * 0.34f, cy - rad * 0.06f)
    rotate(degrees = swingAngle, pivot = pivot) {
        val handleEnd = Offset(pivot.x + dir * rad * 0.78f, pivot.y - rad * 0.58f)
        drawLine(Color(0xFF5D4037), pivot, handleEnd, strokeWidth = 3.2f)
        when {
            u.activity == UnitActivity.BUILDING || u.activity == UnitActivity.REPAIRING -> {
                drawExtrudedBox3D(handleEnd.x - rad * 0.20f, handleEnd.y - rad * 0.08f, rad * 0.44f, rad * 0.18f, rad * 0.16f, Color(0xFFCFD8DC), sideDepth = 2.5f, drawShadow = false)
            }
            u.activity == UnitActivity.FARMING -> {
                drawLine(Color(0xFFCFD8DC), handleEnd, Offset(handleEnd.x - dir * rad * 0.16f, handleEnd.y + rad * 0.34f), strokeWidth = 3.6f)
            }
            else -> {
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

private fun DrawScope.drawInfantryFigure3D(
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
    drawLine(Color(0xFF37474F), Offset(cx - rad * 0.24f, cy + rad * 0.28f), Offset(cx - rad * 0.24f - stride, cy + rad * 0.88f), strokeWidth = 5.0f)
    drawLine(Color(0xFF37474F), Offset(cx + rad * 0.24f, cy + rad * 0.28f), Offset(cx + rad * 0.24f + stride, cy + rad * 0.88f), strokeWidth = 5.0f)

    // Cylindrical gleaming steel breastplate + team tabard
    drawTorso3D(cx, cy - rad * 0.32f, rad * 1.16f, rad * 0.90f, Color(0xFFB0BEC5), outline)
    drawRect(teamColor, Offset(cx - rad * 0.32f, cy - rad * 0.18f), Size(rad * 0.64f, rad * 0.72f))

    // Volumetric spherical steel helm with bright specular highlight + flowing plume
    drawSphere3D(Offset(cx, cy - rad * 0.64f), radius = rad * 0.43f, color = Color(0xFFCFD8DC), outlineColor = outline, highlightAmount = 0.72f)
    val plume = Path().apply {
        moveTo(cx, cy - rad * 1.04f)
        quadraticTo(cx - dir * rad * 0.54f, cy - rad * 1.32f, cx - dir * rad * 0.72f, cy - rad * 0.78f)
        lineTo(cx - dir * rad * 0.20f, cy - rad * 0.86f)
        close()
    }
    drawPath(plume, color = teamBright)
    drawPath(plume, color = outline, style = Stroke(1.0f))

    // Beveled 3D kite shield with golden boss & cross
    val sw = rad * 0.66f
    val sh = rad * 1.04f
    val sx = cx - dir * rad * 0.70f - sw * 0.5f
    val sy = cy - rad * 0.26f
    drawRoundRect(
        brush = Brush.linearGradient(
            listOf(Light3D.sunlit(teamColor, 0.26f), teamColor, Light3D.shaded(teamColor, 0.36f)),
            Offset(sx, sy),
            Offset(sx + sw, sy + sh)
        ),
        topLeft = Offset(sx, sy),
        size = Size(sw, sh),
        cornerRadius = CornerRadius(6f, 6f)
    )
    drawRoundRect(BrightGold, Offset(sx, sy), Size(sw, sh), CornerRadius(6f, 6f), style = Stroke(1.9f))
    drawLine(BrightGold, Offset(sx + sw * 0.5f, sy + 3f), Offset(sx + sw * 0.5f, sy + sh - 3f), strokeWidth = 1.8f)

    // Animated gleaming halberd / spear
    val pivot = Offset(cx + dir * rad * 0.68f, cy + rad * 0.25f)
    rotate(degrees = swingAngle * 0.6f, pivot = pivot) {
        drawLine(Color(0xFF4E342E), Offset(pivot.x, pivot.y + rad * 0.45f), Offset(pivot.x, pivot.y - rad * 1.55f), strokeWidth = 3.2f)
        val tip = Path().apply {
            moveTo(pivot.x, pivot.y - rad * 1.92f)
            lineTo(pivot.x + rad * 0.22f, pivot.y - rad * 1.38f)
            lineTo(pivot.x - rad * 0.22f, pivot.y - rad * 1.38f)
            close()
        }
        drawPath(tip, color = Color(0xFFF5F7F8))
        drawPath(tip, color = outline, style = Stroke(1.1f))
    }
}

private fun DrawScope.drawArcherFigure3D(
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
    drawLine(Color(0xFF4E342E), Offset(cx - rad * 0.22f, cy + rad * 0.26f), Offset(cx - rad * 0.22f - stride, cy + rad * 0.86f), strokeWidth = 4.2f)
    drawLine(Color(0xFF4E342E), Offset(cx + rad * 0.22f, cy + rad * 0.26f), Offset(cx + rad * 0.22f + stride, cy + rad * 0.86f), strokeWidth = 4.2f)

    drawTorso3D(cx, cy - rad * 0.26f, rad * 1.02f, rad * 0.96f, Color(0xFF3E6837), outline)
    drawRoundRect(
        brush = Brush.horizontalGradient(
            listOf(Light3D.sunlit(teamColor, 0.24f), teamColor, Light3D.shaded(teamColor, 0.30f)),
            cx - rad * 0.58f,
            cx + rad * 0.58f
        ),
        topLeft = Offset(cx - rad * 0.58f, cy - rad * 0.30f),
        size = Size(rad * 1.16f, rad * 0.38f),
        cornerRadius = CornerRadius(5f, 5f)
    )

    // Back quiver with fletched arrows
    drawLine(Color(0xFF6D4C41), Offset(cx - dir * rad * 0.58f, cy - rad * 0.72f), Offset(cx - dir * rad * 0.14f, cy + rad * 0.32f), strokeWidth = 4.6f)
    drawLine(Color.White, Offset(cx - dir * rad * 0.68f, cy - rad * 0.86f), Offset(cx - dir * rad * 0.52f, cy - rad * 0.66f), strokeWidth = 2.4f)

    // Shaded pointed ranger hood
    val hood = Path().apply {
        moveTo(cx - dir * rad * 0.54f, cy - rad * 0.86f)
        lineTo(cx + dir * rad * 0.44f, cy - rad * 0.58f)
        lineTo(cx + dir * rad * 0.26f, cy - rad * 0.20f)
        lineTo(cx - dir * rad * 0.44f, cy - rad * 0.26f)
        close()
    }
    drawPath(hood, brush = Brush.linearGradient(listOf(Light3D.sunlit(teamColor, 0.26f), teamColor, Light3D.shaded(teamColor, 0.36f)), Offset(cx - rad * 0.5f, cy - rad * 0.86f), Offset(cx + rad * 0.4f, cy - rad * 0.2f)))
    drawPath(hood, color = teamBright, style = Stroke(1.1f))

    // Recurve longbow + nocked arrow
    val bowX = cx + dir * rad * 0.38f
    val drawPull = if (swingAngle != 0f) rad * 0.14f else 0f
    drawArc(
        color = Color(0xFFE0A960),
        startAngle = if (dir > 0) -78f else 102f,
        sweepAngle = 156f,
        useCenter = false,
        topLeft = Offset(bowX - rad * 0.48f, cy - rad * 0.88f),
        size = Size(rad * 1.10f, rad * 1.76f),
        style = Stroke(width = 4.0f)
    )
    drawLine(Color.White.copy(alpha = 0.9f), Offset(bowX + dir * (rad * 0.10f - drawPull), cy - rad * 0.80f), Offset(bowX + dir * (rad * 0.10f - drawPull), cy + rad * 0.80f), strokeWidth = 1.4f)
    drawLine(Color(0xFFECEFF1), Offset(cx + dir * rad * 0.10f, cy), Offset(bowX + dir * rad * 1.12f, cy), strokeWidth = 2.2f)
    drawSphere3D(Offset(bowX + dir * rad * 1.12f, cy), radius = 2.8f, color = BrightGold)
}

private fun DrawScope.drawDemolitionFigure3D(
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
    drawLine(Color(0xFF2B2622), Offset(cx - rad * 0.30f, cy + rad * 0.32f), Offset(cx - rad * 0.30f - stride, cy + rad * 0.88f), strokeWidth = 5.4f)
    drawLine(Color(0xFF2B2622), Offset(cx + rad * 0.30f, cy + rad * 0.32f), Offset(cx + rad * 0.30f + stride, cy + rad * 0.88f), strokeWidth = 5.4f)

    // Bulky riveted 3D siege armor
    drawTorso3D(cx, cy - rad * 0.32f, rad * 1.48f, rad * 1.14f, Color(0xFF423C38), outline)
    drawRect(teamColor, Offset(cx - rad * 0.72f, cy - rad * 0.10f), Size(rad * 1.44f, rad * 0.28f))

    // Volumetric metallic siege helm
    drawSphere3D(Offset(cx, cy - rad * 0.56f), radius = rad * 0.44f, color = Color(0xFF90A4AE), outlineColor = outline, highlightAmount = 0.65f)
    drawLine(outline, Offset(cx - rad * 0.26f, cy - rad * 0.54f), Offset(cx + rad * 0.26f, cy - rad * 0.54f), strokeWidth = 2.6f)

    // Glowing cylindrical powder keg strapped to chest
    drawCylinder3D(cx, cy + rad * 0.58f, rad * 0.40f, rad * 0.40f, rad * 0.50f, bodyColor = Color(0xFFE65100), capColor = RoyalGold, drawShadow = false)
    drawSphere3D(Offset(cx, cy + rad * 0.04f), radius = rad * 0.18f, color = Color(0xFFFFEE58), highlightAmount = 0.85f)

    val pivot = Offset(cx + dir * rad * 0.38f, cy + rad * 0.36f)
    rotate(degrees = swingAngle, pivot = pivot) {
        val hTop = Offset(pivot.x + dir * rad * 0.58f, pivot.y - rad * 1.24f)
        drawLine(Color(0xFF4E342E), pivot, hTop, strokeWidth = 4.2f)
        drawExtrudedBox3D(hTop.x - rad * 0.44f, hTop.y - rad * 0.18f, rad * 0.88f, rad * 0.34f, rad * 0.26f, Color(0xFFB0BEC5), sideDepth = 3.5f, drawShadow = false, outline = teamBright)
    }
}
