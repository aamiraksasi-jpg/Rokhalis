package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Park
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncDisabled
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.game.config.GameConfig
import com.example.game.data.SaveSlotEntity
import com.example.game.engine.ChunkManager
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.CommandMode
import com.example.game.model.CropStage
import com.example.game.model.Faction
import com.example.game.model.FogState
import com.example.game.model.GameState
import com.example.game.model.GraphicsSettings
import com.example.game.model.HistoricalAge
import com.example.game.model.PeaceWarState
import com.example.game.model.RallyPointTargetType
import com.example.game.model.ResearchCategory
import com.example.game.model.ResearchType
import com.example.game.model.ResourceAmounts
import com.example.game.model.ResourceNode
import com.example.game.model.ResourceType
import com.example.game.model.TerrainType
import com.example.game.model.UnitType
import com.example.ui.CameraState
import com.example.ui.components.renderers.BuildingPortrait
import com.example.ui.components.renderers.ResourceSitePortrait
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeBevel
import com.example.ui.theme.BronzeEdge
import com.example.ui.theme.CarvedStoneDark
import com.example.ui.theme.CarvedStoneEdge
import com.example.ui.theme.CarvedStoneMid
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.FogUnexplored
import com.example.ui.theme.ForestBase
import com.example.ui.theme.GrassBase
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.LapisPlayer
import com.example.ui.theme.MountainBase
import com.example.ui.theme.MutedSand
import com.example.ui.theme.ObsidianPanel
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SkyRocGlow
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.WalnutWoodDark
import com.example.ui.theme.WalnutWoodMid
import com.example.ui.theme.WaterDeep
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TopResourceHud(
    gameState: GameState,
    popUsed: Int,
    idleWorkersCount: Int,
    storageCap: Int,
    outsideMilitaryCount: Int,
    peaceCooldownSec: Int = 0,
    simSpeed: Float,
    isPaused: Boolean,
    onIdleWorkersClick: () -> Unit,
    autoWorkEnabled: Boolean = true,
    onToggleAutoWork: () -> Unit = {},
    onDeclareWar: () -> Unit,
    onRequestPeace: () -> Unit,
    onToggleSpeed: () -> Unit,
    onToggleSound: () -> Unit = {},
    onPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val res = gameState.playerKingdom.resources
    val peaceState = gameState.playerKingdom.peaceWarState
    val statusColor = when (peaceState) {
        PeaceWarState.PEACE -> EmeraldPeace
        PeaceWarState.WAR -> CrimsonEnemy
        PeaceWarState.RETURNING_TO_PEACE -> AmberReturning
    }
    val hudShadow = androidx.compose.ui.graphics.Shadow(
        color = Color(0xE6000000),
        offset = androidx.compose.ui.geometry.Offset(1.2f, 1.8f),
        blurRadius = 4.5f
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Floating icon + number ONLY for all 7 resources (no box, no border, soft shadow)
        Row(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            ResourceBadge("🌾", "${res.food}", BrightGold, hudShadow)
            ResourceBadge("🪵", "${res.wood}", Color(0xFFE0B47A), hudShadow)
            ResourceBadge("🪨", "${res.stone}", Color(0xFFE0E7EA), hudShadow)
            ResourceBadge("⚔", "${res.iron}", Color(0xFFCFD8DC), hudShadow)
            ResourceBadge("🟠", "${res.copper}", Color(0xFFF5B278), hudShadow)
            ResourceBadge("⬛", "${res.coal}", Color(0xFFE0E0E0), hudShadow)
            ResourceBadge("🪙", "${res.gold}", RoyalGold, hudShadow)
        }

        // Population icon + number (floating, shadowed)
        Row(
            modifier = Modifier.padding(horizontal = 2.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            ShadowedHudIcon(Icons.Default.Group, "السكان", LapisGlow, 17.dp)
            Text(
                "$popUsed/${gameState.playerKingdom.populationCap}",
                style = MaterialTheme.typography.labelMedium.copy(shadow = hudShadow),
                color = ParchmentText,
                fontWeight = FontWeight.Bold
            )
        }

        // Idle workers icon + number (floating clickable, no box/border)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClick = onIdleWorkersClick)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag("idle_workers_btn"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                ShadowedHudIcon(
                    Icons.Default.PersonSearch,
                    "العمال غير النشطين",
                    if (idleWorkersCount > 0) BrightGold else Color(0xFFD6CCB8),
                    18.dp
                )
                Text(
                    "$idleWorkersCount",
                    style = MaterialTheme.typography.labelMedium.copy(shadow = hudShadow),
                    color = if (idleWorkersCount > 0) BrightGold else Color(0xFFD6CCB8),
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Auto-work toggle icon (floating, no box/border)
        IconButton(
            onClick = onToggleAutoWork,
            modifier = Modifier.testTag("auto_work_toggle_btn")
        ) {
            ShadowedHudIcon(
                if (autoWorkEnabled) Icons.Default.Sync else Icons.Default.SyncDisabled,
                if (autoWorkEnabled) "إيقاف العمل التلقائي" else "تفعيل العمل التلقائي",
                if (autoWorkEnabled) EmeraldPeace else Color(0xFFD6CCB8),
                19.dp
            )
        }

        // Peace / War status icon only (no circular background or border)
        IconButton(
            onClick = {
                when (peaceState) {
                    PeaceWarState.PEACE -> onDeclareWar()
                    PeaceWarState.WAR, PeaceWarState.RETURNING_TO_PEACE -> onRequestPeace()
                }
            },
            modifier = Modifier.testTag("peace_war_toggle_btn")
        ) {
            ShadowedHudIcon(
                if (peaceState == PeaceWarState.WAR) Icons.Default.Warning else Icons.Default.Security,
                peaceState.labelAr,
                statusColor,
                20.dp
            )
        }

        // Speed icon + multiplier (floating clickable, no box/border)
        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClick = onToggleSpeed)
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .testTag("speed_toggle_btn"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ShadowedHudIcon(Icons.Default.FastForward, "سرعة", BrightGold, 16.dp)
                Text(
                    "${simSpeed.toInt()}x",
                    style = MaterialTheme.typography.labelSmall.copy(shadow = hudShadow),
                    color = BrightGold,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        IconButton(onClick = onToggleSound, modifier = Modifier.testTag("sound_toggle_btn")) {
            ShadowedHudIcon(
                if (gameState.settings.soundEnabled) Icons.Default.VolumeUp else Icons.Default.VolumeOff,
                "صوت",
                if (gameState.settings.soundEnabled) BrightGold else Color(0xFFD6CCB8),
                20.dp
            )
        }

        IconButton(onClick = onPause, modifier = Modifier.testTag("pause_button")) {
            ShadowedHudIcon(
                if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                "إيقاف مؤقت",
                ParchmentText,
                20.dp
            )
        }
    }
}

@Composable
private fun ShadowedHudIcon(
    imageVector: ImageVector,
    contentDescription: String,
    tint: Color,
    iconSize: androidx.compose.ui.unit.Dp
) {
    Box(contentAlignment = Alignment.Center) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = Color(0xCC000000),
            modifier = Modifier
                .size(iconSize)
                .offset(x = 1.dp, y = 1.5.dp)
        )
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
private fun ResourceBadge(
    icon: String,
    value: String,
    color: Color,
    shadow: androidx.compose.ui.graphics.Shadow
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(icon, style = MaterialTheme.typography.labelSmall.copy(shadow = shadow))
        Text(
            value,
            style = MaterialTheme.typography.labelMedium.copy(shadow = shadow),
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
fun MinimapPanel(
    gameState: GameState,
    chunkManager: ChunkManager,
    camera: CameraState,
    onJump: (Float, Float) -> Unit,
    onClose: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xB80E1210),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.2.dp, Color(0x66D9C6A0)),
        modifier = modifier
            .size(width = 164.dp, height = 128.dp)
            .testTag("minimap_panel")
    ) {
        Box {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(128.dp)
                .pointerInput(gameState.worldWidth, gameState.worldHeight) {
                    detectTapGestures { pos ->
                        val wx = (pos.x / size.width) * gameState.worldWidth
                        val wy = (pos.y / size.height) * gameState.worldHeight
                        onJump(wx, wy)
                    }
                }
        ) {
            drawRect(FogUnexplored)
            val sx = size.width / gameState.worldWidth
            val sy = size.height / gameState.worldHeight

            // Sample terrain dynamically (step 4 on 192x144) and peek fog without allocating distant chunks
            val step = (gameState.worldWidth / 48).coerceAtLeast(2)
            for (ty in 0 until gameState.worldHeight step step) {
                for (tx in 0 until gameState.worldWidth step step) {
                    if (chunkManager.peekFog(tx, ty) == FogState.UNEXPLORED) continue
                    val col = when (chunkManager.getTerrain(tx, ty)) {
                        TerrainType.RIVER, TerrainType.LAKE -> WaterDeep
                        TerrainType.FOREST -> ForestBase
                        TerrainType.MOUNTAIN -> MountainBase
                        else -> GrassBase
                    }
                    drawRect(col, Offset(tx * sx, ty * sy), Size(sx * (step + 0.3f), sy * (step + 0.3f)))
                }
            }

            // Neutral open expansion zones on minimap
            gameState.expansionZones.forEach { z ->
                val occupied = gameState.allSettlements().any { it.containsPoint(z.centerX, z.centerY) }
                if (!occupied) {
                    val col = when (z.zoneType) {
                        com.example.game.model.ResourceZoneType.GOLD_RICH -> BrightGold
                        com.example.game.model.ResourceZoneType.FOREST_RICH -> EmeraldPeace
                        com.example.game.model.ResourceZoneType.STONE_RICH -> Color(0xFFCFD8DC)
                        com.example.game.model.ResourceZoneType.FERTILE_FARM -> Color(0xFFDCE775)
                        com.example.game.model.ResourceZoneType.STANDARD -> Color(0xFFBDB39A)
                    }
                    val r = (z.radius * sx * 0.45f).coerceAtLeast(2.2f)
                    drawRect(
                        col.copy(alpha = 0.50f),
                        topLeft = Offset(z.centerX * sx - r, z.centerY * sy - r),
                        size = Size(r * 2f, r * 2f),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f)
                    )
                }
            }

            // Player main kingdom & square-bordered settlements
            drawCircle(
                LapisPlayer.copy(alpha = 0.35f),
                radius = gameState.playerKingdom.territory.radius * sx,
                center = Offset(gameState.playerKingdom.territory.centerX * sx, gameState.playerKingdom.territory.centerY * sy)
            )
            gameState.playerKingdom.settlements.forEach { s ->
                s.allTerritories().forEach { t ->
                    if (t.isSquare) {
                        drawRect(
                            LapisPlayer.copy(alpha = 0.38f),
                            topLeft = Offset((t.centerX - t.radius) * sx, (t.centerY - t.radius) * sy),
                            size = Size(t.radius * 2f * sx, t.radius * 2f * sy)
                        )
                        drawRect(
                            LapisGlow.copy(alpha = 0.85f),
                            topLeft = Offset((t.centerX - t.radius) * sx, (t.centerY - t.radius) * sy),
                            size = Size(t.radius * 2f * sx, t.radius * 2f * sy),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f)
                        )
                    } else {
                        drawCircle(LapisPlayer.copy(alpha = 0.35f), radius = t.radius * sx, center = Offset(t.centerX * sx, t.centerY * sy))
                    }
                }
            }

            // Enemy main kingdom & distinctly colored square-bordered settlements
            drawCircle(
                CrimsonEnemy.copy(alpha = 0.35f),
                radius = gameState.enemyKingdom.territory.radius * sx,
                center = Offset(gameState.enemyKingdom.territory.centerX * sx, gameState.enemyKingdom.territory.centerY * sy)
            )
            gameState.enemyKingdom.settlements.forEach { s ->
                val profile = gameState.enemyProfile(s.ownerKingdomId)
                val kCol = profile?.let { Color(it.colorHex) } ?: CrimsonEnemy
                val kGlow = profile?.let { Color(it.glowColorHex) } ?: CrimsonGlow
                s.allTerritories().forEach { t ->
                    if (t.isSquare) {
                        drawRect(
                            kCol.copy(alpha = 0.42f),
                            topLeft = Offset((t.centerX - t.radius) * sx, (t.centerY - t.radius) * sy),
                            size = Size(t.radius * 2f * sx, t.radius * 2f * sy)
                        )
                        drawRect(
                            kGlow.copy(alpha = 0.9f),
                            topLeft = Offset((t.centerX - t.radius) * sx, (t.centerY - t.radius) * sy),
                            size = Size(t.radius * 2f * sx, t.radius * 2f * sy),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f)
                        )
                    } else {
                        drawCircle(kCol.copy(alpha = 0.38f), radius = t.radius * sx, center = Offset(t.centerX * sx, t.centerY * sy))
                    }
                }
            }

            // Buildings colored by owning kingdom
            gameState.buildings.forEach { b ->
                if (b.faction == Faction.PLAYER || chunkManager.getFog(b.centerX.toInt(), b.centerY.toInt()) != FogState.UNEXPLORED) {
                    val col = if (b.faction == Faction.PLAYER) {
                        LapisGlow
                    } else {
                        gameState.enemyProfile(b.ownerKingdomId)?.let { Color(it.colorHex) } ?: CrimsonEnemy
                    }
                    drawRect(
                        col,
                        Offset(b.tileX * sx, b.tileY * sy),
                        Size((b.sizeTiles * sx).coerceAtLeast(3f), (b.sizeTiles * sy).coerceAtLeast(3f))
                    )
                }
            }

            // Friendly & visible hostile military army markers on minimap
            gameState.units.forEach { u ->
                if (!u.type.isMilitary || u.hp <= 0f || u.activity == com.example.game.model.UnitActivity.LOADED_IN_ROC) return@forEach
                if (u.faction == Faction.ENEMY && chunkManager.getFog(u.x.toInt(), u.y.toInt()) != FogState.VISIBLE) return@forEach
                val uCol = if (u.faction == Faction.PLAYER) LapisGlow else {
                    gameState.enemyProfile(u.ownerKingdomId)?.let { Color(it.glowColorHex) } ?: CrimsonGlow
                }
                drawCircle(uCol, radius = 2.0f, center = Offset(u.x * sx, u.y * sy))
            }

            // Threatened settlements & active battle indicators on minimap
            gameState.playerKingdom.settlements.forEach { s ->
                if (s.id in gameState.threatenedSettlementIds) {
                    drawCircle(
                        CrimsonEnemy,
                        radius = 5.2f,
                        center = Offset(s.baseTerritory.centerX * sx, s.baseTerritory.centerY * sy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f)
                    )
                }
            }
            gameState.activeBattlePoints.forEach { bp ->
                drawCircle(BrightGold, radius = 3.2f, center = Offset(bp.x * sx, bp.y * sy))
            }

            // Unique Rocs on minimap
            drawCircle(SkyRocGlow, radius = 4f, center = Offset(gameState.playerRoc.x * sx, gameState.playerRoc.y * sy))
            if (chunkManager.getFog(gameState.enemyRoc.x.toInt(), gameState.enemyRoc.y.toInt()) != FogState.UNEXPLORED) {
                drawCircle(Color(0xFFFF8A80), radius = 3.5f, center = Offset(gameState.enemyRoc.x * sx, gameState.enemyRoc.y * sy))
            }

            // Camera viewport rectangle
            val viewW = 24f / camera.zoom * sx
            val viewH = 14f / camera.zoom * sy
            drawRect(
                color = BrightGold,
                topLeft = Offset(camera.centerX * sx - viewW * 0.5f, camera.centerY * sy - viewH * 0.5f),
                size = Size(viewW, viewH),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f)
            )
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.TopEnd).testTag("minimap_close_btn")
        ) {
            Icon(Icons.Default.Close, contentDescription = "إغلاق الخريطة", tint = ParchmentText, modifier = Modifier.size(16.dp))
        }
        }
    }
}

