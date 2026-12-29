package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.model.ResourceAmounts
import com.example.game.model.ResourceType
import com.example.ui.theme.MutedSand
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold

/**
 * Crisp geometric Canvas icons for all 7 game resources so no device font
 * ever renders a missing/blank Unicode glyph (e.g. iron ingot in the top HUD).
 */
@Composable
fun ResourceVectorIcon(
    type: ResourceType,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val outline = Color(0xAA101214)

        when (type) {
            ResourceType.FOOD -> {
                // Golden wheat stalk with side grains
                drawLine(Color(0xFFC99B30), Offset(cx, h * 0.88f), Offset(cx, h * 0.22f), strokeWidth = w * 0.13f)
                val grainCol = Color(0xFFF5D061)
                drawOval(grainCol, Offset(cx - w * 0.28f, h * 0.20f), Size(w * 0.28f, h * 0.19f))
                drawOval(grainCol, Offset(cx + w * 0.01f, h * 0.20f), Size(w * 0.28f, h * 0.19f))
                drawOval(grainCol, Offset(cx - w * 0.30f, h * 0.40f), Size(w * 0.28f, h * 0.19f))
                drawOval(grainCol, Offset(cx + w * 0.02f, h * 0.40f), Size(w * 0.28f, h * 0.19f))
                drawOval(Color(0xFFFFE680), Offset(cx - w * 0.13f, h * 0.06f), Size(w * 0.26f, h * 0.22f))
            }
            ResourceType.WOOD -> {
                // Timber log with sunlit cut end
                drawRoundRect(
                    color = Color(0xFF7D5031),
                    topLeft = Offset(w * 0.08f, h * 0.30f),
                    size = Size(w * 0.72f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f)
                )
                drawRoundRect(
                    color = outline,
                    topLeft = Offset(w * 0.08f, h * 0.30f),
                    size = Size(w * 0.72f, h * 0.42f),
                    cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                    style = Stroke(w * 0.06f)
                )
                drawOval(Color(0xFFD5A971), Offset(w * 0.62f, h * 0.31f), Size(w * 0.30f, h * 0.40f))
                drawOval(Color(0xFF6B4327), Offset(w * 0.71f, h * 0.42f), Size(w * 0.12f, h * 0.18f))
            }
            ResourceType.STONE -> {
                // Faceted stone boulder
                val p = Path().apply {
                    moveTo(w * 0.12f, h * 0.72f)
                    lineTo(w * 0.26f, h * 0.26f)
                    lineTo(w * 0.64f, h * 0.16f)
                    lineTo(w * 0.88f, h * 0.46f)
                    lineTo(w * 0.76f, h * 0.84f)
                    lineTo(w * 0.24f, h * 0.84f)
                    close()
                }
                drawPath(p, color = Color(0xFFAAB2B5))
                val hi = Path().apply {
                    moveTo(w * 0.26f, h * 0.26f)
                    lineTo(w * 0.64f, h * 0.16f)
                    lineTo(w * 0.56f, h * 0.48f)
                    lineTo(w * 0.12f, h * 0.72f)
                    close()
                }
                drawPath(hi, color = Color(0xFFDFE6E9))
                drawPath(p, color = outline, style = Stroke(w * 0.06f))
            }
            ResourceType.IRON -> {
                // Gleaming steel/iron ingot bar (never blank on any device!)
                val body = Path().apply {
                    moveTo(w * 0.10f, h * 0.74f)
                    lineTo(w * 0.26f, h * 0.30f)
                    lineTo(w * 0.76f, h * 0.30f)
                    lineTo(w * 0.90f, h * 0.74f)
                    close()
                }
                drawPath(body, color = Color(0xFF90A4AE))
                val top = Path().apply {
                    moveTo(w * 0.26f, h * 0.30f)
                    lineTo(w * 0.36f, h * 0.18f)
                    lineTo(w * 0.72f, h * 0.18f)
                    lineTo(w * 0.76f, h * 0.30f)
                    close()
                }
                drawPath(top, color = Color(0xFFE3EEF2))
                drawLine(Color.White.copy(alpha = 0.85f), Offset(w * 0.26f, h * 0.32f), Offset(w * 0.74f, h * 0.32f), strokeWidth = w * 0.09f)
                drawPath(body, color = outline, style = Stroke(w * 0.06f))
            }
            ResourceType.COPPER -> {
                // Warm forged copper ingot/orb
                val body = Path().apply {
                    moveTo(w * 0.12f, h * 0.74f)
                    lineTo(w * 0.28f, h * 0.30f)
                    lineTo(w * 0.74f, h * 0.30f)
                    lineTo(w * 0.88f, h * 0.74f)
                    close()
                }
                drawPath(body, color = Color(0xFFD87A3A))
                drawLine(Color(0xFFFFC18A), Offset(w * 0.28f, h * 0.34f), Offset(w * 0.72f, h * 0.34f), strokeWidth = w * 0.10f)
                drawPath(body, color = outline, style = Stroke(w * 0.06f))
            }
            ResourceType.COAL -> {
                // Dark faceted coal chunk with subtle rim glint
                val p = Path().apply {
                    moveTo(w * 0.14f, h * 0.68f)
                    lineTo(w * 0.30f, h * 0.20f)
                    lineTo(w * 0.72f, h * 0.24f)
                    lineTo(w * 0.88f, h * 0.62f)
                    lineTo(w * 0.66f, h * 0.84f)
                    lineTo(w * 0.22f, h * 0.82f)
                    close()
                }
                drawPath(p, color = Color(0xFF2B2E33))
                val facet = Path().apply {
                    moveTo(w * 0.30f, h * 0.20f)
                    lineTo(w * 0.60f, h * 0.34f)
                    lineTo(w * 0.48f, h * 0.60f)
                    lineTo(w * 0.14f, h * 0.68f)
                    close()
                }
                drawPath(facet, color = Color(0xFF5D636E))
                drawPath(p, color = Color(0xFF9EA4AD), style = Stroke(w * 0.05f))
            }
            ResourceType.GOLD -> {
                // Gleaming royal gold coin
                drawCircle(Color(0xFFC89211), radius = w * 0.42f, center = Offset(cx, cy))
                drawCircle(Color(0xFFFFD54F), radius = w * 0.33f, center = Offset(cx, cy))
                drawCircle(Color(0xFFFFF59D), radius = w * 0.16f, center = Offset(cx - w * 0.10f, cy - h * 0.10f))
                drawCircle(outline, radius = w * 0.42f, center = Offset(cx, cy), style = Stroke(w * 0.05f))
            }
        }
    }
}

