package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.game.config.GameConfig
import com.example.game.engine.ChunkManager
import com.example.game.engine.RocManager
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.CommandMode
import com.example.game.model.CropStage
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.PeaceWarState
import com.example.game.model.RallyPoint
import com.example.game.model.RallyPointTargetType
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.RocState
import com.example.game.model.TerrainType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.ui.CameraState
import com.example.ui.theme.AgriGreen
import com.example.ui.theme.AgriSoil
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.FogExploredOverlay
import com.example.ui.theme.FogUnexplored
import com.example.ui.theme.ForestBase
import com.example.ui.theme.ForestCanopyDark
import com.example.ui.theme.ForestCanopyLight
import com.example.ui.theme.GrassAlt
import com.example.ui.theme.GrassBase
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.LapisPlayer
import com.example.ui.theme.MountainBase
import com.example.ui.theme.MountainSnow
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RockyGround
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SkyRocGlow
import com.example.ui.theme.WaterDeep
import com.example.ui.theme.WaterLight
import com.example.ui.theme.WaterShimmer
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

@Composable
fun WorldCanvas(
    gameState: GameState,
    chunkManager: ChunkManager,
    camera: CameraState,
    selectedUnitIds: Set<String>,
    selectedBuildingId: String?,
    selectedResourceNodeId: String? = null,
    selectedRoc: Boolean,
    commandMode: CommandMode,
    pendingBuildingType: BuildingType?,
    purchasableSlots: List<com.example.game.model.Territory> = emptyList(),
    onPan: (Float, Float) -> Unit,
    onZoom: (Float) -> Unit,
    onTapWorld: (Float, Float) -> Unit,
    onLongPressWorld: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    var canvasSize by remember { mutableStateOf(Size.Zero) }
    val currentCamera by rememberUpdatedState(camera)
    val currentOnPan by rememberUpdatedState(onPan)
    val currentOnZoom by rememberUpdatedState(onZoom)
    val currentOnTap by rememberUpdatedState(onTapWorld)
    val currentOnLongPress by rememberUpdatedState(onLongPressWorld)

    fun screenToWorld(pos: Offset): Pair<Float, Float> {
        val tilePx = GameConfig.TILE_PIXEL_SIZE * currentCamera.zoom
        val wx = currentCamera.centerX + (pos.x - canvasSize.width * 0.5f) / tilePx
        val wy = currentCamera.centerY + (pos.y - canvasSize.height * 0.5f) / tilePx
        return wx to wy
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (zoom != 1f) currentOnZoom(zoom)
                    val tilePx = GameConfig.TILE_PIXEL_SIZE * currentCamera.zoom
                    currentOnPan(-pan.x / tilePx, -pan.y / tilePx)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        val (wx, wy) = screenToWorld(pos)
                        currentOnTap(wx, wy)
                    },
                    onLongPress = { pos ->
                        val (wx, wy) = screenToWorld(pos)
                        currentOnLongPress(wx, wy)
                    }
                )
            }
    ) {
        canvasSize = size
        val tilePx = GameConfig.TILE_PIXEL_SIZE * camera.zoom
        val originX = size.width * 0.5f - camera.centerX * tilePx
        val originY = size.height * 0.5f - camera.centerY * tilePx

        fun toScreen(wx: Float, wy: Float) = Offset(originX + wx * tilePx, originY + wy * tilePx)

        // Visible tile bounds for mobile camera culling
        val minTx = floor((-originX) / tilePx).toInt().coerceAtLeast(0)
        val maxTx = ceil((size.width - originX) / tilePx).toInt().coerceAtMost(gameState.worldWidth - 1)
        val minTy = floor((-originY) / tilePx).toInt().coerceAtLeast(0)
        val maxTy = ceil((size.height - originY) / tilePx).toInt().coerceAtMost(gameState.worldHeight - 1)

        // Base dark ocean/shroud backdrop
        drawRect(color = FogUnexplored)

        val time = gameState.elapsedTime
        val highQ = gameState.settings.highQualityTerrain

        // 1. Camera-culled terrain rendering
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                val fog = chunkManager.getFog(tx, ty)
                if (fog == FogState.UNEXPLORED) continue
                val sx = originX + tx * tilePx
                val sy = originY + ty * tilePx
                val tile = chunkManager.getTerrain(tx, ty)

                drawTerrainTile(tile, tx, ty, sx, sy, tilePx, time, highQ)

                if (gameState.settings.showGridLines) {
                    drawRect(
                        color = Color(0x18FFFFFF),
                        topLeft = Offset(sx, sy),
                        size = Size(tilePx, tilePx),
                        style = Stroke(width = 0.6f)
                    )
                }
            }
        }

        // 2. Expanded Kingdom Territory borders (base + all purchased adjacent land!)
        gameState.playerKingdom.allTerritories().forEach { terr ->
            drawKingdomTerritory(terr, gameState.playerKingdom.peaceWarState, Faction.PLAYER, ::toScreen, tilePx, time)
        }
        gameState.enemyKingdom.allTerritories().forEach { terr ->
            drawKingdomTerritory(terr, gameState.enemyKingdom.peaceWarState, Faction.ENEMY, ::toScreen, tilePx, time)
        }

        // Highlight valid adjacent purchasable territory slots when BUY_TERRITORY mode is active
        if (commandMode == CommandMode.BUY_TERRITORY) {
            val price = GameConfig.nextTerritoryPriceGold(gameState.playerKingdom.purchasesCount)
            purchasableSlots.forEach { slot ->
                val c = toScreen(slot.centerX, slot.centerY)
                val r = slot.radius * tilePx
                drawCircle(BrightGold.copy(alpha = 0.16f), radius = r, center = c)
                drawCircle(
                    BrightGold.copy(alpha = 0.85f),
                    radius = r,
                    center = c,
                    style = Stroke(width = 3.5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 10f)))
                )
                drawText(
                    textMeasurer = textMeasurer,
                    text = "$price ذهب",
                    topLeft = Offset(c.x - 28f, c.y - 10f),
                    style = TextStyle(color = BrightGold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                )
            }
        }

        // 3. Natural Resource Nodes (only inside explored/visible fog)
        for (node in gameState.resourceNodes) {
            if (node.tileX !in minTx..maxTx || node.tileY !in minTy..maxTy) continue
            val fog = chunkManager.getFog(node.tileX, node.tileY)
            if (fog == FogState.UNEXPLORED) continue
            val pos = toScreen(node.tileX + 0.5f, node.tileY + 0.5f)
            drawResourceNode(node, pos, tilePx, node.id == selectedResourceNodeId, textMeasurer)
        }

        // 4. Buildings
        for (b in gameState.buildings) {
            val isVisibleOrPlayer = b.faction == Faction.PLAYER ||
                chunkManager.getFog(b.centerX.toInt(), b.centerY.toInt()) != FogState.UNEXPLORED
            if (!isVisibleOrPlayer) continue
            val topLeft = toScreen(b.tileX.toFloat(), b.tileY.toFloat())
            drawBuilding(b, topLeft, tilePx, b.id == selectedBuildingId, time, textMeasurer)
        }

        // 4.5. Functional Rally Point Flags & connector lines (kingdom colors)
        for (b in gameState.buildings) {
            val rally = b.rallyPoint ?: continue
            if (b.faction == Faction.ENEMY && chunkManager.getFog(rally.x.toInt(), rally.y.toInt()) != FogState.VISIBLE) {
                continue
            }
            val isSelected = b.id == selectedBuildingId
            drawRallyFlag(
                building = b,
                rally = rally,
                toScreen = ::toScreen,
                tilePx = tilePx,
                selected = isSelected,
                time = time
            )
        }

        // 5. Units (ground units not currently inside a Roc)
        for (u in gameState.units) {
            if (u.activity == UnitActivity.LOADED_IN_ROC) continue
            if (u.x < minTx - 2 || u.x > maxTx + 2 || u.y < minTy - 2 || u.y > maxTy + 2) continue
            if (u.faction == Faction.ENEMY && chunkManager.getFog(u.x.toInt(), u.y.toInt()) != FogState.VISIBLE) continue
            val pos = toScreen(u.x, u.y)
            drawUnit(u, pos, tilePx, u.id in selectedUnitIds)
        }

        // 6. Projectiles
        for (p in gameState.projectiles) {
            val px = p.fromX + (p.toX - p.fromX) * p.progress
            val py = p.fromY + (p.toY - p.fromY) * p.progress
            val arcLift = sin(p.progress * Math.PI.toFloat()) * tilePx * (if (p.isTowerShot) 0.55f else 0.35f)
            val s = toScreen(px, py)
            val color = if (p.isTowerShot) BrightGold else if (p.faction == Faction.PLAYER) Color(0xFFB3E5FC) else Color(0xFFFFB4AB)
            drawCircle(color = color, radius = (if (p.isTowerShot) 4.5f else 3f) * camera.zoom, center = Offset(s.x, s.y - arcLift))
        }

        // 7. Fog overlay pass for EXPLORED (dimmed memory) tiles
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                if (chunkManager.getFog(tx, ty) == FogState.EXPLORED) {
                    drawRect(
                        color = FogExploredOverlay,
                        topLeft = Offset(originX + tx * tilePx, originY + ty * tilePx),
                        size = Size(tilePx + 0.6f, tilePx + 0.6f)
                    )
                }
            }
        }

        // 8. Visual FX (particles, drop rings, floating +resource text)
        if (gameState.settings.showParticles) {
            for (fx in gameState.effects) {
                val ratio = (fx.life / fx.maxLife).coerceIn(0f, 1f)
                val s = toScreen(fx.x, fx.y)
                when (fx.kind) {
                    FxKind.HIT -> drawCircle(Color.White.copy(alpha = ratio), radius = tilePx * 0.25f * (1.2f - ratio), center = s)
                    FxKind.EXPLOSION -> {
                        drawCircle(Color(0xFFFF7043).copy(alpha = ratio * 0.85f), radius = tilePx * 0.9f * (1.1f - ratio * 0.5f), center = s)
                        drawCircle(BrightGold.copy(alpha = ratio), radius = tilePx * 0.45f * ratio, center = s)
                    }
                    FxKind.DROP_RING -> drawCircle(
                        color = SkyRocGlow.copy(alpha = ratio),
                        radius = tilePx * (0.6f + (1f - ratio) * 2.2f),
                        center = s,
                        style = Stroke(width = 3.5f * camera.zoom)
                    )
                    FxKind.GATHER_SPARK -> drawCircle(RoyalGold.copy(alpha = ratio), radius = tilePx * 0.16f, center = s)
                    FxKind.BUILD_DUST -> drawCircle(Color(0xFFD7C8A9).copy(alpha = ratio * 0.7f), radius = tilePx * (0.7f + (1f - ratio) * 0.7f), center = s)
                    FxKind.TEXT_POP -> {
                        val popY = s.y - (1f - ratio) * tilePx * 0.9f
                        drawText(
                            textMeasurer = textMeasurer,
                            text = fx.label,
                            topLeft = Offset(s.x - 30f, popY),
                            style = TextStyle(color = BrightGold.copy(alpha = ratio), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }

        // 9. Command mode indicator hint on map center
        if (commandMode == CommandMode.PLACE_BUILDING && pendingBuildingType != null) {
            val sz = (GameConfig.BUILDING_DEFS[pendingBuildingType]?.sizeTiles ?: 2) * tilePx
            val center = Offset(size.width * 0.5f - sz * 0.5f, size.height * 0.5f - sz * 0.5f)
            drawRoundRect(
                color = EmeraldPeace.copy(alpha = 0.25f),
                topLeft = center,
                size = Size(sz, sz),
                cornerRadius = CornerRadius(8f, 8f)
            )
            drawRoundRect(
                color = EmeraldPeace,
                topLeft = center,
                size = Size(sz, sz),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 3f)
            )
        }
        if (commandMode == CommandMode.PLANT_TREE) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = EmeraldPeace.copy(alpha = 0.22f),
                radius = tilePx * 0.6f,
                center = center
            )
            drawCircle(
                color = EmeraldPeace,
                radius = tilePx * 0.6f,
                center = center,
                style = Stroke(width = 2.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f)))
            )
        }

        // 10. Active Roc destination marker / deployment ring
        gameState.playerRoc.activeDeployment?.let { dep ->
            val dp = toScreen(dep.dropX, dep.dropY)
            drawCircle(
                color = SkyRocGlow.copy(alpha = 0.75f),
                radius = tilePx * (1.25f + sin(time * 5f) * 0.14f),
                center = dp,
                style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            )
        }
        gameState.playerRoc.targetX?.let { tx ->
            val ty = gameState.playerRoc.targetY ?: return@let
            val from = toScreen(gameState.playerRoc.x, gameState.playerRoc.y)
            val to = toScreen(tx, ty)
            drawLine(
                color = SkyRocGlow.copy(alpha = 0.45f),
                start = from,
                end = to,
                strokeWidth = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            )
        }

        // 11. THE UNIQUE MYTHICAL ROCS / EAGLES (rendered high ABOVE fog, terrain, and buildings!)
        if (chunkManager.getFog(gameState.enemyRoc.x.toInt(), gameState.enemyRoc.y.toInt()) != FogState.UNEXPLORED ||
            gameState.enemyRoc.activeDeployment != null
        ) {
            drawMythicalRoc(gameState.enemyRoc, toScreen(gameState.enemyRoc.x, gameState.enemyRoc.y), tilePx, false, textMeasurer, time)
        }
        drawMythicalRoc(gameState.playerRoc, toScreen(gameState.playerRoc.x, gameState.playerRoc.y), tilePx, selectedRoc, textMeasurer, time)
    }
}

