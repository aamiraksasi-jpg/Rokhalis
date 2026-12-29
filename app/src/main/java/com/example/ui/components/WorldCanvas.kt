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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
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
import com.example.game.model.PeaceWarState
import com.example.game.model.RallyPoint
import com.example.game.model.RallyPointTargetType
import com.example.game.model.ResourceNode
import com.example.game.model.RocState
import com.example.game.model.TerrainType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.ui.CameraState
import com.example.ui.components.renderers.IsoProjector
import com.example.ui.components.renderers.drawClassicMountainPeak3D
import com.example.ui.components.renderers.drawClassicResourceNode
import com.example.ui.components.renderers.drawClassicUnit
import com.example.ui.components.renderers.drawIsoBuilding
import com.example.ui.components.renderers.drawIsoExpansionZone
import com.example.ui.components.renderers.drawIsoQuad
import com.example.ui.components.renderers.drawIsoTerrainTile
import com.example.ui.components.renderers.drawIsoTerritory
import com.example.ui.components.renderers.drawKingdomDirtRoads
import com.example.ui.components.renderers.terrainElevation
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.FogExploredOverlay
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.LapisPlayer
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SkyRocGlow
import kotlin.math.abs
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
    onTapWorld: (Float, Float, Float) -> Unit,
    onLongPressWorld: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val minUnitTapHalfPx = with(LocalDensity.current) { 24.dp.toPx() }
    val sizeHolder = remember { CanvasSizeHolder() }
    val brushCache = remember { ScreenBrushCache() }
    val textLayoutCache = remember { HashMap<String, TextLayoutResult>(64) }
    val measureCached: (String, TextStyle) -> TextLayoutResult = remember(textMeasurer) {
        { text, style ->
            val key = "${text}|${style.color.value}|${style.fontSize.value}"
            textLayoutCache.getOrPut(key) {
                if (textLayoutCache.size > 160) textLayoutCache.clear()
                textMeasurer.measure(text, style)
            }
        }
    }

    // Zero-allocation unit-radius fog & dash caches reused across every frame
    val fogBaseColor = remember { Color(0xFF0A0E18) }
    val fogExploredBorderBrush = remember {
        Brush.radialGradient(
            colors = listOf(FogExploredOverlay.copy(alpha = 0.52f), Color.Transparent),
            center = Offset.Zero,
            radius = 1f
        )
    }
    val fogExploredOuterBrush = remember {
        Brush.radialGradient(
            colors = listOf(Color.Transparent, fogBaseColor.copy(alpha = 0.55f)),
            center = Offset.Zero,
            radius = 1f
        )
    }
    val fogUnexploredPuffBrush = remember {
        Brush.radialGradient(
            colors = listOf(
                fogBaseColor.copy(alpha = 0.92f),
                fogBaseColor.copy(alpha = 0.56f),
                Color.Transparent
            ),
            center = Offset.Zero,
            radius = 1f
        )
    }
    val fogVisibleEdgeBrush = remember {
        Brush.radialGradient(
            colors = listOf(Color.Transparent, fogBaseColor.copy(alpha = 0.42f)),
            center = Offset.Zero,
            radius = 1f
        )
    }
    val dashMain = remember { PathEffect.dashPathEffect(floatArrayOf(18f, 10f)) }
    val dashSettle = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 7f)) }
    val dashZone = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 10f)) }
    val dashPlant = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 6f)) }
    val dashRoc = remember { PathEffect.dashPathEffect(floatArrayOf(14f, 10f)) }

    // Scratch lists reused across frames to eliminate GC churn at 20Hz
    val visibleMountains = remember { ArrayList<Pair<Int, Int>>(64) }
    val depthItems = remember { ArrayList<DepthDrawable>(256) }
    val badgeBuildings = remember { ArrayList<Building>(16) }
    val buildingTopScreenBounds = remember { ArrayList<Triple<Float, Float, Float>>(48) }
    val placedPopBoxes = remember { ArrayList<Pair<Offset, Size>>(32) }
    val popShadow = remember {
        androidx.compose.ui.graphics.Shadow(
            color = Color(0xE0000000),
            offset = Offset(1f, 1.5f),
            blurRadius = 3f
        )
    }

    val currentCamera by rememberUpdatedState(camera)
    val currentOnPan by rememberUpdatedState(onPan)
    val currentOnZoom by rememberUpdatedState(onZoom)
    val currentOnTap by rememberUpdatedState(onTapWorld)
    val currentOnLongPress by rememberUpdatedState(onLongPressWorld)
    val currentMinTapHalfPx by rememberUpdatedState(minUnitTapHalfPx)

    fun makeProjector(size: Size, cam: CameraState): IsoProjector {
        val tilePx = GameConfig.TILE_PIXEL_SIZE * cam.zoom
        return IsoProjector(
            centerX = cam.centerX,
            centerY = cam.centerY,
            screenCenterX = size.width * 0.5f,
            screenCenterY = size.height * 0.5f,
            tilePx = tilePx
        )
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    if (zoom != 1f) currentOnZoom(zoom)
                    val iso = makeProjector(sizeHolder.value, currentCamera)
                    val (dx, dy) = iso.screenPanToWorldDelta(pan.x, pan.y)
                    currentOnPan(dx, dy)
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { pos ->
                        val iso = makeProjector(sizeHolder.value, currentCamera)
                        val (wx, wy) = iso.unproject(pos.x, pos.y)
                        val hitRadius = maxOf(1.30f, currentMinTapHalfPx / (iso.tilePx * 0.65f).coerceAtLeast(1f)).coerceAtMost(2.8f)
                        currentOnTap(wx, wy, hitRadius)
                    },
                    onLongPress = { pos ->
                        val iso = makeProjector(sizeHolder.value, currentCamera)
                        val (wx, wy) = iso.unproject(pos.x, pos.y)
                        currentOnLongPress(wx, wy)
                    }
                )
            }
    ) {
        sizeHolder.value = size
        brushCache.ensure(size)
        val iso = makeProjector(size, camera)
        val tilePx = iso.tilePx
        val time = gameState.elapsedTime
        val highQ = gameState.settings.highQualityTerrain

        fun safeTerrain(tx: Int, ty: Int): TerrainType =
            if (tx in 0 until gameState.worldWidth && ty in 0 until gameState.worldHeight) {
                chunkManager.getTerrain(tx, ty)
            } else {
                TerrainType.GRASSLAND
            }

        fun groundZ(wx: Float, wy: Float): Float {
            val tx = wx.toInt().coerceIn(0, gameState.worldWidth - 1)
            val ty = wy.toInt().coerceIn(0, gameState.worldHeight - 1)
            return terrainElevation(safeTerrain(tx, ty), tx, ty)
        }

        fun toScreen(wx: Float, wy: Float): Offset = iso.project(wx, wy, groundZ(wx, wy))

        // Atmospheric twilight-blue fog background behind the 3D floating world slab (cached)
        drawRect(brush = brushCache.backgroundBrush)

        // Exact viewport corner culling for the rotated 2:1 isometric diamond grid (zero list alloc)
        val c0 = iso.unproject(0f, 0f)
        val c1 = iso.unproject(size.width, 0f)
        val c2 = iso.unproject(0f, size.height)
        val c3 = iso.unproject(size.width, size.height)
        val minTx = (floor(minOf(c0.first, c1.first, c2.first, c3.first)).toInt() - 4).coerceAtLeast(0)
        val maxTx = (ceil(maxOf(c0.first, c1.first, c2.first, c3.first)).toInt() + 4).coerceAtMost(gameState.worldWidth - 1)
        val minTy = (floor(minOf(c0.second, c1.second, c2.second, c3.second)).toInt() - 4).coerceAtLeast(0)
        val maxTy = (ceil(maxOf(c0.second, c1.second, c2.second, c3.second)).toInt() + 6).coerceAtMost(gameState.worldHeight - 1)

        // 1. Back-to-front (tx + ty) 3D extruded isometric terrain diamonds
        visibleMountains.clear()
        val minSum = minTx + minTy
        val maxSum = maxTx + maxTy
        val isPlacingBuilding = commandMode == CommandMode.PLACE_BUILDING && pendingBuildingType != null
        val placeGridHalf = (GameConfig.BUILDING_DEFS[pendingBuildingType]?.sizeTiles ?: 2) * 0.5f + 6f
        for (sum in minSum..maxSum) {
            val txStart = (sum - maxTy).coerceAtLeast(minTx)
            val txEnd = (sum - minTy).coerceAtMost(maxTx)
            for (tx in txStart..txEnd) {
                val ty = sum - tx
                if (chunkManager.getFog(tx, ty) == FogState.UNEXPLORED) continue
                val t = chunkManager.getTerrain(tx, ty)
                val showPlacementTile = isPlacingBuilding &&
                    abs(tx + 0.5f - camera.centerX) <= placeGridHalf &&
                    abs(ty + 0.5f - camera.centerY) <= placeGridHalf
                drawIsoTerrainTile(
                    iso = iso,
                    tile = t,
                    tx = tx,
                    ty = ty,
                    time = time,
                    highQ = highQ,
                    southTerrain = safeTerrain(tx, ty + 1),
                    eastTerrain = safeTerrain(tx + 1, ty),
                    northTerrain = safeTerrain(tx, ty - 1),
                    westTerrain = safeTerrain(tx - 1, ty),
                    showPlacementTile = showPlacementTile
                )
                if (highQ && t == TerrainType.MOUNTAIN) {
                    visibleMountains.add(tx to ty)
                }
            }
        }

        // 1.5. Worn dirt roads aligned on the 3D diamond ground plane (viewport-culled)
        drawKingdomDirtRoads(gameState, ::toScreen, tilePx * 0.85f, minTx, maxTx, minTy, maxTy)

        fun territoryVisible(cx: Float, cy: Float, radius: Float): Boolean =
            cx + radius >= minTx - 2 && cx - radius <= maxTx + 2 &&
                cy + radius >= minTy - 2 && cy - radius <= maxTy + 2

        // 2. Neutral expansion zones lying flat on the tilted 3D plane (viewport-culled)
        val highlightExpand = commandMode == CommandMode.PLACE_BUILDING && pendingBuildingType == BuildingType.SETTLEMENT_CENTER
        gameState.expansionZones.forEach { zone ->
            if (!territoryVisible(zone.centerX, zone.centerY, zone.radius)) return@forEach
            val occupied = gameState.allSettlements().any { it.containsPoint(zone.centerX, zone.centerY) }
            if (occupied) return@forEach
            val explored = chunkManager.getFog(zone.centerX.toInt(), zone.centerY.toInt()) != FogState.UNEXPLORED
            if (!explored && !highlightExpand) return@forEach
            drawIsoExpansionZone(iso, zone, highlightExpand, textMeasurer, cachedDashEffect = dashZone, measureCached = measureCached)
        }

        // 2.5. Main kingdom & square settlement territories on the 3D diamond plane (viewport-culled)
        gameState.playerKingdom.let { k ->
            if (territoryVisible(k.territory.centerX, k.territory.centerY, k.territory.radius)) {
                drawIsoTerritory(iso, k.territory, k.peaceWarState, Faction.PLAYER, time, isSettlement = false, cachedDashEffect = dashMain)
            }
            k.settlements.forEach { s ->
                s.allTerritories().forEach { t ->
                    if (territoryVisible(t.centerX, t.centerY, t.radius)) {
                        drawIsoTerritory(iso, t, k.peaceWarState, Faction.PLAYER, time, isSettlement = true, customColor = LapisPlayer, customGlow = LapisGlow, cachedDashEffect = dashSettle)
                    }
                }
                if (s.id in gameState.threatenedSettlementIds && territoryVisible(s.baseTerritory.centerX, s.baseTerritory.centerY, s.baseTerritory.radius)) {
                    val pulse = 0.55f + 0.45f * abs(sin(time * 4.5f))
                    val c = s.baseTerritory
                    drawIsoQuad(
                        iso,
                        c.centerX - c.radius - 0.15f,
                        c.centerY - c.radius - 0.15f,
                        c.centerX + c.radius + 0.15f,
                        c.centerY + c.radius + 0.15f,
                        0.12f,
                        color = Color.Transparent,
                        strokeColor = CrimsonEnemy.copy(alpha = 0.55f + 0.4f * pulse),
                        strokeWidth = 3.2f + 2.0f * pulse
                    )
                }
            }
        }
        gameState.enemyKingdom.let { k ->
            if (territoryVisible(k.territory.centerX, k.territory.centerY, k.territory.radius)) {
                drawIsoTerritory(iso, k.territory, k.peaceWarState, Faction.ENEMY, time, isSettlement = false, cachedDashEffect = dashMain)
            }
            k.settlements.forEach { s ->
                val profile = gameState.enemyProfile(s.ownerKingdomId)
                val kCol = profile?.let { Color(it.colorHex) } ?: CrimsonEnemy
                val kGlow = profile?.let { Color(it.glowColorHex) } ?: CrimsonGlow
                s.allTerritories().forEach { t ->
                    if (territoryVisible(t.centerX, t.centerY, t.radius)) {
                        drawIsoTerritory(iso, t, k.peaceWarState, Faction.ENEMY, time, isSettlement = true, customColor = kCol, customGlow = kGlow, cachedDashEffect = dashSettle)
                    }
                }
            }
        }

        // 3–5. Unified Isometric 3D Depth-Sorted Pass (sort by wx + wy = camera depth!)
        depthItems.clear()
        for ((mtx, mty) in visibleMountains) {
            depthItems.add(DepthDrawable.Mountain(mtx + mty + 1.15f, mtx, mty))
        }
        for (node in gameState.resourceNodes) {
            if (node.tileX !in minTx..maxTx || node.tileY !in minTy..maxTy) continue
            if (chunkManager.getFog(node.tileX, node.tileY) == FogState.UNEXPLORED) continue
            depthItems.add(DepthDrawable.Resource(node.tileX + node.tileY + 1.05f, node))
        }
        for (b in gameState.buildings) {
            if (b.tileX + b.sizeTiles < minTx - 2 || b.tileX > maxTx + 2 ||
                b.tileY + b.sizeTiles < minTy - 2 || b.tileY > maxTy + 2
            ) continue
            val isVisibleOrPlayer = b.faction == Faction.PLAYER ||
                chunkManager.getFog(b.centerX.toInt(), b.centerY.toInt()) != FogState.UNEXPLORED
            if (!isVisibleOrPlayer) continue
            val bias = if (b.type == BuildingType.FARM) -1.8f else 0.0f
            depthItems.add(DepthDrawable.Structure(b.tileX + b.tileY + b.sizeTiles * 1.92f + bias, b))
        }
        for (u in gameState.units) {
            if (u.activity == UnitActivity.LOADED_IN_ROC) continue
            if (u.x < minTx - 2 || u.x > maxTx + 2 || u.y < minTy - 2 || u.y > maxTy + 2) continue
            if (u.faction == Faction.ENEMY && chunkManager.getFog(u.x.toInt(), u.y.toInt()) != FogState.VISIBLE) continue
            depthItems.add(DepthDrawable.Unit(u.x + u.y + 0.15f, u))
        }
        depthItems.sortBy { it.sortKey }

        badgeBuildings.clear()
        buildingTopScreenBounds.clear()
        for (item in depthItems) {
            when (item) {
                is DepthDrawable.Mountain -> drawClassicMountainPeak3D(iso, item.tx, item.ty)
                is DepthDrawable.Resource -> {
                    val rz = groundZ(item.node.tileX + 0.5f, item.node.tileY + 0.5f)
                    val pos = iso.project(item.node.tileX + 0.5f, item.node.tileY + 0.5f, rz)
                    drawClassicResourceNode(item.node, pos, tilePx, item.node.id == selectedResourceNodeId, time, textMeasurer, iso, measureCached)
                }
                is DepthDrawable.Structure -> {
                    val b = item.building
                    val bz = groundZ(b.centerX, b.centerY)
                    val profile = if (b.faction == Faction.ENEMY) gameState.enemyProfile(b.ownerKingdomId) else null
                    drawIsoBuilding(
                        iso = iso,
                        b = b,
                        baseZ = bz,
                        selected = b.id == selectedBuildingId,
                        time = time,
                        textMeasurer = textMeasurer,
                        customTeamColor = profile?.let { Color(it.colorHex) },
                        customTeamGlow = profile?.let { Color(it.glowColorHex) }
                    )
                    if (b.type != BuildingType.FARM) {
                        val bApexZ = bz + when (b.type) {
                            BuildingType.TOWN_CENTER -> 2.35f
                            BuildingType.SETTLEMENT_CENTER -> 1.85f
                            BuildingType.TOWER -> 2.55f
                            BuildingType.BARRACKS -> 1.75f
                            BuildingType.GATE -> 1.65f
                            BuildingType.HOUSE, BuildingType.STORAGE -> 1.55f
                            BuildingType.MARKET -> 1.15f
                            BuildingType.WALL -> 1.25f
                            BuildingType.ROC_NEST -> 0.95f
                            BuildingType.FARM -> 0.35f
                        }
                        val bLeft = iso.project(b.tileX.toFloat(), b.tileY + b.sizeTiles.toFloat(), bz).x - 8f
                        val bRight = iso.project(b.tileX + b.sizeTiles.toFloat(), b.tileY.toFloat(), bz).x + 8f
                        val bApexY = iso.project(b.centerX, b.centerY, bApexZ).y
                        buildingTopScreenBounds.add(Triple(bLeft, bRight, bApexY))
                    }
                    if (b.isComplete && (b.type == BuildingType.TOWN_CENTER || b.type == BuildingType.SETTLEMENT_CENTER)) {
                        badgeBuildings.add(b)
                    }
                }
                is DepthDrawable.Unit -> {
                    val u = item.unit
                    val uz = groundZ(u.x, u.y)
                    val profile = if (u.faction == Faction.ENEMY) gameState.enemyProfile(u.ownerKingdomId) else null
                    drawClassicUnit(u, iso.project(u.x, u.y, uz), tilePx * 0.96f, u.id in selectedUnitIds, time, profile?.let { Color(it.colorHex) }, profile?.let { Color(it.glowColorHex) })
                }
            }
        }

        // Crisp floating ownership & protection badges anchored above 3D Town/Settlement apexes
        for (b in badgeBuildings) {
            val profile = if (b.faction == Faction.ENEMY) gameState.enemyProfile(b.ownerKingdomId) else null
            val k = gameState.kingdom(b.faction)
            val (badgeText, badgeColor) = if (b.type == BuildingType.SETTLEMENT_CENTER) {
                if (b.faction == Faction.ENEMY && profile != null) "${profile.nameAr} • مكشوفة" to Color(profile.glowColorHex)
                else "مستوطنة مكشوفة" to AmberReturning
            } else {
                when {
                    k.defeated -> "مهزومة" to CrimsonEnemy
                    k.peaceWarState == PeaceWarState.PEACE -> "محمية (سلام)" to EmeraldPeace
                    k.peaceWarState == PeaceWarState.WAR -> "مكشوفة! (حرب)" to CrimsonEnemy
                    else -> "عودة للحماية" to AmberReturning
                }
            }
            val bw = if (b.type == BuildingType.SETTLEMENT_CENTER && b.faction == Faction.ENEMY) 128f else if (b.type == BuildingType.SETTLEMENT_CENTER) 96f else 84f
            val apexZ = groundZ(b.centerX, b.centerY) + if (b.type == BuildingType.TOWN_CENTER) 2.55f else 1.95f
            val apex = iso.project(b.centerX, b.centerY, apexZ)
            val bx = apex.x - bw * 0.5f
            val by = apex.y - 24f
            drawRoundRect(Color(0xDD1A1510), Offset(bx, by), Size(bw, 17f), CornerRadius(8f, 8f))
            drawRoundRect(badgeColor, Offset(bx, by), Size(bw, 17f), CornerRadius(8f, 8f), style = Stroke(1.3f))
            drawText(measureCached(badgeText, TextStyle(color = badgeColor, fontSize = 9.sp, fontWeight = FontWeight.Bold)), topLeft = Offset(bx + 8f, by + 1.5f))
        }

        // Functional Rally Point Flags & dashed connectors (viewport-culled)
        for (b in gameState.buildings) {
            val rally = b.rallyPoint ?: continue
            val bVisible = b.centerX >= minTx - 4 && b.centerX <= maxTx + 4 && b.centerY >= minTy - 4 && b.centerY <= maxTy + 4
            val rVisible = rally.x >= minTx - 4 && rally.x <= maxTx + 4 && rally.y >= minTy - 4 && rally.y <= maxTy + 4
            if (!bVisible && !rVisible) continue
            if (b.faction == Faction.ENEMY && chunkManager.getFog(rally.x.toInt(), rally.y.toInt()) != FogState.VISIBLE) continue
            val profile = if (b.faction == Faction.ENEMY) gameState.enemyProfile(b.ownerKingdomId) else null
            drawRallyFlag(b, rally, ::toScreen, tilePx, b.id == selectedBuildingId, time, profile?.let { Color(it.colorHex) }, profile?.let { Color(it.glowColorHex) })
        }

        // 6. Elevated 3D ballistic projectiles
        for (p in gameState.projectiles) {
            val px = p.fromX + (p.toX - p.fromX) * p.progress
            val py = p.fromY + (p.toY - p.fromY) * p.progress
            if (px < minTx - 2 || px > maxTx + 2 || py < minTy - 2 || py > maxTy + 2) continue
            val arcZ = sin(p.progress * Math.PI.toFloat()) * (if (p.isTowerShot) 1.45f else 0.85f) + 0.35f
            val s = iso.project(px, py, arcZ)
            val projProfile = if (p.faction == Faction.ENEMY) gameState.enemyProfile(p.ownerKingdomId) else null
            val color = if (p.isTowerShot) BrightGold else if (p.faction == Faction.PLAYER) Color(0xFFB3E5FC) else projProfile?.let { Color(it.glowColorHex) } ?: Color(0xFFFFB4AB)
            drawCircle(color = color, radius = (if (p.isTowerShot) 4.6f else 3.2f) * camera.zoom, center = s)
        }

        // 6.5. Active battle markers
        for (bp in gameState.activeBattlePoints) {
            if (bp.x < minTx - 3 || bp.x > maxTx + 3 || bp.y < minTy - 3 || bp.y > maxTy + 3) continue
            val s = toScreen(bp.x, bp.y)
            val pulse = 0.5f + 0.5f * abs(sin(time * 5.2f))
            val r = (10f + 7f * pulse) * camera.zoom
            drawOval(CrimsonEnemy.copy(alpha = 0.25f + 0.2f * pulse), Offset(s.x - r * 1.4f, s.y - r * 0.7f), Size(r * 2.8f, r * 1.4f))
            drawOval(BrightGold.copy(alpha = 0.7f + 0.3f * pulse), Offset(s.x - r * 1.4f, s.y - r * 0.7f), Size(r * 2.8f, r * 1.4f), style = Stroke(1.6f))
            val cross = 5.5f * camera.zoom
            drawLine(CrimsonGlow, Offset(s.x - cross, s.y - cross), Offset(s.x + cross, s.y + cross), strokeWidth = 2f)
            drawLine(CrimsonGlow, Offset(s.x + cross, s.y - cross), Offset(s.x - cross, s.y + cross), strokeWidth = 2f)
        }

        // 7. Soft feathered gradient fog-of-war borders (no hard jagged tile edges)
        fun safeFog(tx: Int, ty: Int): FogState =
            if (tx in 0 until gameState.worldWidth && ty in 0 until gameState.worldHeight) {
                chunkManager.getFog(tx, ty)
            } else {
                FogState.UNEXPLORED
            }

        val mistRadius = tilePx * 1.48f
        val rExploredBorder = mistRadius * 0.92f
        val rExploredOuter = mistRadius * 0.95f
        val rUnexploredPuff = mistRadius * 1.15f
        val rVisibleEdge = mistRadius * 0.90f
        for (sum in minSum..maxSum) {
            val txStart = (sum - maxTy).coerceAtLeast(minTx)
            val txEnd = (sum - minTy).coerceAtMost(maxTx)
            for (tx in txStart..txEnd) {
                val ty = sum - tx
                val fog = safeFog(tx, ty)
                val t = safeTerrain(tx, ty)
                val elev = terrainElevation(t, tx, ty) + 0.02f
                when (fog) {
                    FogState.EXPLORED -> {
                        val touchesVisible =
                            safeFog(tx - 1, ty) == FogState.VISIBLE ||
                            safeFog(tx + 1, ty) == FogState.VISIBLE ||
                            safeFog(tx, ty - 1) == FogState.VISIBLE ||
                            safeFog(tx, ty + 1) == FogState.VISIBLE
                        val c = iso.project(tx + 0.5f, ty + 0.5f, elev)
                        if (touchesVisible) {
                            withTransform({
                                translate(c.x, c.y)
                                scale(rExploredBorder, rExploredBorder, Offset.Zero)
                            }) {
                                drawCircle(brush = fogExploredBorderBrush, radius = 1f, center = Offset.Zero)
                            }
                        } else {
                            drawIsoQuad(iso, tx.toFloat(), ty.toFloat(), tx + 1f, ty + 1f, elev, FogExploredOverlay.copy(alpha = 0.86f), expandPx = 1.6f)
                        }
                        if (safeFog(tx - 1, ty) == FogState.UNEXPLORED ||
                            safeFog(tx + 1, ty) == FogState.UNEXPLORED ||
                            safeFog(tx, ty - 1) == FogState.UNEXPLORED ||
                            safeFog(tx, ty + 1) == FogState.UNEXPLORED
                        ) {
                            withTransform({
                                translate(c.x, c.y)
                                scale(rExploredOuter, rExploredOuter, Offset.Zero)
                            }) {
                                drawCircle(brush = fogExploredOuterBrush, radius = 1f, center = Offset.Zero)
                            }
                        }
                    }
                    FogState.UNEXPLORED -> {
                        val touchesExplored =
                            safeFog(tx - 1, ty) != FogState.UNEXPLORED ||
                            safeFog(tx + 1, ty) != FogState.UNEXPLORED ||
                            safeFog(tx, ty - 1) != FogState.UNEXPLORED ||
                            safeFog(tx, ty + 1) != FogState.UNEXPLORED
                        if (touchesExplored) {
                            val c = iso.project(tx + 0.5f, ty + 0.5f, 0.06f)
                            withTransform({
                                translate(c.x, c.y)
                                scale(rUnexploredPuff, rUnexploredPuff, Offset.Zero)
                            }) {
                                drawCircle(brush = fogUnexploredPuffBrush, radius = 1f, center = Offset.Zero)
                            }
                        }
                    }
                    FogState.VISIBLE -> {
                        val touchesUnexplored =
                            safeFog(tx - 1, ty) == FogState.UNEXPLORED ||
                            safeFog(tx + 1, ty) == FogState.UNEXPLORED ||
                            safeFog(tx, ty - 1) == FogState.UNEXPLORED ||
                            safeFog(tx, ty + 1) == FogState.UNEXPLORED
                        if (touchesUnexplored) {
                            val c = iso.project(tx + 0.5f, ty + 0.5f, elev)
                            withTransform({
                                translate(c.x, c.y)
                                scale(rVisibleEdge, rVisibleEdge, Offset.Zero)
                            }) {
                                drawCircle(brush = fogVisibleEdgeBrush, radius = 1f, center = Offset.Zero)
                            }
                        }
                    }
                }
            }
        }

        // 8. Visual FX (smaller, crisp, non-overlapping TEXT_POP positioned cleanly above buildings)
        if (gameState.settings.showParticles) {
            placedPopBoxes.clear()
            for (fx in gameState.effects) {
                if (fx.x < minTx - 2 || fx.x > maxTx + 2 || fx.y < minTy - 2 || fx.y > maxTy + 2) continue
                val ratio = (fx.life / fx.maxLife).coerceIn(0f, 1f)
                val s = iso.project(fx.x, fx.y, groundZ(fx.x, fx.y) + 0.25f)
                when (fx.kind) {
                    FxKind.HIT -> drawCircle(Color.White.copy(alpha = ratio), radius = tilePx * 0.25f * (1.2f - ratio), center = s)
                    FxKind.EXPLOSION -> {
                        drawCircle(Color(0xFFFF7043).copy(alpha = ratio * 0.85f), radius = tilePx * 0.9f * (1.1f - ratio * 0.5f), center = s)
                        drawCircle(BrightGold.copy(alpha = ratio), radius = tilePx * 0.45f * ratio, center = s)
                    }
                    FxKind.DROP_RING -> drawOval(SkyRocGlow.copy(alpha = ratio), Offset(s.x - tilePx * (0.8f + (1f - ratio) * 2.4f), s.y - tilePx * (0.4f + (1f - ratio) * 1.2f)), Size(tilePx * (1.6f + (1f - ratio) * 4.8f), tilePx * (0.8f + (1f - ratio) * 2.4f)), style = Stroke(3.2f * camera.zoom))
                    FxKind.GATHER_SPARK -> drawCircle(RoyalGold.copy(alpha = ratio), radius = tilePx * 0.16f, center = s)
                    FxKind.BUILD_DUST -> drawCircle(Color(0xFFD7C8A9).copy(alpha = ratio * 0.7f), radius = tilePx * (0.7f + (1f - ratio) * 0.7f), center = s)
                    FxKind.TEXT_POP -> {
                        val popStyle = TextStyle(
                            color = BrightGold.copy(alpha = ratio),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            shadow = popShadow
                        )
                        val measured = textMeasurer.measure(fx.label, popStyle)
                        val tw = measured.size.width.toFloat()
                        val th = measured.size.height.toFloat()
                        var px = s.x - tw * 0.5f
                        var py = s.y - (1f - ratio) * tilePx * 0.75f - th * 0.5f

                        // Push cleanly above any building whose roof overlaps this floating label
                        for ((bLeft, bRight, bApexY) in buildingTopScreenBounds) {
                            if (px + tw > bLeft && px < bRight && py + th > bApexY - 6f && py < bApexY + tilePx * 2.2f) {
                                py = minOf(py, bApexY - th - 10f - (1f - ratio) * 8f)
                            }
                        }
                        // Stagger vertically so simultaneous popups never collide with each other
                        var tries = 0
                        while (tries < 6 && placedPopBoxes.any { (pos, sz) ->
                                px < pos.x + sz.width + 4f && px + tw + 4f > pos.x &&
                                py < pos.y + sz.height + 2f && py + th + 2f > pos.y
                            }
                        ) {
                            py -= (th + 3f)
                            tries++
                        }
                        placedPopBoxes.add(Offset(px, py) to Size(tw, th))
                        drawText(measured, topLeft = Offset(px, py))
                    }
                }
            }
        }

        // 9. Faint isometric placement grid + diamond preview shown ONLY while placing a building
        if (commandMode == CommandMode.PLACE_BUILDING && pendingBuildingType != null) {
            val sz = (GameConfig.BUILDING_DEFS[pendingBuildingType]?.sizeTiles ?: 2).toFloat()
            val half = sz * 0.5f
            val bx = floor(camera.centerX - half)
            val by = floor(camera.centerY - half)
            val gridRadius = 6
            val gxMin = (bx.toInt() - gridRadius).coerceAtLeast(0)
            val gxMax = (bx.toInt() + sz.toInt() + gridRadius).coerceAtMost(gameState.worldWidth)
            val gyMin = (by.toInt() - gridRadius).coerceAtLeast(0)
            val gyMax = (by.toInt() + sz.toInt() + gridRadius).coerceAtMost(gameState.worldHeight)
            val gridLineCol = Color(0x38FFF8DC)
            for (gx in gxMin..gxMax) {
                drawLine(
                    color = gridLineCol,
                    start = iso.project(gx.toFloat(), gyMin.toFloat(), 0.08f),
                    end = iso.project(gx.toFloat(), gyMax.toFloat(), 0.08f),
                    strokeWidth = 0.9f
                )
            }
            for (gy in gyMin..gyMax) {
                drawLine(
                    color = gridLineCol,
                    start = iso.project(gxMin.toFloat(), gy.toFloat(), 0.08f),
                    end = iso.project(gxMax.toFloat(), gy.toFloat(), 0.08f),
                    strokeWidth = 0.9f
                )
            }
            drawIsoQuad(iso, bx, by, bx + sz, by + sz, 0.12f, EmeraldPeace.copy(alpha = 0.25f), EmeraldPeace, 3.0f)
        }
        if (commandMode == CommandMode.PLANT_TREE) {
            val c = iso.project(camera.centerX, camera.centerY, groundZ(camera.centerX, camera.centerY) + 0.08f)
            drawOval(EmeraldPeace.copy(alpha = 0.22f), Offset(c.x - tilePx * 0.7f, c.y - tilePx * 0.35f), Size(tilePx * 1.4f, tilePx * 0.7f))
            drawOval(EmeraldPeace, Offset(c.x - tilePx * 0.7f, c.y - tilePx * 0.35f), Size(tilePx * 1.4f, tilePx * 0.7f), style = Stroke(2.6f, pathEffect = dashPlant))
        }

        // 10. Roc deployment rings & flight path
        gameState.playerRoc.activeDeployment?.let { dep ->
            val dp = iso.project(dep.dropX, dep.dropY, groundZ(dep.dropX, dep.dropY) + 0.08f)
            val r = tilePx * (1.5f + sin(time * 5f) * 0.16f)
            drawOval(SkyRocGlow.copy(alpha = 0.78f), Offset(dp.x - r, dp.y - r * 0.5f), Size(r * 2f, r), style = Stroke(3f, pathEffect = dashSettle))
        }
        gameState.playerRoc.targetX?.let { tx ->
            val ty = gameState.playerRoc.targetY ?: return@let
            drawLine(SkyRocGlow.copy(alpha = 0.45f), iso.project(gameState.playerRoc.x, gameState.playerRoc.y, 1.8f), iso.project(tx, ty, 1.8f), strokeWidth = 2.4f, pathEffect = dashRoc)
        }

        // 11. Mythical Rocs soaring high above the 3D isometric battlefield
        if (chunkManager.getFog(gameState.enemyRoc.x.toInt(), gameState.enemyRoc.y.toInt()) != FogState.UNEXPLORED ||
            gameState.enemyRoc.activeDeployment != null
        ) {
            drawMythicalRoc(gameState.enemyRoc, iso.project(gameState.enemyRoc.x, gameState.enemyRoc.y, 2.2f), tilePx, false, textMeasurer, time, measureCached)
        }
        drawMythicalRoc(gameState.playerRoc, iso.project(gameState.playerRoc.x, gameState.playerRoc.y, 2.2f), tilePx, selectedRoc, textMeasurer, time, measureCached)

        // 12. Subtle golden-hour directional sunlight & atmospheric perspective vignette (cached)
        drawRect(brush = brushCache.sunlightBrush)
        drawRect(brush = brushCache.vignetteBrush)
    }
}

