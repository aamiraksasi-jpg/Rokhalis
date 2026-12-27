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
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.RallyPoint
import com.example.game.model.RallyPointTargetType
import com.example.game.model.RocState
import com.example.game.model.Territory
import com.example.game.model.UnitActivity
import com.example.ui.CameraState
import com.example.ui.components.renderers.drawClassicBuilding
import com.example.ui.components.renderers.drawClassicResourceNode
import com.example.ui.components.renderers.drawClassicTerrainTile
import com.example.ui.components.renderers.drawClassicTerritory
import com.example.ui.components.renderers.drawClassicUnit
import com.example.ui.components.renderers.drawExpansionZone
import com.example.ui.components.renderers.drawKingdomDirtRoads
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.FogExploredOverlay
import com.example.ui.theme.FogUnexplored
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.LapisPlayer
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SkyRocGlow
import kotlin.math.ceil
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

        val minTx = floor((-originX) / tilePx).toInt().coerceAtLeast(0)
        val maxTx = ceil((size.width - originX) / tilePx).toInt().coerceAtMost(gameState.worldWidth - 1)
        val minTy = floor((-originY) / tilePx).toInt().coerceAtLeast(0)
        val maxTy = ceil((size.height - originY) / tilePx).toInt().coerceAtMost(gameState.worldHeight - 1)

        drawRect(color = FogUnexplored)

        val time = gameState.elapsedTime
        val highQ = gameState.settings.highQualityTerrain

        // 1. Camera-culled organic terrain tiles (no visible tile grid lines)
        for (ty in minTy..maxTy) {
            for (tx in minTx..maxTx) {
                if (chunkManager.getFog(tx, ty) == FogState.UNEXPLORED) continue
                val sx = originX + tx * tilePx
                val sy = originY + ty * tilePx
                drawClassicTerrainTile(chunkManager.getTerrain(tx, ty), tx, ty, sx, sy, tilePx, time, highQ)
            }
        }

        // 1.5. Worn dirt roads linking Town Center to fixed mines and settlements
        drawKingdomDirtRoads(gameState, ::toScreen, tilePx)

        // 2. Neutral open expansion zones (establish new settlements freely — no land purchasing)
        val highlightExpand = commandMode == CommandMode.PLACE_BUILDING && pendingBuildingType == BuildingType.SETTLEMENT_CENTER
        gameState.expansionZones.forEach { zone ->
            val occupied = gameState.allSettlements().any { it.containsPoint(zone.centerX, zone.centerY) }
            if (occupied) return@forEach
            val explored = chunkManager.getFog(zone.centerX.toInt(), zone.centerY.toInt()) != FogState.UNEXPLORED
            if (!explored && !highlightExpand) return@forEach
            drawExpansionZone(zone, ::toScreen, tilePx, highlightExpand, textMeasurer)
        }

        // 2.5. Main kingdom & square-bordered settlement territories colored per kingdom
        gameState.playerKingdom.let { k ->
            drawClassicTerritory(k.territory, k.peaceWarState, Faction.PLAYER, ::toScreen, tilePx, time, isSettlement = false)
            k.settlements.forEach { s ->
                s.allTerritories().forEach { t ->
                    drawClassicTerritory(
                        t, k.peaceWarState, Faction.PLAYER, ::toScreen, tilePx, time,
                        isSettlement = true,
                        customColor = LapisPlayer,
                        customGlow = LapisGlow
                    )
                }
                if (s.id in gameState.threatenedSettlementIds) {
                    val pulse = 0.55f + 0.45f * kotlin.math.abs(sin(time * 4.5f))
                    val c = s.baseTerritory
                    val half = c.radius * tilePx
                    val sc = toScreen(c.centerX, c.centerY)
                    drawRect(
                        color = CrimsonEnemy.copy(alpha = 0.55f + 0.4f * pulse),
                        topLeft = Offset(sc.x - half - 4f, sc.y - half - 4f),
                        size = Size((half + 4f) * 2f, (half + 4f) * 2f),
                        style = Stroke(width = 3.2f + 2.0f * pulse)
                    )
                }
            }
        }
        gameState.enemyKingdom.let { k ->
            drawClassicTerritory(k.territory, k.peaceWarState, Faction.ENEMY, ::toScreen, tilePx, time, isSettlement = false)
            k.settlements.forEach { s ->
                val profile = gameState.enemyProfile(s.ownerKingdomId)
                val kCol = profile?.let { Color(it.colorHex) } ?: CrimsonEnemy
                val kGlow = profile?.let { Color(it.glowColorHex) } ?: CrimsonGlow
                s.allTerritories().forEach { t ->
                    drawClassicTerritory(
                        t, k.peaceWarState, Faction.ENEMY, ::toScreen, tilePx, time,
                        isSettlement = true,
                        customColor = kCol,
                        customGlow = kGlow
                    )
                }
            }
        }

        // 3. Natural Resource Nodes, layered forests, stumps, and fixed infinite mines
        for (node in gameState.resourceNodes) {
            if (node.tileX !in minTx..maxTx || node.tileY !in minTy..maxTy) continue
            if (chunkManager.getFog(node.tileX, node.tileY) == FogState.UNEXPLORED) continue
            val pos = toScreen(node.tileX + 0.5f, node.tileY + 0.5f)
            drawClassicResourceNode(node, pos, tilePx, node.id == selectedResourceNodeId, time, textMeasurer)
        }

        // 4. Oblique 2.5D Buildings (strictly viewport-culled; level-1 silhouette preserved on upgrade)
        for (b in gameState.buildings) {
            if (b.tileX + b.sizeTiles < minTx - 2 || b.tileX > maxTx + 2 ||
                b.tileY + b.sizeTiles < minTy - 2 || b.tileY > maxTy + 2
            ) continue
            val isVisibleOrPlayer = b.faction == Faction.PLAYER ||
                chunkManager.getFog(b.centerX.toInt(), b.centerY.toInt()) != FogState.UNEXPLORED
            if (!isVisibleOrPlayer) continue
            val topLeft = toScreen(b.tileX.toFloat(), b.tileY.toFloat())
            val profile = if (b.faction == Faction.ENEMY) gameState.enemyProfile(b.ownerKingdomId) else null
            val bColor = profile?.let { Color(it.colorHex) }
            val bGlow = profile?.let { Color(it.glowColorHex) }
            drawClassicBuilding(b, topLeft, tilePx, b.id == selectedBuildingId, time, textMeasurer, bColor, bGlow)

            // Clear on-map protection & kingdom ownership badges above Town Centers and Settlement Centers
            if (b.isComplete && (b.type == com.example.game.model.BuildingType.TOWN_CENTER || b.type == com.example.game.model.BuildingType.SETTLEMENT_CENTER)) {
                val k = gameState.kingdom(b.faction)
                val (badgeText, badgeColor) = if (b.type == com.example.game.model.BuildingType.SETTLEMENT_CENTER) {
                    if (b.faction == Faction.ENEMY && profile != null) {
                        "${profile.nameAr} • مكشوفة" to Color(profile.glowColorHex)
                    } else {
                        "مستوطنة مكشوفة" to com.example.ui.theme.AmberReturning
                    }
                } else {
                    when {
                        k.defeated -> "مهزومة" to com.example.ui.theme.CrimsonEnemy
                        k.peaceWarState == com.example.game.model.PeaceWarState.PEACE -> "محمية (سلام)" to com.example.ui.theme.EmeraldPeace
                        k.peaceWarState == com.example.game.model.PeaceWarState.WAR -> "مكشوفة! (حرب)" to com.example.ui.theme.CrimsonEnemy
                        else -> "عودة للحماية" to com.example.ui.theme.AmberReturning
                    }
                }
                val bw = if (b.type == com.example.game.model.BuildingType.SETTLEMENT_CENTER && b.faction == Faction.ENEMY) 128f else if (b.type == com.example.game.model.BuildingType.SETTLEMENT_CENTER) 96f else 84f
                val bx = topLeft.x + (b.sizeTiles * tilePx - bw) * 0.5f
                val by = topLeft.y - 24f
                drawRoundRect(
                    color = Color(0xDD1A1510),
                    topLeft = Offset(bx, by),
                    size = androidx.compose.ui.geometry.Size(bw, 17f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f)
                )
                drawRoundRect(
                    color = badgeColor,
                    topLeft = Offset(bx, by),
                    size = androidx.compose.ui.geometry.Size(bw, 17f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f, 8f),
                    style = Stroke(width = 1.3f)
                )
                drawText(
                    textMeasurer = textMeasurer,
                    text = badgeText,
                    topLeft = Offset(bx + 8f, by + 1.5f),
                    style = TextStyle(color = badgeColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                )
            }
        }

        // 4.5. Functional Rally Point Flags & connector lines
        for (b in gameState.buildings) {
            val rally = b.rallyPoint ?: continue
            if (b.faction == Faction.ENEMY && chunkManager.getFog(rally.x.toInt(), rally.y.toInt()) != FogState.VISIBLE) continue
            val profile = if (b.faction == Faction.ENEMY) gameState.enemyProfile(b.ownerKingdomId) else null
            drawRallyFlag(b, rally, ::toScreen, tilePx, b.id == selectedBuildingId, time, profile?.let { Color(it.colorHex) }, profile?.let { Color(it.glowColorHex) })
        }

        // 5. Historical animated Units (Workers with tools/loads, Infantry, Archers, Demolition)
        for (u in gameState.units) {
            if (u.activity == UnitActivity.LOADED_IN_ROC) continue
            if (u.x < minTx - 2 || u.x > maxTx + 2 || u.y < minTy - 2 || u.y > maxTy + 2) continue
            if (u.faction == Faction.ENEMY && chunkManager.getFog(u.x.toInt(), u.y.toInt()) != FogState.VISIBLE) continue
            val profile = if (u.faction == Faction.ENEMY) gameState.enemyProfile(u.ownerKingdomId) else null
            drawClassicUnit(u, toScreen(u.x, u.y), tilePx, u.id in selectedUnitIds, time, profile?.let { Color(it.colorHex) }, profile?.let { Color(it.glowColorHex) })
        }

        // 6. Projectiles (viewport-culled)
        for (p in gameState.projectiles) {
            val px = p.fromX + (p.toX - p.fromX) * p.progress
            val py = p.fromY + (p.toY - p.fromY) * p.progress
            if (px < minTx - 2 || px > maxTx + 2 || py < minTy - 2 || py > maxTy + 2) continue
            val arcLift = sin(p.progress * Math.PI.toFloat()) * tilePx * (if (p.isTowerShot) 0.55f else 0.35f)
            val s = toScreen(px, py)
            val projProfile = if (p.faction == Faction.ENEMY) gameState.enemyProfile(p.ownerKingdomId) else null
            val color = if (p.isTowerShot) BrightGold else if (p.faction == Faction.PLAYER) Color(0xFFB3E5FC) else projProfile?.let { Color(it.glowColorHex) } ?: Color(0xFFFFB4AB)
            drawCircle(color = color, radius = (if (p.isTowerShot) 4.5f else 3f) * camera.zoom, center = Offset(s.x, s.y - arcLift))
        }

        // 6.5. Active battle markers (viewport-culled)
        for (bp in gameState.activeBattlePoints) {
            if (bp.x < minTx - 3 || bp.x > maxTx + 3 || bp.y < minTy - 3 || bp.y > maxTy + 3) continue
            val s = toScreen(bp.x, bp.y)
            val pulse = 0.5f + 0.5f * kotlin.math.abs(sin(time * 5.2f))
            val r = (10f + 7f * pulse) * camera.zoom
            drawCircle(
                color = CrimsonEnemy.copy(alpha = 0.25f + 0.2f * pulse),
                radius = r,
                center = s
            )
            drawCircle(
                color = BrightGold.copy(alpha = 0.7f + 0.3f * pulse),
                radius = r,
                center = s,
                style = Stroke(width = 1.6f)
            )
            val cross = 5.5f * camera.zoom
            drawLine(CrimsonGlow, Offset(s.x - cross, s.y - cross), Offset(s.x + cross, s.y + cross), strokeWidth = 2f)
            drawLine(CrimsonGlow, Offset(s.x + cross, s.y - cross), Offset(s.x - cross, s.y + cross), strokeWidth = 2f)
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

        // 8. Visual FX (viewport-culled)
        if (gameState.settings.showParticles) {
            for (fx in gameState.effects) {
                if (fx.x < minTx - 2 || fx.x > maxTx + 2 || fx.y < minTy - 2 || fx.y > maxTy + 2) continue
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

        // 9. Command mode placement preview
        if (commandMode == CommandMode.PLACE_BUILDING && pendingBuildingType != null) {
            val sz = (GameConfig.BUILDING_DEFS[pendingBuildingType]?.sizeTiles ?: 2) * tilePx
            val center = Offset(size.width * 0.5f - sz * 0.5f, size.height * 0.5f - sz * 0.5f)
            drawRoundRect(EmeraldPeace.copy(alpha = 0.25f), center, Size(sz, sz), CornerRadius(8f, 8f))
            drawRoundRect(EmeraldPeace, center, Size(sz, sz), CornerRadius(8f, 8f), style = Stroke(width = 3f))
        }
        if (commandMode == CommandMode.PLANT_TREE) {
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(EmeraldPeace.copy(alpha = 0.22f), radius = tilePx * 0.6f, center = center)
            drawCircle(EmeraldPeace, radius = tilePx * 0.6f, center = center, style = Stroke(2.6f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))))
        }

        // 10. Roc deployment rings & flight path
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
            drawLine(
                color = SkyRocGlow.copy(alpha = 0.45f),
                start = toScreen(gameState.playerRoc.x, gameState.playerRoc.y),
                end = toScreen(tx, ty),
                strokeWidth = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            )
        }

        // 11. The unique mythical Rocs soaring above the battlefield
        if (chunkManager.getFog(gameState.enemyRoc.x.toInt(), gameState.enemyRoc.y.toInt()) != FogState.UNEXPLORED ||
            gameState.enemyRoc.activeDeployment != null
        ) {
            drawMythicalRoc(gameState.enemyRoc, toScreen(gameState.enemyRoc.x, gameState.enemyRoc.y), tilePx, false, textMeasurer, time)
        }
        drawMythicalRoc(gameState.playerRoc, toScreen(gameState.playerRoc.x, gameState.playerRoc.y), tilePx, selectedRoc, textMeasurer, time)
    }
}