private fun DrawScope.drawTerrainTile(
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
    val subtle = (hash / 255f)
    val base = when (tile) {
        TerrainType.GRASSLAND -> when {
            subtle > 0.68f -> Color(0xFF6B984A)
            subtle > 0.34f -> Color(0xFF648F44)
            else -> Color(0xFF5F8840)
        }
        TerrainType.FOREST -> Color(0xFF426E35)
        TerrainType.AGRICULTURAL -> if (subtle > 0.5f) AgriSoil else Color(0xFF938B45)
        TerrainType.ROCKY -> if (subtle > 0.5f) RockyGround else Color(0xFF7D7A6F)
        TerrainType.MOUNTAIN -> MountainBase
        TerrainType.RIVER -> WaterDeep
        TerrainType.LAKE -> WaterLight
    }
    drawRect(color = base, topLeft = Offset(sx, sy), size = Size(tilePx + 0.9f, tilePx + 0.9f))

    if (!highQ) return
    when (tile) {
        TerrainType.GRASSLAND -> {
            if (hash % 13 == 0) {
                // Subtle sunlit grass tuft detail
                drawCircle(
                    color = Color(0xFF7DAE54).copy(alpha = 0.45f),
                    radius = tilePx * 0.08f,
                    center = Offset(sx + tilePx * (0.25f + subtle * 0.4f), sy + tilePx * 0.55f)
                )
            }
        }
        TerrainType.RIVER, TerrainType.LAKE -> {
            val shimmer = sin(time * 2.4f + tx * 0.7f + ty * 0.9f)
            if (shimmer > 0.35f) {
                drawLine(
                    color = WaterShimmer.copy(alpha = 0.45f),
                    start = Offset(sx + tilePx * 0.2f, sy + tilePx * 0.5f),
                    end = Offset(sx + tilePx * 0.8f, sy + tilePx * 0.45f),
                    strokeWidth = 2f
                )
            }
        }
        TerrainType.MOUNTAIN -> {
            val peak = Path().apply {
                moveTo(sx + tilePx * 0.08f, sy + tilePx * 0.92f)
                lineTo(sx + tilePx * 0.5f, sy + tilePx * 0.10f)
                lineTo(sx + tilePx * 0.92f, sy + tilePx * 0.92f)
                close()
            }
            drawPath(peak, color = Color(0xFF524E47))
            val snow = Path().apply {
                moveTo(sx + tilePx * 0.35f, sy + tilePx * 0.40f)
                lineTo(sx + tilePx * 0.5f, sy + tilePx * 0.10f)
                lineTo(sx + tilePx * 0.65f, sy + tilePx * 0.40f)
                close()
            }
            drawPath(snow, color = MountainSnow)
        }
        TerrainType.FOREST -> {
            drawCircle(ForestCanopyDark, radius = tilePx * 0.30f, center = Offset(sx + tilePx * 0.32f, sy + tilePx * 0.40f))
            drawCircle(ForestCanopyLight, radius = tilePx * 0.26f, center = Offset(sx + tilePx * 0.66f, sy + tilePx * 0.62f))
        }
        TerrainType.AGRICULTURAL -> {
            if (hash % 3 == 0) {
                drawLine(
                    color = Color(0x334D3C18),
                    start = Offset(sx + 4f, sy + tilePx * 0.32f),
                    end = Offset(sx + tilePx - 4f, sy + tilePx * 0.32f),
                    strokeWidth = 1.5f
                )
                drawLine(
                    color = Color(0x334D3C18),
                    start = Offset(sx + 4f, sy + tilePx * 0.68f),
                    end = Offset(sx + tilePx - 4f, sy + tilePx * 0.68f),
                    strokeWidth = 1.5f
                )
            }
        }
        TerrainType.ROCKY -> {
            drawCircle(Color(0xFF6B675E), radius = tilePx * 0.16f, center = Offset(sx + tilePx * 0.3f, sy + tilePx * 0.65f))
            drawCircle(Color(0xFF9C988C), radius = tilePx * 0.12f, center = Offset(sx + tilePx * 0.68f, sy + tilePx * 0.35f))
        }
    }
}