/**
 * Compact horizontal icon+number cost line for square buttons (zero text clutter, zero blank glyphs).
 */
@Composable
fun CompactResourceCostRow(
    cost: ResourceAmounts,
    affordable: Boolean,
    iconSize: Dp = 8.5.dp,
    modifier: Modifier = Modifier
) {
    val entries = buildList {
        if (cost.food > 0) add(ResourceType.FOOD to cost.food)
        if (cost.wood > 0) add(ResourceType.WOOD to cost.wood)
        if (cost.stone > 0) add(ResourceType.STONE to cost.stone)
        if (cost.iron > 0) add(ResourceType.IRON to cost.iron)
        if (cost.copper > 0) add(ResourceType.COPPER to cost.copper)
        if (cost.coal > 0) add(ResourceType.COAL to cost.coal)
        if (cost.gold > 0) add(ResourceType.GOLD to cost.gold)
    }

    val textCol = if (affordable) ParchmentText else MutedSand.copy(alpha = 0.65f)
    val rows = entries.chunked(2)
    androidx.compose.foundation.layout.Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        rows.forEach { pair ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pair.forEach { (type, amount) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        ResourceVectorIcon(type = type, size = iconSize)
                        Text(
                            text = "$amount",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                lineHeight = 8.5.sp,
                                shadow = Shadow(Color(0xD0000000), Offset(0.5f, 0.8f), 1.5f)
                            ),
                            color = if (type == ResourceType.GOLD && affordable) RoyalGold else textCol,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