@Composable
fun IdleWorkersButton(
    idleCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = idleCount > 0
    val accent = if (active) BrightGold else MutedSand
    Surface(
        onClick = onClick,
        color = if (active) ObsidianPanel else ObsidianPanel.copy(alpha = 0.85f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, if (active) BrightGold else BronzeEdge.copy(alpha = 0.55f)),
        modifier = modifier
            .height(48.dp)
            .testTag("idle_workers_btn")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.PersonSearch, contentDescription = "العمال غير النشطين", tint = accent, modifier = Modifier.size(18.dp))
            Text(
                "العمال غير النشطين",
                style = MaterialTheme.typography.labelLarge,
                color = if (active) ParchmentText else MutedSand,
                fontWeight = FontWeight.Bold
            )
            Surface(
                color = if (active) RoyalGold else SlateSurface,
                shape = CircleShape
            ) {
                Text(
                    "$idleCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) ObsidianSolid else MutedSand,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun BottomCommandBar(
    onOpenBuild: () -> Unit,
    onPlantTree: () -> Unit = {},
    onOpenSettlements: () -> Unit = {},
    onToggleMinimap: () -> Unit = {},
    onOpenWarOverview: () -> Unit = {},
    activeAlertsCount: Int = 0,
    onOpenResearch: () -> Unit,
    onOpenRoc: () -> Unit,
    onSelectAllMilitary: () -> Unit,
    onSelectAllWorkers: () -> Unit,
    onFocusRoc: () -> Unit,
    onOpenMenu: () -> Unit,
    onInteraction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0x88101412),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, Color(0x55D9C6A0)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CmdIconBtn("بناء", Icons.Default.Build, RoyalGold, "cmd_build_btn") { onInteraction(); onOpenBuild() }
            CmdIconBtn("غرس شجر", Icons.Default.Park, EmeraldPeace, "cmd_plant_tree_btn") { onInteraction(); onPlantTree() }
            CmdIconBtn("المستوطنات", Icons.Default.Flag, BrightGold, "cmd_settlements_btn") { onInteraction(); onOpenSettlements() }
            CmdIconBtn("الخريطة", Icons.Default.Map, BrightGold, "cmd_minimap_btn") { onInteraction(); onToggleMinimap() }
            CmdIconBtn(
                "الحرب",
                Icons.Default.Warning,
                if (activeAlertsCount > 0) CrimsonGlow else BrightGold,
                "cmd_war_overview_btn"
            ) { onInteraction(); onOpenWarOverview() }
            CmdIconBtn("أبحاث", Icons.Default.Science, LapisGlow, "cmd_research_btn") { onInteraction(); onOpenResearch() }
            CmdIconBtn("الرخ", Icons.Default.FlightTakeoff, SkyRocGlow, "cmd_roc_btn") {
                onInteraction()
                onFocusRoc()
                onOpenRoc()
            }
            CmdIconBtn("الجيش", Icons.Default.Shield, CrimsonEnemy, "cmd_select_army_btn") { onInteraction(); onSelectAllMilitary() }
            CmdIconBtn("العمال", Icons.Default.Group, EmeraldPeace, "cmd_select_workers_btn") { onInteraction(); onSelectAllWorkers() }
            CmdIconBtn("القائمة", Icons.Default.Menu, ParchmentText, "cmd_menu_btn") { onInteraction(); onOpenMenu() }
        }
    }
}