private fun DrawScope.drawKingdomTerritory(
    territory: com.example.game.model.Territory,
    state: PeaceWarState,
    faction: Faction,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float,
    time: Float
) {
    val c = toScreen(territory.centerX, territory.centerY)
    val r = territory.radius * tilePx
    val baseColor = if (faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val ringColor = when (state) {
        PeaceWarState.PEACE -> if (faction == Faction.PLAYER) EmeraldPeace else baseColor
        PeaceWarState.RETURNING_TO_PEACE -> AmberReturning
        PeaceWarState.WAR -> CrimsonEnemy
    }
    val pulse = if (state == PeaceWarState.WAR) 0.6f + sin(time * 5f) * 0.25f else 0.78f

    drawCircle(
        color = baseColor.copy(alpha = 0.08f),
        radius = r,
        center = c
    )
    drawCircle(
        color = ringColor.copy(alpha = pulse),
        radius = r,
        center = c,
        style = Stroke(
            width = 3.5f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 10f))
        )
    )
}

private fun DrawScope.drawResourceNode(
    node: ResourceNode,
    pos: Offset,
    tilePx: Float,
    selected: Boolean,
    textMeasurer: TextMeasurer
) {
    val ratio = if (node.isDepleted || node.remaining <= 0) 0.4f
    else (node.remaining.toFloat() / node.maxAmount.toFloat()).coerceIn(0.45f, 1f)
    val rad = tilePx * 0.37f * ratio
    val alpha = if (node.isDepleted || node.remaining <= 0) 0.4f else 1f

    if (selected) {
        drawCircle(BrightGold, radius = tilePx * 0.56f, center = pos, style = Stroke(width = 3.2f))
    }

    // Fixed Kingdom Mine stone base collar & glowing permanent aura
    if (node.isFixedKingdomMine) {
        drawRoundRect(
            color = Color(0xFF4A463E),
            topLeft = Offset(pos.x - tilePx * 0.48f, pos.y - tilePx * 0.42f),
            size = Size(tilePx * 0.96f, tilePx * 0.88f),
            cornerRadius = CornerRadius(8f, 8f)
        )
        drawRoundRect(
            color = RoyalGold.copy(alpha = 0.82f),
            topLeft = Offset(pos.x - tilePx * 0.48f, pos.y - tilePx * 0.42f),
            size = Size(tilePx * 0.96f, tilePx * 0.88f),
            cornerRadius = CornerRadius(8f, 8f),
            style = Stroke(width = 2.2f)
        )
    }

    // Soft tilled soil mound under planted trees
    if (node.isPlantedTree) {
        drawOval(
            color = Color(0xFF6B4F2C).copy(alpha = 0.85f),
            topLeft = Offset(pos.x - tilePx * 0.34f, pos.y + tilePx * 0.08f),
            size = Size(tilePx * 0.68f, tilePx * 0.28f)
        )
        drawOval(
            color = EmeraldPeace.copy(alpha = 0.55f),
            topLeft = Offset(pos.x - tilePx * 0.36f, pos.y + tilePx * 0.06f),
            size = Size(tilePx * 0.72f, tilePx * 0.32f),
            style = Stroke(width = 1.6f)
        )
    }

    when (node.type) {
        ResourceType.WOOD -> {
            drawRect(Color(0xFF5D4037).copy(alpha = alpha), topLeft = Offset(pos.x - 3f, pos.y + rad * 0.1f), size = Size(6f, rad * 0.9f))
            val darkCanopy = if (node.isPlantedTree) Color(0xFF287A38) else Color(0xFF1F5E24)
            val lightCanopy = if (node.isPlantedTree) Color(0xFF52C261) else Color(0xFF3A8A3F)
            drawCircle(darkCanopy.copy(alpha = alpha), radius = rad, center = Offset(pos.x, pos.y - rad * 0.15f))
            drawCircle(lightCanopy.copy(alpha = alpha), radius = rad * 0.65f, center = Offset(pos.x - rad * 0.18f, pos.y - rad * 0.32f))
        }
        ResourceType.STONE -> {
            drawRoundRect(
                Color(0xFFB5B2A8).copy(alpha = alpha),
                topLeft = Offset(pos.x - rad, pos.y - rad * 0.65f),
                size = Size(rad * 2f, rad * 1.4f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                Color(0xFFDAD6CC).copy(alpha = alpha),
                topLeft = Offset(pos.x - rad * 0.6f, pos.y - rad * 0.9f),
                size = Size(rad * 1.1f, rad * 0.8f),
                cornerRadius = CornerRadius(5f, 5f)
            )
        }
        ResourceType.IRON -> {
            drawCircle(Color(0xFF455A64).copy(alpha = alpha), radius = rad * 0.92f, center = pos)
            drawCircle(Color(0xFF90A4AE).copy(alpha = alpha), radius = rad * 0.45f, center = Offset(pos.x - rad * 0.25f, pos.y - rad * 0.25f))
        }
        ResourceType.COPPER -> {
            drawCircle(Color(0xFFA04B22).copy(alpha = alpha), radius = rad * 0.94f, center = pos)
            drawCircle(Color(0xFFF2A66B).copy(alpha = alpha), radius = rad * 0.5f, center = Offset(pos.x - rad * 0.22f, pos.y - rad * 0.22f))
        }
        ResourceType.COAL -> {
            drawRoundRect(
                Color(0xFF23272F).copy(alpha = alpha),
                topLeft = Offset(pos.x - rad * 0.92f, pos.y - rad * 0.72f),
                size = Size(rad * 1.84f, rad * 1.44f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawCircle(Color(0xFF5C6470).copy(alpha = alpha), radius = rad * 0.34f, center = Offset(pos.x - rad * 0.26f, pos.y - rad * 0.2f))
        }
        ResourceType.GOLD -> {
            drawCircle(Color(0xFFB28900).copy(alpha = alpha), radius = rad * 0.92f, center = pos)
            drawCircle(BrightGold.copy(alpha = alpha), radius = rad * 0.55f, center = Offset(pos.x - rad * 0.2f, pos.y - rad * 0.2f))
        }
        ResourceType.FOOD -> {
            drawCircle(Color(0xFFE6C24C).copy(alpha = alpha), radius = rad * 0.85f, center = pos)
        }
    }

    // Timber mine-shaft arch over fixed kingdom mines
    if (node.isFixedKingdomMine) {
        val beamColor = Color(0xFF8C5B32)
        val archW = tilePx * 0.36f
        drawLine(beamColor, Offset(pos.x - archW, pos.y + tilePx * 0.34f), Offset(pos.x - archW, pos.y - tilePx * 0.28f), strokeWidth = 4.2f)
        drawLine(beamColor, Offset(pos.x + archW, pos.y + tilePx * 0.34f), Offset(pos.x + archW, pos.y - tilePx * 0.28f), strokeWidth = 4.2f)
        drawLine(beamColor, Offset(pos.x - archW - 4f, pos.y - tilePx * 0.28f), Offset(pos.x + archW + 4f, pos.y - tilePx * 0.28f), strokeWidth = 4.6f)
        drawText(
            textMeasurer = textMeasurer,
            text = "م${node.level} ∞",
            topLeft = Offset(pos.x - 16f, pos.y - tilePx * 0.58f),
            style = TextStyle(color = BrightGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        )
    } else if (node.level > 1) {
        drawText(
            textMeasurer = textMeasurer,
            text = "★${node.level}",
            topLeft = Offset(pos.x - 12f, pos.y + tilePx * 0.2f),
            style = TextStyle(color = BrightGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        )
    }
    if (node.isUpgrading && node.upgradeTotalSec > 0f) {
        val pct = 1f - (node.upgradeRemainingSec / node.upgradeTotalSec).coerceIn(0f, 1f)
        drawBar(pos.x - tilePx * 0.35f, pos.y - tilePx * 0.52f, tilePx * 0.7f, pct, SkyRocGlow)
    }
}

private fun DrawScope.drawBuilding(
    b: Building,
    topLeft: Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float,
    textMeasurer: TextMeasurer
) {
    val w = b.sizeTiles * tilePx
    val h = b.sizeTiles * tilePx
    val factionColor = if (b.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val roofAccent = if (b.faction == Faction.PLAYER) RoyalGold else Color(0xFFFFB4AB)
    val pad = tilePx * 0.08f
    val alpha = if (b.isComplete) 1f else 0.55f + b.buildProgress * 0.35f

    // Ground shadow
    drawRoundRect(
        color = Color(0x55000000),
        topLeft = Offset(topLeft.x + pad + 4f, topLeft.y + pad + 6f),
        size = Size(w - pad * 2, h - pad * 2),
        cornerRadius = CornerRadius(10f, 10f)
    )

    when (b.type) {
        BuildingType.FARM -> {
            drawRoundRect(Color(0xFF6E5128).copy(alpha = alpha), Offset(topLeft.x + pad, topLeft.y + pad), Size(w - pad * 2, h - pad * 2), CornerRadius(6f, 6f))
            val stage = b.farmState?.stage ?: CropStage.EMPTY
            val rowColor = when (stage) {
                CropStage.EMPTY -> Color(0xFF563D1C)
                CropStage.PLANTING -> Color(0xFF7D6B2A)
                CropStage.GROWING_1 -> Color(0xFF6AA644)
                CropStage.GROWING_2 -> Color(0xFFB5C43F)
                CropStage.READY_TO_HARVEST -> BrightGold
            }
            for (r in 0 until 4) {
                val ry = topLeft.y + pad + (r + 0.5f) * ((h - pad * 2) / 4f)
                drawLine(rowColor, Offset(topLeft.x + pad * 2, ry), Offset(topLeft.x + w - pad * 2, ry), strokeWidth = tilePx * 0.14f)
            }
        }
        BuildingType.ROC_NEST -> {
            drawCircle(Color(0xFF574F45).copy(alpha = alpha), radius = w * 0.46f, center = Offset(topLeft.x + w * 0.5f, topLeft.y + h * 0.5f))
            drawCircle(RoyalGold.copy(alpha = alpha * 0.85f), radius = w * 0.36f, center = Offset(topLeft.x + w * 0.5f, topLeft.y + h * 0.5f), style = Stroke(width = tilePx * 0.18f))
            drawCircle(factionColor.copy(alpha = alpha * 0.8f), radius = w * 0.2f, center = Offset(topLeft.x + w * 0.5f, topLeft.y + h * 0.5f))
        }
        BuildingType.TOWER -> {
            drawRoundRect(Color(0xFFC5BDA8).copy(alpha = alpha), Offset(topLeft.x + w * 0.2f, topLeft.y + h * 0.14f), Size(w * 0.6f, h * 0.72f), CornerRadius(8f, 8f))
            drawRoundRect(factionColor.copy(alpha = alpha), Offset(topLeft.x + w * 0.14f, topLeft.y + h * 0.08f), Size(w * 0.72f, h * 0.26f), CornerRadius(6f, 6f))
            drawCircle(roofAccent.copy(alpha = alpha), radius = w * 0.1f, center = Offset(topLeft.x + w * 0.5f, topLeft.y + h * 0.2f))
        }
        BuildingType.TOWN_CENTER -> {
            drawRoundRect(Color(0xFFD9C9A8).copy(alpha = alpha), Offset(topLeft.x + pad, topLeft.y + pad), Size(w - pad * 2, h - pad * 2), CornerRadius(12f, 12f))
            drawRoundRect(Color(0xFFB5A07C).copy(alpha = alpha), Offset(topLeft.x + pad, topLeft.y + pad), Size(w - pad * 2, h - pad * 2), CornerRadius(12f, 12f), style = Stroke(width = 3f))
            // Four corner watch turrets
            val cr = w * 0.11f
            listOf(
                Offset(topLeft.x + w * 0.18f, topLeft.y + h * 0.18f),
                Offset(topLeft.x + w * 0.82f, topLeft.y + h * 0.18f),
                Offset(topLeft.x + w * 0.18f, topLeft.y + h * 0.82f),
                Offset(topLeft.x + w * 0.82f, topLeft.y + h * 0.82f)
            ).forEach { corner ->
                drawCircle(factionColor.copy(alpha = alpha), radius = cr, center = corner)
                drawCircle(roofAccent.copy(alpha = alpha), radius = cr * 0.45f, center = corner)
            }
            // Grand central royal dome
            drawCircle(factionColor.copy(alpha = alpha), radius = w * 0.27f, center = Offset(topLeft.x + w * 0.5f, topLeft.y + h * 0.5f))
            drawCircle(roofAccent.copy(alpha = alpha), radius = w * 0.13f, center = Offset(topLeft.x + w * 0.5f, topLeft.y + h * 0.5f))
        }
        else -> {
            drawRoundRect(Color(0xFFCCBFA2).copy(alpha = alpha), Offset(topLeft.x + pad, topLeft.y + pad), Size(w - pad * 2, h - pad * 2), CornerRadius(8f, 8f))
            drawRoundRect(factionColor.copy(alpha = alpha), Offset(topLeft.x + pad * 1.4f, topLeft.y + pad * 1.4f), Size(w - pad * 2.8f, h * 0.42f), CornerRadius(6f, 6f))
            if (b.type == BuildingType.BARRACKS) {
                drawLine(roofAccent, Offset(topLeft.x + w * 0.35f, topLeft.y + h * 0.7f), Offset(topLeft.x + w * 0.65f, topLeft.y + h * 0.7f), strokeWidth = 4f)
            }
        }
    }

    if (selected) {
        drawRoundRect(
            color = BrightGold,
            topLeft = Offset(topLeft.x - 2f, topLeft.y - 2f),
            size = Size(w + 4f, h + 4f),
            cornerRadius = CornerRadius(12f, 12f),
            style = Stroke(width = 3.5f)
        )
    }

    if (!b.isComplete) {
        drawBar(topLeft.x, topLeft.y - 8f, w, b.buildProgress, SkyRocGlow)
    } else if (b.isUpgrading && b.upgradeTotalSec > 0f) {
        val pct = 1f - (b.upgradeRemainingSec / b.upgradeTotalSec).coerceIn(0f, 1f)
        drawBar(topLeft.x, topLeft.y - 8f, w, pct, SkyRocGlow)
    } else if (b.hp < b.maxHp) {
        drawBar(topLeft.x, topLeft.y - 8f, w, b.hp / b.maxHp, if (b.faction == Faction.PLAYER) EmeraldPeace else CrimsonGlow)
    }
    if (b.isComplete && b.level > 1) {
        drawText(
            textMeasurer = textMeasurer,
            text = "★${b.level}",
            topLeft = Offset(topLeft.x + w - 26f, topLeft.y + 2f),
            style = TextStyle(color = BrightGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        )
    }
}

private fun DrawScope.drawRallyFlag(
    building: Building,
    rally: RallyPoint,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float
) {
    val flagPos = toScreen(rally.x, rally.y)
    val bPos = toScreen(building.centerX, building.centerY)
    val kingdomColor = if (building.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val kingdomGlow = if (building.faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val ringColor = when (rally.targetType) {
        RallyPointTargetType.FOREST -> Color(0xFF4CAF50)
        RallyPointTargetType.RESOURCE -> BrightGold
        RallyPointTargetType.FARM -> EmeraldPeace
        RallyPointTargetType.GROUND -> kingdomGlow
    }

    val lineAlpha = if (selected) 0.92f else 0.34f
    drawLine(
        color = kingdomGlow.copy(alpha = lineAlpha),
        start = bPos,
        end = flagPos,
        strokeWidth = if (selected) 3.2f else 1.8f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), phase = -time * 24f)
    )

    val pulse = if (selected) 1f + sin(time * 5f) * 0.14f else 1f
    val ringRadius = tilePx * (if (selected) 0.42f else 0.30f) * pulse
    drawCircle(
        color = ringColor.copy(alpha = if (selected) 0.25f else 0.12f),
        radius = ringRadius,
        center = flagPos
    )
    drawCircle(
        color = ringColor.copy(alpha = if (selected) 0.95f else 0.65f),
        radius = ringRadius,
        center = flagPos,
        style = Stroke(width = if (selected) 2.8f else 1.8f)
    )

    // Brass flagpole
    val poleHeight = tilePx * (if (selected) 0.95f else 0.78f)
    val poleTop = Offset(flagPos.x, flagPos.y - poleHeight)
    drawLine(
        color = Color(0xFFD9B86C),
        start = Offset(flagPos.x, flagPos.y),
        end = poleTop,
        strokeWidth = if (selected) 3.2f else 2.4f
    )
    drawCircle(BrightGold, radius = 3.2f, center = poleTop)

    // Gently waving pennant flag in the kingdom's color
    val wave = sin(time * 6.5f + building.tileX) * (tilePx * 0.08f)
    val flagWidth = tilePx * (if (selected) 0.56f else 0.45f)
    val flagHeight = tilePx * (if (selected) 0.34f else 0.27f)
    val pennant = Path().apply {
        moveTo(poleTop.x, poleTop.y + 2f)
        lineTo(poleTop.x + flagWidth, poleTop.y + flagHeight * 0.48f + wave)
        lineTo(poleTop.x, poleTop.y + flagHeight)
        close()
    }
    drawPath(pennant, color = kingdomColor)
    drawPath(pennant, color = if (selected) BrightGold else kingdomGlow, style = Stroke(width = 1.6f))
}

private fun DrawScope.drawUnit(u: UnitEntity, pos: Offset, tilePx: Float, selected: Boolean) {
    val bob = sin(u.animPhase) * (if (u.targetX != null) tilePx * 0.055f else 0f)
    val rad = when (u.type) {
        UnitType.WORKER -> tilePx * 0.27f
        UnitType.INFANTRY -> tilePx * 0.32f
        UnitType.ARCHER -> tilePx * 0.29f
        UnitType.DEMOLITION -> tilePx * 0.36f
    }
    val teamColor = if (u.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val teamBright = if (u.faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val outline = Color(0xFF141820)
    val cx = pos.x
    val cy = pos.y - bob
    val dir = if (u.facingRight) 1f else -1f

    // Ground shadow
    drawOval(
        color = Color(0x55000000),
        topLeft = Offset(cx - rad * 1.05f, pos.y + rad * 0.25f),
        size = Size(rad * 2.1f, rad * 0.72f)
    )

    // Empire Earth visual class separation at ground base:
    // Workers have NO heavy tactical ring; Soldiers have crisp solid team rings!
    if (u.type.isMilitary) {
        drawOval(
            color = if (u.type == UnitType.DEMOLITION) AmberReturning.copy(alpha = 0.85f) else teamBright.copy(alpha = 0.85f),
            topLeft = Offset(cx - rad * 1.12f, pos.y + rad * 0.16f),
            size = Size(rad * 2.24f, rad * 0.82f),
            style = Stroke(width = if (u.type == UnitType.DEMOLITION) 2.6f else 2.0f)
        )
    }

    if (selected) {
        drawCircle(BrightGold, radius = rad + 6.5f, center = pos, style = Stroke(width = 3.2f))
    } else if (u.activity == UnitActivity.HOLDING) {
        drawCircle(AmberReturning.copy(alpha = 0.82f), radius = rad + 4.5f, center = pos, style = Stroke(width = 2.2f))
    } else if (u.activity == UnitActivity.GUARDING) {
        drawCircle(
            SkyRocGlow.copy(alpha = 0.82f),
            radius = rad + 4.5f,
            center = pos,
            style = Stroke(width = 2.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
        )
    }

    when (u.type) {
        UnitType.WORKER -> {
            // 1. Warm civilian linen tunic + brown leather apron + subtle team-color sash
            drawRoundRect(Color(0xFFEBDCBA), Offset(cx - rad * 0.56f, cy - rad * 0.24f), Size(rad * 1.12f, rad * 1.04f), CornerRadius(6f, 6f))
            drawRoundRect(outline, Offset(cx - rad * 0.56f, cy - rad * 0.24f), Size(rad * 1.12f, rad * 1.04f), CornerRadius(6f, 6f), style = Stroke(width = 1.6f))
            // Leather work apron
            drawRect(Color(0xFF7B5230), Offset(cx - rad * 0.32f, cy + rad * 0.16f), Size(rad * 0.64f, rad * 0.58f))
            // Thin team-color waist sash (clearly civilian, not armored!)
            drawRect(teamColor, Offset(cx - rad * 0.56f, cy + rad * 0.08f), Size(rad * 1.12f, rad * 0.20f))

            // 2. Friendly head + wide-brimmed woven straw sun hat (classic Empire Earth worker silhouette!)
            drawCircle(Color(0xFFEBCBA6), radius = rad * 0.42f, center = Offset(cx, cy - rad * 0.46f))
            drawCircle(outline, radius = rad * 0.42f, center = Offset(cx, cy - rad * 0.46f), style = Stroke(width = 1.3f))
            // Straw hat brim
            drawOval(
                color = Color(0xFFD9B254),
                topLeft = Offset(cx - rad * 0.82f, cy - rad * 0.86f),
                size = Size(rad * 1.64f, rad * 0.44f)
            )
            drawOval(
                color = Color(0xFF6B4E1A),
                topLeft = Offset(cx - rad * 0.82f, cy - rad * 0.86f),
                size = Size(rad * 1.64f, rad * 0.44f),
                style = Stroke(width = 1.4f)
            )
            // Straw hat crown + team ribbon
            drawRoundRect(Color(0xFFE4C46B), Offset(cx - rad * 0.42f, cy - rad * 1.05f), Size(rad * 0.84f, rad * 0.34f), CornerRadius(6f, 6f))
            drawRect(teamColor, Offset(cx - rad * 0.42f, cy - rad * 0.78f), Size(rad * 0.84f, rad * 0.11f))

            // 3. Large unmistakable pickaxe/axe held high in front of body
            val toolBase = Offset(cx + dir * rad * 0.32f, cy + rad * 0.46f)
            val toolTip = Offset(cx + dir * rad * 1.12f, cy - rad * 0.78f)
            drawLine(Color(0xFF5D3B24), toolBase, toolTip, strokeWidth = 3.8f)
            val bladeHead = Path().apply {
                moveTo(toolTip.x - dir * rad * 0.28f, toolTip.y - rad * 0.24f)
                quadraticTo(
                    toolTip.x + dir * rad * 0.36f,
                    toolTip.y - rad * 0.06f,
                    toolTip.x + dir * rad * 0.18f,
                    toolTip.y + rad * 0.34f
                )
                lineTo(toolTip.x - dir * rad * 0.08f, toolTip.y + rad * 0.04f)
                close()
            }
            drawPath(bladeHead, color = Color(0xFFD0DCE3))
            drawPath(bladeHead, color = outline, style = Stroke(width = 1.4f))

            // 4. Oversized carried resource bundle on back/shoulder when transporting
            if (u.carryingAmount > 0) {
                val bundleColor = when (u.carryingType) {
                    ResourceType.FOOD -> BrightGold
                    ResourceType.WOOD -> Color(0xFF8D6E63)
                    ResourceType.STONE -> Color(0xFFCFD8DC)
                    ResourceType.IRON -> Color(0xFF78909C)
                    ResourceType.COPPER -> Color(0xFFE07A3C)
                    ResourceType.COAL -> Color(0xFF2C313A)
                    ResourceType.GOLD -> RoyalGold
                    null -> Color.White
                }
                val bx = cx - dir * rad * 0.72f
                val by = cy - rad * 0.08f
                drawCircle(bundleColor, radius = rad * 0.50f, center = Offset(bx, by))
                drawCircle(outline, radius = rad * 0.50f, center = Offset(bx, by), style = Stroke(width = 1.6f))
            }
        }
        UnitType.INFANTRY -> {
            // 1. Armored iron plate torso + broad shoulder pauldrons + bold team tabard
            drawRoundRect(Color(0xFF546E7A), Offset(cx - rad * 0.68f, cy - rad * 0.28f), Size(rad * 1.36f, rad * 1.15f), CornerRadius(6f, 6f))
            drawRoundRect(teamColor, Offset(cx - rad * 0.42f, cy - rad * 0.26f), Size(rad * 0.84f, rad * 1.08f), CornerRadius(4f, 4f))
            drawRoundRect(outline, Offset(cx - rad * 0.68f, cy - rad * 0.28f), Size(rad * 1.36f, rad * 1.15f), CornerRadius(6f, 6f), style = Stroke(width = 1.8f))
            // Shoulder pauldrons
            drawCircle(Color(0xFF90A4AE), radius = rad * 0.28f, center = Offset(cx - rad * 0.62f, cy - rad * 0.18f))
            drawCircle(Color(0xFF90A4AE), radius = rad * 0.28f, center = Offset(cx + rad * 0.62f, cy - rad * 0.18f))

            // 2. Gleaming steel helmet + bold flowing team crest plume
            drawCircle(Color(0xFFC5D2D9), radius = rad * 0.46f, center = Offset(cx, cy - rad * 0.56f))
            drawCircle(outline, radius = rad * 0.46f, center = Offset(cx, cy - rad * 0.56f), style = Stroke(width = 1.6f))
            val plume = Path().apply {
                moveTo(cx, cy - rad * 1.02f)
                quadraticTo(cx - dir * rad * 0.52f, cy - rad * 1.28f, cx - dir * rad * 0.72f, cy - rad * 0.78f)
                lineTo(cx - dir * rad * 0.20f, cy - rad * 0.84f)
                close()
            }
            drawPath(plume, color = teamBright)
            drawPath(plume, color = outline, style = Stroke(width = 1.2f))

            // 3. Tall prominent kite/tower shield with golden cross emblem!
            val shieldW = rad * 0.64f
            val shieldH = rad * 1.08f
            val shieldX = cx - dir * rad * 0.74f - shieldW * 0.5f
            val shieldY = cy - rad * 0.28f
            drawRoundRect(teamColor, Offset(shieldX, shieldY), Size(shieldW, shieldH), CornerRadius(6f, 6f))
            drawRoundRect(BrightGold, Offset(shieldX, shieldY), Size(shieldW, shieldH), CornerRadius(6f, 6f), style = Stroke(width = 2.0f))
            drawLine(BrightGold, Offset(shieldX + shieldW * 0.5f, shieldY + 4f), Offset(shieldX + shieldW * 0.5f, shieldY + shieldH - 4f), strokeWidth = 2.0f)
            drawLine(BrightGold, Offset(shieldX + 3f, shieldY + shieldH * 0.36f), Offset(shieldX + shieldW - 3f, shieldY + shieldH * 0.36f), strokeWidth = 2.0f)

            // 4. Tall gleaming upright spear/halberd towering above helmet
            val spearX = cx + dir * rad * 0.76f
            drawLine(Color(0xFF4E342E), Offset(spearX, cy + rad * 0.72f), Offset(spearX, cy - rad * 1.38f), strokeWidth = 3.2f)
            val spearTip = Path().apply {
                moveTo(spearX, cy - rad * 1.72f)
                lineTo(spearX + rad * 0.22f, cy - rad * 1.22f)
                lineTo(spearX - rad * 0.22f, cy - rad * 1.22f)
                close()
            }
            drawPath(spearTip, color = Color(0xFFECEFF1))
            drawPath(spearTip, color = outline, style = Stroke(width = 1.3f))
        }
        UnitType.ARCHER -> {
            // 1. Agile forest-green ranger jerkin + team-colored cloak & hood
            drawRoundRect(Color(0xFF3E6837), Offset(cx - rad * 0.54f, cy - rad * 0.24f), Size(rad * 1.08f, rad * 1.06f), CornerRadius(6f, 6f))
            drawRoundRect(teamColor, Offset(cx - rad * 0.62f, cy - rad * 0.30f), Size(rad * 1.24f, rad * 0.42f), CornerRadius(5f, 5f))
            drawRoundRect(outline, Offset(cx - rad * 0.54f, cy - rad * 0.24f), Size(rad * 1.08f, rad * 1.06f), CornerRadius(6f, 6f), style = Stroke(width = 1.6f))

            // 2. Diagonal leather quiver with visible white-fletched arrows on back
            drawLine(Color(0xFF6D4C41), Offset(cx - dir * rad * 0.64f, cy - rad * 0.74f), Offset(cx - dir * rad * 0.16f, cy + rad * 0.36f), strokeWidth = 5.0f)
            drawLine(Color.White, Offset(cx - dir * rad * 0.74f, cy - rad * 0.88f), Offset(cx - dir * rad * 0.58f, cy - rad * 0.66f), strokeWidth = 2.6f)
            drawLine(Color.White, Offset(cx - dir * rad * 0.54f, cy - rad * 0.92f), Offset(cx - dir * rad * 0.48f, cy - rad * 0.68f), strokeWidth = 2.6f)

            // 3. Pointed archer hood in team color
            val hood = Path().apply {
                moveTo(cx - dir * rad * 0.56f, cy - rad * 0.86f)
                lineTo(cx + dir * rad * 0.44f, cy - rad * 0.58f)
                lineTo(cx + dir * rad * 0.28f, cy - rad * 0.18f)
                lineTo(cx - dir * rad * 0.46f, cy - rad * 0.26f)
                close()
            }
            drawPath(hood, color = teamColor)
            drawPath(hood, color = outline, style = Stroke(width = 1.5f))

            // 4. Oversized curved recurve longbow + tight bowstring + nocked arrow pointing forward!
            val bowX = cx + dir * rad * 0.42f
            drawArc(
                color = Color(0xFFD9A05B),
                startAngle = if (dir > 0) -78f else 102f,
                sweepAngle = 156f,
                useCenter = false,
                topLeft = Offset(bowX - rad * 0.52f, cy - rad * 0.92f),
                size = Size(rad * 1.15f, rad * 1.84f),
                style = Stroke(width = 4.2f)
            )
            val strX = bowX + dir * rad * 0.10f
            drawLine(Color.White.copy(alpha = 0.92f), Offset(strX, cy - rad * 0.84f), Offset(strX, cy + rad * 0.84f), strokeWidth = 1.5f)
            // Nocked arrow pointing outward
            val arrowTipX = bowX + dir * rad * 1.18f
            drawLine(Color(0xFFECEFF1), Offset(cx + dir * rad * 0.12f, cy), Offset(arrowTipX, cy), strokeWidth = 2.4f)
            drawCircle(BrightGold, radius = 2.6f, center = Offset(arrowTipX, cy))
        }
        UnitType.DEMOLITION -> {
            // 1. Bulky dark riveted iron siege chassis + team-colored armor shoulders
            drawRoundRect(Color(0xFF3A3531), Offset(cx - rad * 0.78f, cy - rad * 0.34f), Size(rad * 1.56f, rad * 1.24f), CornerRadius(7f, 7f))
            drawRect(teamColor, Offset(cx - rad * 0.78f, cy - rad * 0.10f), Size(rad * 1.56f, rad * 0.32f))
            drawRoundRect(outline, Offset(cx - rad * 0.78f, cy - rad * 0.34f), Size(rad * 1.56f, rad * 1.24f), CornerRadius(7f, 7f), style = Stroke(width = 2.0f))

            // 2. Heavy iron siege war-helm with dark visor slit
            drawCircle(Color(0xFF78909C), radius = rad * 0.48f, center = Offset(cx, cy - rad * 0.56f))
            drawCircle(outline, radius = rad * 0.48f, center = Offset(cx, cy - rad * 0.56f), style = Stroke(width = 1.8f))
            drawLine(outline, Offset(cx - rad * 0.28f, cy - rad * 0.54f), Offset(cx + rad * 0.28f, cy - rad * 0.54f), strokeWidth = 2.8f)

            // 3. Glowing orange-red powder keg strapped prominently in front with live spark
            drawRoundRect(Color(0xFFE65100), Offset(cx - rad * 0.46f, cy + rad * 0.14f), Size(rad * 0.92f, rad * 0.66f), CornerRadius(5f, 5f))
            drawRoundRect(BrightGold, Offset(cx - rad * 0.46f, cy + rad * 0.14f), Size(rad * 0.92f, rad * 0.66f), CornerRadius(5f, 5f), style = Stroke(width = 1.6f))
            drawCircle(Color(0xFFFFEE58), radius = rad * 0.18f, center = Offset(cx, cy + rad * 0.08f))

            // 4. Giant raised two-handed iron siege hammer/maul
            val hBase = Offset(cx + dir * rad * 0.38f, cy + rad * 0.56f)
            val hTop = Offset(cx + dir * rad * 1.02f, cy - rad * 0.98f)
            drawLine(Color(0xFF4E342E), hBase, hTop, strokeWidth = 4.2f)
            val maulLeft = hTop.x - rad * 0.46f
            drawRoundRect(Color(0xFFB0BEC5), Offset(maulLeft, hTop.y - rad * 0.26f), Size(rad * 0.92f, rad * 0.52f), CornerRadius(4f, 4f))
            drawRoundRect(outline, Offset(maulLeft, hTop.y - rad * 0.26f), Size(rad * 0.92f, rad * 0.52f), CornerRadius(4f, 4f), style = Stroke(width = 1.8f))
        }
    }

    if (u.hp < u.maxHp) {
        drawBar(cx - rad, cy - rad - 13f, rad * 2f, u.hp / u.maxHp, if (u.faction == Faction.PLAYER) EmeraldPeace else CrimsonGlow)
    }
}

private fun DrawScope.drawMythicalRoc(
    roc: RocState,
    pos: Offset,
    tilePx: Float,
    selected: Boolean,
    textMeasurer: TextMeasurer,
    time: Float = 0f
) {
    val span = tilePx * (2.65f + (roc.capacityLevel - 1) * 0.16f)
    val flap = sin(roc.wingPhase) * span * 0.16f
    val shadowOffset = Offset(pos.x + tilePx * 0.9f, pos.y + tilePx * 1.1f)
    val visionPx = RocManager.visionRadius(roc) * tilePx
    val isPlayer = roc.faction == Faction.PLAYER

    if (isPlayer) {
        drawCircle(
            color = if (roc.autoExplore) EmeraldPeace.copy(alpha = 0.36f) else SkyRocGlow.copy(alpha = 0.24f),
            radius = visionPx,
            center = pos,
            style = Stroke(
                width = if (roc.autoExplore) 3.0f else 2.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), phase = if (roc.autoExplore) -time * 28f else 0f)
            )
        )
    } else if (roc.autoExplore) {
        drawCircle(
            color = CrimsonGlow.copy(alpha = 0.26f),
            radius = span * 0.95f,
            center = pos,
            style = Stroke(width = 2.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), phase = -time * 22f))
        )
    }

    // Offset dark ground shadow showing high altitude
    val eaglePath = Path().apply {
        // Head & sharp beak pointing UP
        moveTo(0f, -span * 0.42f)
        lineTo(span * 0.08f, -span * 0.28f)
        lineTo(span * 0.15f, -span * 0.18f)
        // Right swept majestic feathered wing
        quadraticTo(span * 0.52f, -span * 0.48f + flap, span * 1.08f, -span * 0.28f + flap * 1.2f)
        lineTo(span * 0.88f, -span * 0.06f + flap * 0.9f)
        lineTo(span * 1.00f, span * 0.03f + flap * 0.8f)
        lineTo(span * 0.72f, span * 0.10f + flap * 0.6f)
        lineTo(span * 0.80f, span * 0.20f + flap * 0.5f)
        lineTo(span * 0.42f, span * 0.20f + flap * 0.2f)
        lineTo(span * 0.16f, span * 0.18f)
        // Fanned royal tail feathers
        lineTo(span * 0.24f, span * 0.46f)
        lineTo(0f, span * 0.54f)
        lineTo(-span * 0.24f, span * 0.46f)
        lineTo(-span * 0.16f, span * 0.18f)
        // Left swept majestic feathered wing
        lineTo(-span * 0.42f, span * 0.20f + flap * 0.2f)
        lineTo(-span * 0.80f, span * 0.20f + flap * 0.5f)
        lineTo(-span * 0.72f, span * 0.10f + flap * 0.6f)
        lineTo(-span * 1.00f, span * 0.03f + flap * 0.8f)
        lineTo(-span * 0.88f, -span * 0.06f + flap * 0.9f)
        lineTo(-span * 1.08f, -span * 0.28f + flap * 1.2f)
        quadraticTo(-span * 0.52f, -span * 0.48f + flap, -span * 0.15f, -span * 0.18f)
        lineTo(-span * 0.08f, -span * 0.28f)
        close()
    }

    withTransform({ translate(shadowOffset.x, shadowOffset.y) }) {
        drawPath(eaglePath, color = Color(0x36000000))
    }

    val coreColor = if (isPlayer) Color(0xFFFFF3C4) else Color(0xFFFFB4AB)
    val midFeather = if (isPlayer) Color(0xFFE9B949) else Color(0xFFD94136)
    val tipFeather = if (isPlayer) Color(0xFFB57C19) else Color(0xFF6B1813)
    val outlineCol = if (isPlayer) Color(0xFF472C04) else Color(0xFF330A07)

    withTransform({ translate(pos.x, pos.y) }) {
        drawPath(
            path = eaglePath,
            brush = Brush.radialGradient(
                colors = listOf(coreColor, midFeather, tipFeather),
                center = Offset(0f, -span * 0.06f),
                radius = span * 1.1f
            )
        )
        drawPath(eaglePath, color = outlineCol, style = Stroke(width = 2.2f))

        // Inner wing feather lines for crisp unmistakable bird detail
        drawLine(coreColor.copy(alpha = 0.7f), Offset(0f, -span * 0.18f), Offset(span * 0.65f, -span * 0.16f + flap * 0.8f), strokeWidth = 2.5f)
        drawLine(coreColor.copy(alpha = 0.7f), Offset(0f, -span * 0.18f), Offset(-span * 0.65f, -span * 0.16f + flap * 0.8f), strokeWidth = 2.5f)

        // Bright golden beak & crown
        drawCircle(coreColor, radius = span * 0.09f, center = Offset(0f, -span * 0.22f))
        if (selected) {
            drawCircle(SkyRocGlow, radius = span * 0.72f, center = Offset.Zero, style = Stroke(width = 3.2f))
        }
    }

    // Offset capacity badge neatly to the top-right (never overlaps Town Center below!)
    if (roc.loadedUnitIds.isNotEmpty() || selected) {
        val cap = RocManager.carryingCapacity(roc)
        val badge = "${roc.loadedUnitIds.size}/$cap"
        val bx = pos.x + span * 0.42f
        val by = pos.y - span * 0.48f
        drawRoundRect(
            color = Color(0xEE141820),
            topLeft = Offset(bx, by),
            size = Size(54f, 20f),
            cornerRadius = CornerRadius(10f, 10f)
        )
        drawRoundRect(
            color = if (isPlayer) RoyalGold else CrimsonGlow,
            topLeft = Offset(bx, by),
            size = Size(54f, 20f),
            cornerRadius = CornerRadius(10f, 10f),
            style = Stroke(width = 1.4f)
        )
        drawText(
            textMeasurer = textMeasurer,
            text = badge,
            topLeft = Offset(bx + 9f, by + 2f),
            style = TextStyle(color = BrightGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        )
    }
}

private fun DrawScope.drawBar(x: Float, y: Float, width: Float, ratio: Float, color: Color) {
    val r = ratio.coerceIn(0f, 1f)
    drawRoundRect(Color(0xBB000000), Offset(x, y), Size(width, 6f), CornerRadius(3f, 3f))
    drawRoundRect(color, Offset(x + 1f, y + 1f), Size((width - 2f) * r, 4f), CornerRadius(2f, 2f))
}