private class CanvasSizeHolder(var value: Size = Size.Zero)

private class ScreenBrushCache {
    private var cachedSize: Size = Size.Unspecified
    var backgroundBrush: Brush = Brush.verticalGradient(listOf(Color(0xFF141D2E), Color(0xFF0E1420), Color(0xFF0A0D16)))
    var sunlightBrush: Brush = Brush.radialGradient(listOf(Color(0x1EFFE6A8), Color(0x00FFE6A8)), Offset.Zero, 100f)
    var vignetteBrush: Brush = Brush.linearGradient(listOf(Color.Transparent, Color(0x220A0F20)), Offset.Zero, Offset(100f, 100f))

    fun ensure(size: Size) {
        if (size == cachedSize || size.width <= 0f || size.height <= 0f) return
        cachedSize = size
        backgroundBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFF141D2E), Color(0xFF0E1420), Color(0xFF0A0D16)),
            startY = 0f,
            endY = size.height
        )
        sunlightBrush = Brush.radialGradient(
            colors = listOf(Color(0x1EFFE6A8), Color(0x00FFE6A8)),
            center = Offset(size.width * 0.12f, size.height * 0.06f),
            radius = maxOf(size.width, size.height) * 0.76f
        )
        vignetteBrush = Brush.linearGradient(
            colors = listOf(Color.Transparent, Color(0x220A0F20)),
            start = Offset.Zero,
            end = Offset(size.width, size.height)
        )
    }
}