@Composable
private fun CmdIconBtn(
    contentDesc: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag)
    ) {
        Icon(icon, contentDescription = contentDesc, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun BuildingSelectionCard(
    building: Building,
    gameState: GameState,
    storageCapPerResource: Int,
    onTrain: (UnitType) -> Unit,
    onUpgrade: () -> Unit,
    onAssignFarmer: () -> Unit,
    onRepair: () -> Unit = {},
    onOpenRocPanel: () -> Unit,
    onSetRallyPoint: () -> Unit = {},
    onClearRallyPoint: () -> Unit = {},
    onInvadeSettlement: (String) -> Unit = {},
    onClose: () -> Unit
) {
    val def = GameConfig.BUILDING_DEFS[building.type]
    val maxLevel = if (building.type == BuildingType.STORAGE) 5 else 3
    val isEnemy = building.faction == Faction.ENEMY
    val enemyProfile = if (isEnemy) gameState.enemyProfile(building.ownerKingdomId) else null
    val owningSettlement = if (building.type == BuildingType.SETTLEMENT_CENTER) {
        gameState.allSettlements().find { it.centerBuildingId == building.id || it.containsPoint(building.centerX, building.centerY) }
    } else null
    val accentBorder = if (isEnemy && enemyProfile != null) Color(enemyProfile.colorHex) else BronzeBevel
    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, accentBorder.copy(alpha = 0.78f)),
        modifier = Modifier
            .widthIn(max = 280.dp)
            .padding(4.dp)
            .testTag("building_info_card")
    ) {
        Column(
            modifier = Modifier
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    BuildingPortrait(building = building, size = 50.dp)
                    Column {
                        Text(
                            "${building.type.labelAr} (م${building.level}/$maxLevel)",
                            style = MaterialTheme.typography.titleMedium,
                            color = if (isEnemy && enemyProfile != null) Color(enemyProfile.glowColorHex) else BrightGold
                        )
                        if (isEnemy && enemyProfile != null) {
                            Text(enemyProfile.nameAr, style = MaterialTheme.typography.labelSmall, color = Color(enemyProfile.glowColorHex))
                        }
                        Text("الصحة: ${building.hp.toInt()}/${building.maxHp.toInt()}", style = MaterialTheme.typography.labelSmall, color = MutedSand)
                        LinearProgressIndicator(
                            progress = { (building.hp / building.maxHp).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            color = if (isEnemy) CrimsonEnemy else EmeraldPeace,
                            trackColor = WalnutWoodDark
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }

            if (isEnemy) {
                Surface(color = WalnutWoodMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        if (owningSettlement != null) {
                            Text(owningSettlement.nameAr, style = MaterialTheme.typography.labelLarge, color = BrightGold)
                            val sr = owningSettlement.storedResources
                            Text(
                                "موارد محفوظة: غذاء ${sr.food} • خشب ${sr.wood} • حجر ${sr.stone} • ذهب ${sr.gold}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSand
                            )
                            Text(
                                "دمّر المدافعين ومركز المستوطنة بجيشك البري لاحتلالها والاحتفاظ بمبانيها ومواردها. الصقر للاستكشاف فقط!",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberReturning
                            )
                            Button(
                                onClick = { onInvadeSettlement(owningSettlement.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("invade_settlement_btn")
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("إرسال الجيش للغزو", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Text(
                                "مبنى تابع لـ ${enemyProfile?.nameAr ?: "مملكة معادية"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberReturning
                            )
                        }
                    }
                }
            } else if (!building.isComplete) {
                Text("قيد الإنشاء: ${(building.buildProgress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = SkyRocGlow)
                LinearProgressIndicator(progress = { building.buildProgress }, modifier = Modifier.fillMaxWidth(), color = RoyalGold)
            } else {
                // One-tap repair button for any damaged player building
                if (building.hp < building.maxHp) {
                    Button(
                        onClick = onRepair,
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("repair_building_btn")
                    ) {
                        Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("إرسال عامل للإصلاح", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }

                // Settlement Center status & repair hint (no land purchasing)
                if (building.type == BuildingType.SETTLEMENT_CENTER && owningSettlement != null) {
                    Surface(color = WalnutWoodMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(owningSettlement.nameAr, style = MaterialTheme.typography.labelLarge, color = BrightGold)
                            Text(
                                "مستوطنة ذات حدود مربعة غير محمية بالسلام — حصّنها بالأسوار والبوابات والأبراج والجنود",
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberReturning
                            )
                            if (building.hp < building.maxHp) {
                                Text(
                                    "متضرر: يمكنك إرسال العمال لإصلاح هذا المركز وتطوير المستوطنة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPeace
                                )
                            }
                        }
                    }
                }

                // Fortification tactical info (Walls & Gates)
                if (building.type == BuildingType.WALL) {
                    Surface(color = CarvedStoneMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "سور دفاعي صلب: يمنع مرور الوحدات البرية ويحمي المستوطنات والمملكة من الغزوات",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrightGold,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                } else if (building.type == BuildingType.GATE) {
                    Surface(color = CarvedStoneMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "بوابة حصينة: تسمح بمرور قواتك وعمالك بحرية وتمنع دخول الأعداء حتى تُدمّر",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldPeace,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                // Market passive gold trade info
                if (building.type == BuildingType.MARKET) {
                    val goldPerTick = GameConfig.MARKET_GOLD_PER_LEVEL * building.level
                    Surface(color = WalnutWoodMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "عائد التجارة التلقائي: +$goldPerTick ذهب كل ${GameConfig.MARKET_GOLD_TICK_SEC.toInt()}ث",
                            style = MaterialTheme.typography.labelSmall,
                            color = BrightGold,
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                }

                // Storage building info panel (levels 1-5, capacity, kingdom total, timed upgrade)
                if (building.type == BuildingType.STORAGE || building.type == BuildingType.TOWN_CENTER || building.type == BuildingType.SETTLEMENT_CENTER) {
                    val ownCap = when (building.type) {
                        BuildingType.STORAGE -> {
                            val idx = (building.level - 1).coerceIn(0, GameConfig.STORAGE_CAPACITY_BY_LEVEL.lastIndex)
                            GameConfig.STORAGE_CAPACITY_BY_LEVEL[idx]
                        }
                        BuildingType.SETTLEMENT_CENTER -> (GameConfig.BASE_TC_STORAGE_CAPACITY * 0.65f).toInt() * building.level
                        else -> GameConfig.BASE_TC_STORAGE_CAPACITY * building.level
                    }
                    val res = gameState.playerKingdom.resources
                    Surface(color = CarvedStoneMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("سعة هذا المبنى لكل مورد: $ownCap", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                            Text("السعة الإجمالية للإمبراطورية: $storageCapPerResource لكل مورد", style = MaterialTheme.typography.labelSmall, color = EmeraldPeace)
                            Text(
                                "المخزون: غذاء ${res.food} • خشب ${res.wood} • حجر ${res.stone} • حديد ${res.iron} • نحاس ${res.copper} • فحم ${res.coal} • ذهب ${res.gold}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSand
                            )
                        }
                    }
                }

                // Farm real crop cycle panel
                if (building.type == BuildingType.FARM) {
                    val fs = building.farmState
                    val stage = fs?.stage ?: CropStage.EMPTY
                    Text("حالة المحصول: ${stage.labelAr}", style = MaterialTheme.typography.bodyMedium, color = EmeraldPeace)
                    Text("دورات الحصاد المكتملة: ${fs?.cyclesCompleted ?: 0}", style = MaterialTheme.typography.labelSmall, color = MutedSand)
                    LinearProgressIndicator(
                        progress = { fs?.progress ?: 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (stage == CropStage.READY_TO_HARVEST) BrightGold else EmeraldPeace
                    )
                    Button(
                        onClick = onAssignFarmer,
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                        modifier = Modifier.fillMaxWidth().testTag("assign_farmer_btn")
                    ) { Text("تعيين عامل للزراعة والحصاد") }
                }

                // Roc Nest shortcut
                if (building.type == BuildingType.ROC_NEST) {
                    Button(
                        onClick = onOpenRocPanel,
                        colors = ButtonDefaults.buttonColors(containerColor = SkyRocGlow, contentColor = ObsidianSolid),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.FlightTakeoff, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                        Text("فتح قيادة طائر الرخ")
                    }
                }

                // Rally Point controls (Town Center, Settlement Center & Barracks)
                if (building.type == BuildingType.TOWN_CENTER || building.type == BuildingType.SETTLEMENT_CENTER || building.type == BuildingType.BARRACKS) {
                    val rally = building.rallyPoint
                    val rallyTargetDesc = if (rally != null) {
                        when (rally.targetType) {
                            RallyPointTargetType.FOREST -> "غابة (جمع خشب)"
                            RallyPointTargetType.RESOURCE -> {
                                val nodeType = gameState.resourceNodes.find { it.id == rally.targetEntityId }?.type
                                nodeType?.let { "موقع ${it.labelAr}" } ?: "موقع موارد"
                            }
                            RallyPointTargetType.FARM -> "مزرعة (عمل زراعي)"
                            RallyPointTargetType.GROUND -> "أرض خالية (${rally.x.toInt()}، ${rally.y.toInt()})"
                        }
                    } else "غير محددة"

                    Surface(color = SlateSurface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(
                                "نقطة التجمع: $rallyTargetDesc",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (rally != null) LapisGlow else MutedSand
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = onSetRallyPoint,
                                    colors = ButtonDefaults.buttonColors(containerColor = LapisPlayer, contentColor = ParchmentText),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("set_rally_point_btn")
                                ) {
                                    Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        if (rally != null) "نقل الراية" else "نقطة تجمع",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (rally != null) {
                                    OutlinedButton(
                                        onClick = onClearRallyPoint,
                                        border = BorderStroke(1.dp, CrimsonEnemy),
                                        modifier = Modifier
                                            .height(48.dp)
                                            .testTag("clear_rally_point_btn")
                                    ) {
                                        Text("إلغاء", color = CrimsonEnemy, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }

                // Training buttons
                if (def != null && def.canTrain.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        def.canTrain.forEach { uType ->
                            val uCost = GameConfig.UNIT_DEFS[uType]?.cost ?: ResourceAmounts()
                            val affordable = gameState.playerKingdom.resources.canAfford(uCost)
                            Button(
                                onClick = { onTrain(uType) },
                                enabled = affordable,
                                colors = ButtonDefaults.buttonColors(containerColor = LapisPlayer, contentColor = ParchmentText),
                                modifier = Modifier.weight(1f).testTag("train_${uType.name.lowercase()}")
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(uType.labelAr, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text("${uCost.food}غ ${uCost.gold}ذ", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                                }
                            }
                        }
                    }
                }

                if (building.trainingQueue.isNotEmpty()) {
                    val head = building.trainingQueue.first()
                    val pct = 1f - (head.remainingTime / head.totalTime).coerceIn(0f, 1f)
                    Text("جاري التدريب (${building.trainingQueue.size}): ${head.unitType.labelAr}", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                    LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = LapisGlow)
                }

                if (building.isUpgrading && building.upgradeTotalSec > 0f) {
                    val pct = 1f - (building.upgradeRemainingSec / building.upgradeTotalSec).coerceIn(0f, 1f)
                    Text(
                        "جاري الترقية إلى م${building.level + 1}: متبقي ${building.upgradeRemainingSec.toInt()}ث",
                        style = MaterialTheme.typography.labelSmall,
                        color = SkyRocGlow
                    )
                    LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = SkyRocGlow)
                } else if (building.level < maxLevel) {
                    val upCost = def?.upgradeBaseCost?.scale(1f + (building.level - 1) * 0.7f) ?: ResourceAmounts()
                    val durationText = if (building.type == BuildingType.STORAGE) {
                        val durIdx = (building.level - 1).coerceIn(0, GameConfig.STORAGE_UPGRADE_DURATION_SEC.lastIndex)
                        " • ${GameConfig.STORAGE_UPGRADE_DURATION_SEC[durIdx].toInt()}ث"
                    } else ""
                    OutlinedButton(
                        onClick = onUpgrade,
                        enabled = gameState.playerKingdom.resources.canAfford(upCost),
                        border = BorderStroke(1.dp, BronzeEdge),
                        modifier = Modifier.fillMaxWidth().testTag("upgrade_building_btn")
                    ) {
                        Icon(Icons.Default.Upgrade, contentDescription = null, tint = BrightGold, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        val costParts = buildString {
                            append("ترقية (")
                            append("${upCost.wood}خ ${upCost.stone}ح")
                            if (upCost.iron > 0) append(" ${upCost.iron}حد")
                            if (upCost.gold > 0) append(" ${upCost.gold}ذ")
                            append(")$durationText")
                        }
                        Text(costParts, color = ParchmentText, style = MaterialTheme.typography.labelSmall)
                    }
                } else if (building.type == BuildingType.STORAGE) {
                    Text("وصل المخزن إلى الحد الأقصى (المستوى 5)", style = MaterialTheme.typography.labelSmall, color = EmeraldPeace)
                }
            }
        }
    }
}

@Composable
fun ResourceSiteInfoCard(
    node: ResourceNode,
    siteNameAr: String,
    assignedWorkers: Int,
    insideOwnedTerritory: Boolean,
    gameState: GameState,
    onUpgrade: () -> Unit,
    onAssignWorker: () -> Unit,
    onPlantTree: () -> Unit = {},
    onClose: () -> Unit
) {
    val curDef = GameConfig.resourceSiteLevelDef(node.level)
    val nextDef = if (node.level < 5) GameConfig.resourceSiteLevelDef(node.level + 1) else null
    val speedPct = (curDef.productionSpeedMult * 100).toInt()
    val effPct = (curDef.extractionEfficiency * 100).toInt()
    val canUpgradeDepleted = node.isFixedKingdomMine || !node.isDepleted

    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, (if (node.isFixedKingdomMine) RoyalGold else BronzeBevel).copy(alpha = 0.78f)),
        modifier = Modifier
            .widthIn(max = 280.dp)
            .padding(4.dp)
            .testTag("resource_site_info_card")
    ) {
        Column(
            modifier = Modifier
                .padding(10.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    ResourceSitePortrait(node = node, size = 50.dp)
                    Column {
                        Text("$siteNameAr (م${node.level}/5)", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                        val reserveText = when {
                            node.isFixedKingdomMine -> "الاحتياطي: لا ينفد ∞ (إنتاج دائم داخل المملكة)"
                            node.isDepleted -> "الاحتياطي: مستنفد بالكامل"
                            node.type == ResourceType.WOOD && node.remaining <= 0 -> "شتلة حديثة الغرس — تنمو تلقائياً لإنتاج الخشب"
                            node.type == ResourceType.WOOD -> "الاحتياطي: ${node.remaining}/${node.maxAmount} (تُغرس وتتجدد)"
                            else -> "الاحتياطي المتبقي: ${node.remaining}/${node.maxAmount}"
                        }
                        Text(
                            reserveText,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (node.isDepleted && !node.isFixedKingdomMine) CrimsonEnemy
                            else if (node.isFixedKingdomMine || node.type == ResourceType.WOOD) EmeraldPeace
                            else ParchmentText
                        )
                    }
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }

            Surface(color = SlateSurface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("الإنتاج والسرعة: $speedPct% • كفاءة الاستخراج: $effPct%", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                    Text("سعة العمال: $assignedWorkers / ${curDef.workerCapacity}", style = MaterialTheme.typography.labelSmall, color = LapisGlow)
                    if (node.isFixedKingdomMine) {
                        Text(
                            "منجم ثابت لا ينفد داخل المملكة • الترقية تضاعف السرعة وسعة العمال",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldPeace
                        )
                    } else if (node.isPlantedTree) {
                        Text(
                            "شجرة مغروسة تنمو تلقائياً لتوفير الخشب داخل المملكة",
                            style = MaterialTheme.typography.labelSmall,
                            color = EmeraldPeace
                        )
                    }
                    if (!insideOwnedTerritory) {
                        Text("خارج حدود مملكتك — أسّس مستوطنة أو افتح المنطقة المجاورة للترقية", style = MaterialTheme.typography.labelSmall, color = AmberReturning)
                    }
                }
            }

            if (node.isUpgrading && node.upgradeTotalSec > 0f) {
                val pct = 1f - (node.upgradeRemainingSec / node.upgradeTotalSec).coerceIn(0f, 1f)
                Text(
                    "جاري الترقية إلى م${node.level + 1}: متبقي ${node.upgradeRemainingSec.toInt()}ث",
                    style = MaterialTheme.typography.labelSmall,
                    color = SkyRocGlow
                )
                LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth(), color = SkyRocGlow)
            } else if (nextDef != null && canUpgradeDepleted) {
                val cost = nextDef.upgradeCost
                val affordable = gameState.playerKingdom.resources.canAfford(cost) && insideOwnedTerritory
                Text(
                    "تكلفة الترقية لم${nextDef.level}: ${cost.wood}خ • ${cost.stone}ح • ${cost.iron}حد • ${cost.gold}ذ (${nextDef.upgradeDurationSec.toInt()}ث)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MutedSand
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onUpgrade,
                        enabled = affordable,
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                        modifier = Modifier.weight(1f).testTag("upgrade_resource_site_btn")
                    ) {
                        Icon(Icons.Default.Upgrade, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ترقية الموقع", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onAssignWorker,
                        enabled = !node.isDepleted && assignedWorkers < curDef.workerCapacity,
                        border = BorderStroke(1.dp, EmeraldPeace),
                        modifier = Modifier.weight(1f).testTag("assign_worker_site_btn")
                    ) {
                        Text("إرسال عامل", color = EmeraldPeace, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                    }
                }
            } else if (node.level >= 5 && !node.isDepleted) {
                Text("وصل الموقع إلى المستوى الأقصى (5/5)", style = MaterialTheme.typography.labelSmall, color = EmeraldPeace)
                OutlinedButton(
                    onClick = onAssignWorker,
                    enabled = assignedWorkers < curDef.workerCapacity,
                    border = BorderStroke(1.dp, EmeraldPeace),
                    modifier = Modifier.fillMaxWidth().testTag("assign_worker_site_btn")
                ) {
                    Text("إرسال عامل للموقع", color = EmeraldPeace, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            if (node.type == ResourceType.WOOD && insideOwnedTerritory) {
                OutlinedButton(
                    onClick = onPlantTree,
                    border = BorderStroke(1.dp, EmeraldPeace),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("site_plant_tree_btn")
                ) {
                    Icon(Icons.Default.Park, contentDescription = null, tint = EmeraldPeace, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "غرس أشجار جديدة (${GameConfig.TREE_PLANT_COST.food}غ ${GameConfig.TREE_PLANT_COST.gold}ذ)",
                        color = EmeraldPeace,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
fun BuildMenuPanel(
    gameState: GameState,
    onSelectBuilding: (BuildingType) -> Unit,
    onClose: () -> Unit
) {
    val categories = listOf(
        "مبانٍ اقتصادية" to listOf(BuildingType.FARM, BuildingType.STORAGE, BuildingType.MARKET, BuildingType.HOUSE),
        "تحصينات ودفاع" to listOf(BuildingType.WALL, BuildingType.GATE, BuildingType.TOWER),
        "مبانٍ عسكرية" to listOf(BuildingType.BARRACKS),
        "استيطان وتوسّع" to listOf(BuildingType.SETTLEMENT_CENTER, BuildingType.ROC_NEST)
    )
    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, BronzeBevel.copy(alpha = 0.7f)),
        modifier = Modifier.widthIn(max = 290.dp).padding(6.dp).testTag("build_menu_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("قائمة البناء والتشييد", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText) }
            }
            val buildPreview = if (LocalInspectionMode.current) painterResource(R.drawable.rts_buildings_sheet_1798409352672) else null
            AsyncImage(
                model = R.drawable.rts_buildings_sheet_1798409352672,
                contentDescription = "تصميم المباني والموارد",
                placeholder = buildPreview,
                error = buildPreview,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(82.dp)
                    .clip(RoundedCornerShape(8.dp))
            )
            categories.forEach { (title, items) ->
                Text(title, style = MaterialTheme.typography.labelLarge, color = RoyalGold, fontWeight = FontWeight.Bold)
                items.forEach { type ->
                    val def = GameConfig.BUILDING_DEFS[type]!!
                    val affordable = gameState.playerKingdom.resources.canAfford(def.cost)
                    Surface(
                        onClick = { onSelectBuilding(type) },
                        enabled = affordable,
                        color = if (affordable) CarvedStoneMid else WalnutWoodDark.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.2.dp, if (affordable) BronzeBevel else Color.Transparent),
                        modifier = Modifier.fillMaxWidth().height(54.dp).testTag("build_item_${type.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(type.labelAr, style = MaterialTheme.typography.labelLarge, color = if (affordable) BrightGold else MutedSand)
                                Text(
                                    "خشب ${def.cost.wood} • حجر ${def.cost.stone} • حديد ${def.cost.iron} • ذهب ${def.cost.gold}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedSand
                                )
                            }
                            Text("تشييد", style = MaterialTheme.typography.labelLarge, color = if (affordable) EmeraldPeace else MutedSand, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ResearchMenuPanel(
    gameState: GameState,
    onResearch: (ResearchType) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, BronzeEdge.copy(alpha = 0.7f)),
        modifier = Modifier.widthIn(max = 290.dp).padding(6.dp).testTag("research_menu_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("الأبحاث والتطور (${gameState.playerKingdom.age.labelAr})", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText) }
            }

            // Future Historical Ages Architecture strip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                HistoricalAge.entries.take(4).forEach { age ->
                    Surface(
                        color = if (age == gameState.playerKingdom.age) RoyalGold else SlateSurface,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            age.labelAr,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (age == gameState.playerKingdom.age) ObsidianSolid else MutedSand,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = BronzeEdge.copy(alpha = 0.4f))

            ResearchType.entries.filter { it.category != ResearchCategory.ROC }.forEach { rType ->
                val cur = gameState.playerKingdom.researchLevel(rType)
                val def = GameConfig.RESEARCH_DEFS[rType]!!
                val cost = GameConfig.researchCost(rType, cur)
                val canAfford = gameState.playerKingdom.resources.canAfford(cost) && cur < def.maxLevel
                Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${rType.labelAr} ($cur/${def.maxLevel})", style = MaterialTheme.typography.labelLarge, color = ParchmentText)
                            Text(def.descriptionAr, style = MaterialTheme.typography.labelSmall, color = MutedSand)
                            if (cur < def.maxLevel) {
                                Text(
                                    "غذاء ${cost.food} • خشب ${cost.wood} • حجر ${cost.stone} • حديد ${cost.iron} • ذهب ${cost.gold}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = BrightGold
                                )
                            }
                        }
                        Button(
                            onClick = { onResearch(rType) },
                            enabled = canAfford,
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid)
                        ) {
                            Text(if (cur >= def.maxLevel) "مكتمل" else "تطوير")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PauseMenuPanel(
    onResume: () -> Unit,
    onOpenSaveLoad: () -> Unit,
    onOpenSettings: () -> Unit,
    onReturnMainMenu: () -> Unit
) {
    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, BronzeEdge.copy(alpha = 0.7f)),
        modifier = Modifier.widthIn(min = 210.dp, max = 280.dp).padding(6.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("إيقاف مؤقت", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onResume, modifier = Modifier.testTag("pause_close_btn")) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }
            Button(
                onClick = onResume,
                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text("متابعة اللعب")
            }
            OutlinedButton(onClick = onOpenSaveLoad, border = BorderStroke(1.dp, BronzeEdge), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Save, contentDescription = null, tint = BrightGold, modifier = Modifier.padding(end = 6.dp))
                Text("الحفظ والتحميل المحلي", color = ParchmentText)
            }
            OutlinedButton(onClick = onOpenSettings, border = BorderStroke(1.dp, BronzeEdge), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Settings, contentDescription = null, tint = BrightGold, modifier = Modifier.padding(end = 6.dp))
                Text("إعدادات الرسوم والأداء", color = ParchmentText)
            }
            OutlinedButton(onClick = onReturnMainMenu, border = BorderStroke(1.dp, CrimsonEnemy), modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Home, contentDescription = null, tint = CrimsonEnemy, modifier = Modifier.padding(end = 6.dp))
                Text("القائمة الرئيسية", color = CrimsonEnemy)
            }
        }
    }
}

@Composable
fun SaveLoadPanel(
    slots: List<SaveSlotEntity>,
    inGame: Boolean,
    onSave: (String, String) -> Unit,
    onLoad: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClose: () -> Unit
) {
    val fmt = SimpleDateFormat("HH:mm - dd/MM", Locale.getDefault())
    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, BronzeEdge.copy(alpha = 0.7f)),
        modifier = Modifier.widthIn(min = 220.dp, max = 290.dp).padding(6.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("الحفظ والتحميل (دون إنترنت)", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText) }
            }

            if (inGame) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSave("manual_1", "حفظ يدوي 1") },
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                        modifier = Modifier.weight(1f)
                    ) { Text("حفظ خانة 1") }
                    Button(
                        onClick = { onSave("manual_2", "حفظ يدوي 2") },
                        colors = ButtonDefaults.buttonColors(containerColor = SlateSurface, contentColor = BrightGold),
                        border = BorderStroke(1.dp, BronzeEdge),
                        modifier = Modifier.weight(1f)
                    ) { Text("حفظ خانة 2") }
                }
            }

            HorizontalDivider(color = BronzeEdge.copy(alpha = 0.4f))

            if (slots.isEmpty()) {
                Text("لا توجد ملفات حفظ محفوظة محلياً حتى الآن.", style = MaterialTheme.typography.bodyMedium, color = MutedSand, modifier = Modifier.padding(12.dp))
            } else {
                slots.forEach { slot ->
                    Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(slot.titleAr, style = MaterialTheme.typography.labelLarge, color = BrightGold)
                                Text(
                                    "${slot.difficultyName} • ${slot.peaceStateName} • ${slot.playerUnitsCount} وحدة • ${fmt.format(Date(slot.updatedAtMs))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MutedSand
                                )
                            }
                            Row {
                                Button(
                                    onClick = { onLoad(slot.slotId) },
                                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid)
                                ) { Text("تحميل") }
                                IconButton(onClick = { onDelete(slot.slotId) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "حذف", tint = CrimsonEnemy)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsPanel(
    settings: GraphicsSettings,
    onChange: (GraphicsSettings) -> Unit,
    onClose: () -> Unit
) {
    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, BronzeEdge.copy(alpha = 0.7f)),
        modifier = Modifier.widthIn(min = 220.dp, max = 290.dp).padding(6.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("إعدادات الأداء والرسوم", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText) }
            }
            SettingRow("تفاصيل تضاريس عالية الجودة", settings.highQualityTerrain) {
                onChange(settings.copy(highQualityTerrain = it))
            }
            SettingRow("المؤثرات البصرية والجزيئات", settings.showParticles) {
                onChange(settings.copy(showParticles = it))
            }
            SettingRow("إظهار شبكة المربعات", settings.showGridLines) {
                onChange(settings.copy(showGridLines = it))
            }
            SettingRow("الأصوات والمؤثرات الصوتية", settings.soundEnabled) {
                onChange(settings.copy(soundEnabled = it))
            }
        }
    }
}

@Composable
private fun SettingRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = ParchmentText)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun CommandModeBanner(mode: CommandMode, onCancel: () -> Unit) {
    val label = when (mode) {
        CommandMode.PLACE_BUILDING -> "انقر داخل حدود مملكتك لوضع المبنى"
        CommandMode.SET_ROC_DESTINATION -> "انقر لتوجيه طائر الرخ في السماء"
        CommandMode.SET_DEPLOYMENT_POINT -> "انقر على موقع الإنزال الجوي للجيوش"
        CommandMode.ORDER_ATTACK_MOVE -> "انقر على موقع للتحرك والاشتباك في الطريق"
        CommandMode.ORDER_GROUP_ATTACK -> "انقر على عدو أو مبنى معادٍ لهجوم جماعي مركّز"
        CommandMode.ORDER_GUARD_LOCATION -> "انقر على موقع على الخريطة لحراسته والدفاع عنه"
        CommandMode.SET_RALLY_POINT -> "انقر على الخريطة لوضع راية التجمع (غابة، منجم، مزرعة، أو أرض خالية)"
        CommandMode.PLANT_TREE -> "انقر داخل حدود مملكتك لغرس الأشجار (${GameConfig.TREE_PLANT_COST.food} غذاء • ${GameConfig.TREE_PLANT_COST.gold} ذهب لكل شجرة)"
        CommandMode.NORMAL -> return
    }
    Surface(
        color = Color(0xA6101412),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BrightGold.copy(alpha = 0.75f))
    ) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = ParchmentText)
            IconButton(
                onClick = onCancel,
                modifier = Modifier.testTag("cancel_command_mode_btn")
            ) {
                Icon(Icons.Default.Close, contentDescription = "إلغاء", tint = BrightGold, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun SettlementsOverviewPanel(
    gameState: GameState,
    onFocusSettlement: (Float, Float) -> Unit,
    onInvadeSettlement: (String) -> Unit,
    onFoundNewSettlement: () -> Unit,
    onClose: () -> Unit
) {
    val playerSettlements = gameState.playerKingdom.settlements
    val playerBuildings = gameState.buildings.count { it.faction == Faction.PLAYER }
    val playerWorkers = gameState.units.count { it.faction == Faction.PLAYER && it.type == UnitType.WORKER }
    val playerArmy = gameState.units.count { it.faction == Faction.PLAYER && it.type.isMilitary }

    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.2.dp, BronzeBevel.copy(alpha = 0.7f)),
        modifier = Modifier
            .widthIn(max = 290.dp)
            .padding(6.dp)
            .testTag("settlements_overview_panel")
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("المستوطنات والممالك المعادية", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }
            val stlPreview = if (LocalInspectionMode.current) painterResource(R.drawable.rokhalis_rts_scene_1798409351905) else null
            AsyncImage(
                model = R.drawable.rokhalis_rts_scene_1798409351905,
                contentDescription = "مشهد البيئة الاستراتيجية للمستوطنات",
                placeholder = stlPreview,
                error = stlPreview,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(86.dp)
                    .clip(RoundedCornerShape(8.dp))
            )

            // Player empire statistics summary
            Surface(color = WalnutWoodDark, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, LapisPlayer), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("إمبراطوريتك (الأزرق)", style = MaterialTheme.typography.labelLarge, color = LapisGlow)
                    Text(
                        "المستوطنات: ${playerSettlements.size} • المباني: $playerBuildings • العمال: $playerWorkers • الجيش: $playerArmy",
                        style = MaterialTheme.typography.labelSmall,
                        color = ParchmentText
                    )
                    Button(
                        onClick = onFoundNewSettlement,
                        colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("found_settlement_btn")
                    ) {
                        Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("تأسيس مستوطنة جديدة على أرض محايدة", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (playerSettlements.isNotEmpty()) {
                Text("مستوطناتك (${playerSettlements.size})", style = MaterialTheme.typography.labelLarge, color = EmeraldPeace)
                playerSettlements.forEach { stl ->
                    Surface(color = CarvedStoneMid, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp).fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stl.nameAr, style = MaterialTheme.typography.labelLarge, color = BrightGold)
                                Text(
                                    if (stl.conqueredCount > 0) "محتلة ومضمومة لإمبراطوريتك" else "مستوطنة حدود مربعة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldPeace
                                )
                            }
                            OutlinedButton(
                                onClick = { onFocusSettlement(stl.baseTerritory.centerX, stl.baseTerritory.centerY) },
                                border = BorderStroke(1.dp, LapisGlow),
                                modifier = Modifier.height(48.dp)
                            ) { Text("تركيز", color = LapisGlow, style = MaterialTheme.typography.labelSmall) }
                        }
                    }
                }
            }

            // Enemy kingdoms & their fortified square settlements
            Text("الممالك المعادية (${gameState.enemyKingdomProfiles.size})", style = MaterialTheme.typography.labelLarge, color = CrimsonGlow)
            gameState.enemyKingdomProfiles.forEach { profile ->
                val kCol = Color(profile.colorHex)
                val kGlow = Color(profile.glowColorHex)
                val stls = gameState.enemyKingdom.settlements.filter { it.effectiveKingdomId == profile.id }
                Surface(
                    color = WalnutWoodDark.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.2.dp, kCol),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(color = kCol, shape = RoundedCornerShape(4.dp), modifier = Modifier.size(14.dp)) {}
                                Text(profile.nameAr, style = MaterialTheme.typography.labelLarge, color = kGlow)
                            }
                            Text(
                                if (profile.defeated) "مهزومة" else "مستوطنات: ${stls.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (profile.defeated) CrimsonEnemy else MutedSand
                            )
                        }
                        stls.forEach { stl ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(stl.nameAr, style = MaterialTheme.typography.labelMedium, color = ParchmentText)
                                    val defCount = gameState.units.count {
                                        it.effectiveKingdomId == profile.id && it.type.isMilitary && stl.containsPoint(it.x, it.y)
                                    }
                                    Text("مدافعون: $defCount • ذهب: ${stl.storedResources.gold}", style = MaterialTheme.typography.labelSmall, color = MutedSand)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    OutlinedButton(
                                        onClick = { onFocusSettlement(stl.baseTerritory.centerX, stl.baseTerritory.centerY) },
                                        border = BorderStroke(1.dp, kGlow),
                                        modifier = Modifier.height(48.dp)
                                    ) { Text("تركيز", color = kGlow, style = MaterialTheme.typography.labelSmall) }
                                    Button(
                                        onClick = { onInvadeSettlement(stl.id) },
                                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                        modifier = Modifier.height(48.dp).testTag("invade_${stl.id}_btn")
                                    ) { Text("غزو", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
