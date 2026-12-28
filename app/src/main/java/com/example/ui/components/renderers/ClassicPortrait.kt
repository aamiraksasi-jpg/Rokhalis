package com.example.ui.components.renderers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.ResourceNode
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.ui.theme.BronzeBevel
import com.example.ui.theme.CarvedStoneDark
import com.example.ui.theme.CarvedStoneMid

/**
 * Classic RTS stone-framed portrait box rendering a crisp live thumbnail of the selected
 * building, unit, or resource site using the same procedural Canvas art as the battlefield.
 */
@Composable
fun BuildingPortrait(
    building: Building,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF4A663B), Color(0xFF2D4124))))
            .border(1.5.dp, BronzeBevel, RoundedCornerShape(8.dp))
    ) {
        val sz = building.sizeTiles.coerceAtLeast(1)
        val tilePx = (this.size.width * 0.56f) / sz
        val mock = building.copy(tileX = 0, tileY = 0, buildProgress = 1f, isComplete = true, hp = building.maxHp)
        val iso = IsoProjector(
            centerX = sz * 0.5f,
            centerY = sz * 0.5f,
            screenCenterX = this.size.width * 0.5f,
            screenCenterY = this.size.height * 0.66f,
            tilePx = tilePx
        )
        drawIsoBuilding(
            iso = iso,
            b = mock,
            baseZ = 0f,
            selected = false,
            time = 0.6f,
            textMeasurer = null
        )
    }
}

@Composable
fun UnitPortrait(
    unitType: UnitType,
    faction: Faction = Faction.PLAYER,
    modifier: Modifier = Modifier,
    size: Dp = 50.dp
) {
    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(CarvedStoneMid, CarvedStoneDark)))
            .border(1.5.dp, BronzeBevel, RoundedCornerShape(8.dp))
    ) {
        val mock = UnitEntity(
            id = "portrait",
            faction = faction,
            type = unitType,
            x = 0f,
            y = 0f,
            hp = 100f,
            maxHp = 100f
        )
        drawClassicUnit(
            u = mock,
            pos = Offset(this.size.width * 0.5f, this.size.height * 0.60f),
            tilePx = this.size.width * 0.85f,
            selected = false,
            time = 0.2f
        )
    }
}

@Composable
fun ResourceSitePortrait(
    node: ResourceNode,
    modifier: Modifier = Modifier,
    size: Dp = 54.dp
) {
    val textMeasurer = androidx.compose.ui.text.rememberTextMeasurer()
    Canvas(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF4B6B3A), Color(0xFF2B3F22))))
            .border(1.5.dp, BronzeBevel, RoundedCornerShape(8.dp))
    ) {
        drawClassicResourceNode(
            node = node,
            pos = Offset(this.size.width * 0.5f, this.size.height * 0.56f),
            tilePx = this.size.width * 0.78f,
            selected = false,
            time = 0.3f,
            textMeasurer = textMeasurer
        )
    }
}