private sealed class DepthDrawable(val sortKey: Float) {
    class Mountain(sortKey: Float, val tx: Int, val ty: Int) : DepthDrawable(sortKey)
    class Resource(sortKey: Float, val node: ResourceNode) : DepthDrawable(sortKey)
    class Structure(sortKey: Float, val building: Building) : DepthDrawable(sortKey)
    class Unit(sortKey: Float, val unit: UnitEntity) : DepthDrawable(sortKey)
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

    drawLine(kingdomGlow.copy(alpha = if (selected) 0.92f else 0.34f), bPos, flagPos, strokeWidth = if (selected) 3.0f else 1.8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), phase = -time * 24f))
    val pulse = if (selected) 1f + sin(time * 5f) * 0.14f else 1f
    val rx = tilePx * (if (selected) 0.48f else 0.34f) * pulse
    drawOval(ringColor.copy(alpha = if (selected) 0.25f else 0.12f), Offset(flagPos.x - rx, flagPos.y - rx * 0.5f), Size(rx * 2f, rx))
    drawOval(ringColor.copy(alpha = if (selected) 0.95f else 0.65f), Offset(flagPos.x - rx, flagPos.y - rx * 0.5f), Size(rx * 2f, rx), style = Stroke(if (selected) 2.6f else 1.6f))

    val poleHeight = tilePx * (if (selected) 0.95f else 0.78f)
    val poleTop = Offset(flagPos.x, flagPos.y - poleHeight)
    drawLine(Color(0xFFD9B86C), flagPos, poleTop, strokeWidth = if (selected) 3.2f else 2.4f)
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
    time: Float = 0f,
    measureCached: ((String, TextStyle) -> TextLayoutResult)? = null
) {
    val span = tilePx * (2.68f + (roc.capacityLevel - 1) * 0.16f)
    val wingBeat = sin(roc.wingPhase)
    val flap = wingBeat * span * 0.18f
    val altitudeLift = (0.5f + 0.5f * wingBeat) * tilePx * 0.22f
    val shadowOffset = Offset(pos.x + tilePx * 1.35f, pos.y + tilePx * 2.25f)
    val visionPx = RocManager.visionRadius(roc) * tilePx
    val isPlayer = roc.faction == Faction.PLAYER

    if (isPlayer) {
        drawOval(
            color = if (roc.autoExplore) EmeraldPeace.copy(alpha = 0.32f) else SkyRocGlow.copy(alpha = 0.22f),
            topLeft = Offset(pos.x - visionPx, pos.y + tilePx * 1.4f - visionPx * 0.5f),
            size = Size(visionPx * 2f, visionPx),
            style = Stroke(width = if (roc.autoExplore) 2.8f else 2.0f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), phase = if (roc.autoExplore) -time * 28f else 0f))
        )
    }

    val eaglePath = Path().apply {
        moveTo(0f, -span * 0.44f)
        lineTo(span * 0.08f, -span * 0.28f)
        lineTo(span * 0.16f, -span * 0.18f)
        quadraticTo(span * 0.54f, -span * 0.50f + flap, span * 1.12f, -span * 0.28f + flap * 1.25f)
        lineTo(span * 0.90f, -span * 0.06f + flap * 0.92f)
        lineTo(span * 1.02f, span * 0.04f + flap * 0.82f)
        lineTo(span * 0.72f, span * 0.12f + flap * 0.6f)
        lineTo(span * 0.82f, span * 0.22f + flap * 0.5f)
        lineTo(span * 0.42f, span * 0.20f + flap * 0.2f)
        lineTo(span * 0.16f, span * 0.18f)
        lineTo(span * 0.26f, span * 0.48f)
        lineTo(0f, span * 0.56f)
        lineTo(-span * 0.26f, span * 0.48f)
        lineTo(-span * 0.16f, span * 0.18f)
        lineTo(-span * 0.42f, span * 0.20f + flap * 0.2f)
        lineTo(-span * 0.82f, span * 0.22f + flap * 0.5f)
        lineTo(-span * 0.72f, span * 0.12f + flap * 0.6f)
        lineTo(-span * 1.02f, span * 0.04f + flap * 0.82f)
        lineTo(-span * 0.90f, -span * 0.06f + flap * 0.92f)
        lineTo(-span * 1.12f, -span * 0.28f + flap * 1.25f)
        quadraticTo(-span * 0.54f, -span * 0.50f + flap, -span * 0.16f, -span * 0.18f)
        lineTo(-span * 0.08f, -span * 0.28f)
        close()
    }

    val shadowScale = (0.80f - 0.10f * wingBeat)
    withTransform({
        translate(shadowOffset.x, shadowOffset.y)
        scale(shadowScale, shadowScale * 0.62f, Offset.Zero)
    }) {
        drawPath(eaglePath, color = Color(0x36080B14))
    }

    val coreColor = if (isPlayer) Color(0xFFFFF8D6) else Color(0xFFFFC1BA)
    val midFeather = if (isPlayer) Color(0xFFE9B949) else Color(0xFFD94136)
    val deepFeather = if (isPlayer) Color(0xFF8E5B10) else Color(0xFF5E140E)
    val outlineCol = if (isPlayer) Color(0xFF3E2604) else Color(0xFF330A07)

    withTransform({ translate(pos.x, pos.y - altitudeLift) }) {
        withTransform({ translate(2.5f, 4.5f) }) {
            drawPath(eaglePath, color = deepFeather.copy(alpha = 0.88f))
        }
        drawPath(
            path = eaglePath,
            brush = Brush.radialGradient(colors = listOf(coreColor, midFeather, deepFeather), center = Offset(-span * 0.14f, -span * 0.14f), radius = span * 1.2f)
        )
        drawPath(eaglePath, color = outlineCol, style = Stroke(width = 2.0f))

        val coverts = Path().apply {
            moveTo(0f, -span * 0.22f)
            quadraticTo(span * 0.42f, -span * 0.34f + flap * 0.7f, span * 0.80f, -span * 0.16f + flap * 0.9f)
            lineTo(span * 0.38f, span * 0.04f + flap * 0.3f)
            lineTo(0f, span * 0.12f)
            lineTo(-span * 0.38f, span * 0.04f + flap * 0.3f)
            lineTo(-span * 0.80f, -span * 0.16f + flap * 0.9f)
            quadraticTo(-span * 0.42f, -span * 0.34f + flap * 0.7f, 0f, -span * 0.22f)
            close()
        }
        drawPath(coverts, brush = Brush.linearGradient(listOf(coreColor.copy(alpha = 0.75f), midFeather.copy(alpha = 0.40f)), Offset(-span * 0.5f, -span * 0.3f), Offset(span * 0.5f, span * 0.1f)))
        drawLine(Color(0xFFFFFBE6).copy(alpha = 0.88f), Offset(0f, -span * 0.20f), Offset(span * 0.76f, -span * 0.20f + flap * 0.95f), strokeWidth = 2.6f)
        drawLine(Color(0xFFFFFBE6).copy(alpha = 0.94f), Offset(0f, -span * 0.20f), Offset(-span * 0.76f, -span * 0.20f + flap * 0.95f), strokeWidth = 2.8f)
        drawCircle(Brush.radialGradient(listOf(Color.White, coreColor, midFeather), Offset(-span * 0.03f, -span * 0.26f), span * 0.14f), radius = span * 0.10f, center = Offset(0f, -span * 0.24f))
        if (selected) {
            drawCircle(SkyRocGlow, radius = span * 0.74f, center = Offset.Zero, style = Stroke(width = 3.2f))
        }
    }

    if (roc.loadedUnitIds.isNotEmpty() || selected) {
        val cap = RocManager.carryingCapacity(roc)
        val badge = "${roc.loadedUnitIds.size}/$cap"
        val bx = pos.x + span * 0.42f
        val by = pos.y - altitudeLift - span * 0.48f
        drawRoundRect(Color(0xEE141820), Offset(bx, by), Size(54f, 20f), CornerRadius(10f, 10f))
        drawRoundRect(if (isPlayer) RoyalGold else CrimsonGlow, Offset(bx, by), Size(54f, 20f), CornerRadius(10f, 10f), style = Stroke(width = 1.4f))
        val badgeStyle = TextStyle(color = BrightGold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        val layout = measureCached?.invoke(badge, badgeStyle)
        if (layout != null) {
            drawText(layout, topLeft = Offset(bx + 9f, by + 2f))
        } else {
            drawText(textMeasurer, badge, Offset(bx + 9f, by + 2f), style = badgeStyle)
        }
    }
}