private fun DrawScope.drawRallyFlag(
    building: Building,
    rally: RallyPoint,
    toScreen: (Float, Float) -> Offset,
    tilePx: Float,
    selected: Boolean,
    time: Float,
    customColor: Color? = null,
    customGlow: Color? = null
) {
    val bPos = toScreen(building.centerX, building.centerY)
    val flagPos = toScreen(rally.x, rally.y)
    val kingdomColor = customColor ?: if (building.faction == Faction.PLAYER) LapisPlayer else CrimsonEnemy
    val kingdomGlow = customGlow ?: if (building.faction == Faction.PLAYER) LapisGlow else CrimsonGlow
    val ringColor = when (rally.targetType) {
        RallyPointTargetType.FOREST -> Color(0xFF4CAF50)
        RallyPointTargetType.RESOURCE -> BrightGold
        RallyPointTargetType.FARM -> EmeraldPeace
        RallyPointTargetType.GROUND -> kingdomGlow
    }

    drawLine(
        color = kingdomGlow.copy(alpha = if (selected) 0.92f else 0.34f),
        start = bPos,
        end = flagPos,
        strokeWidth = if (selected) 3.2f else 1.8f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), phase = -time * 24f)
    )

    val pulse = if (selected) 1f + sin(time * 5f) * 0.14f else 1f
    val ringRadius = tilePx * (if (selected) 0.42f else 0.30f) * pulse
    drawCircle(ringColor.copy(alpha = if (selected) 0.25f else 0.12f), radius = ringRadius, center = flagPos)
    drawCircle(ringColor.copy(alpha = if (selected) 0.95f else 0.65f), radius = ringRadius, center = flagPos, style = Stroke(if (selected) 2.8f else 1.8f))

    val poleHeight = tilePx * (if (selected) 0.95f else 0.78f)
    val poleTop = Offset(flagPos.x, flagPos.y - poleHeight)
    drawLine(Color(0xFFD9B86C), Offset(flagPos.x, flagPos.y), poleTop, strokeWidth = if (selected) 3.2f else 2.4f)
    drawCircle(BrightGold, radius = 3.2f, center = poleTop)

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

    val eaglePath = Path().apply {
        moveTo(0f, -span * 0.42f)
        lineTo(span * 0.08f, -span * 0.28f)
        lineTo(span * 0.15f, -span * 0.18f)
        quadraticTo(span * 0.52f, -span * 0.48f + flap, span * 1.08f, -span * 0.28f + flap * 1.2f)
        lineTo(span * 0.88f, -span * 0.06f + flap * 0.9f)
        lineTo(span * 1.00f, span * 0.03f + flap * 0.8f)
        lineTo(span * 0.72f, span * 0.10f + flap * 0.6f)
        lineTo(span * 0.80f, span * 0.20f + flap * 0.5f)
        lineTo(span * 0.42f, span * 0.20f + flap * 0.2f)
        lineTo(span * 0.16f, span * 0.18f)
        lineTo(span * 0.24f, span * 0.46f)
        lineTo(0f, span * 0.54f)
        lineTo(-span * 0.24f, span * 0.46f)
        lineTo(-span * 0.16f, span * 0.18f)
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
        drawLine(coreColor.copy(alpha = 0.7f), Offset(0f, -span * 0.18f), Offset(span * 0.65f, -span * 0.16f + flap * 0.8f), strokeWidth = 2.5f)
        drawLine(coreColor.copy(alpha = 0.7f), Offset(0f, -span * 0.18f), Offset(-span * 0.65f, -span * 0.16f + flap * 0.8f), strokeWidth = 2.5f)
        drawCircle(coreColor, radius = span * 0.09f, center = Offset(0f, -span * 0.22f))
        if (selected) {
            drawCircle(SkyRocGlow, radius = span * 0.72f, center = Offset.Zero, style = Stroke(width = 3.2f))
        }
    }

    if (roc.loadedUnitIds.isNotEmpty() || selected) {
        val cap = RocManager.carryingCapacity(roc)
        val badge = "${roc.loadedUnitIds.size}/$cap"
        val bx = pos.x + span * 0.42f
        val by = pos.y - span * 0.48f
        drawRoundRect(Color(0xEE141820), Offset(bx, by), Size(54f, 20f), CornerRadius(10f, 10f))
        drawRoundRect(if (isPlayer) RoyalGold else CrimsonGlow, Offset(bx, by), Size(54f, 20f), CornerRadius(10f, 10f), style = Stroke(width = 1.4f))
        drawText(
            textMeasurer = textMeasurer,
            text = badge,
            topLeft = Offset(bx + 9f, by + 2f),
            style = TextStyle(color = BrightGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        )
    }
}
