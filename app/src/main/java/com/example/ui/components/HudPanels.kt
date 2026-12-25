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
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upgrade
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import com.example.game.model.ResearchCategory
import com.example.game.model.ResearchType
import com.example.game.model.ResourceAmounts
import com.example.game.model.TerrainType
import com.example.game.model.UnitType
import com.example.ui.CameraState
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeEdge
import com.example.ui.theme.CrimsonEnemy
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
import com.example.ui.theme.WaterDeep
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TopResourceHud(
    gameState: GameState,
    popUsed: Int,
    outsideMilitaryCount: Int,
    simSpeed: Float,
    isPaused: Boolean,
    onDeclareWar: () -> Unit,
    onRequestPeace: () -> Unit,
    onToggleSpeed: () -> Unit,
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

    Surface(
        color = ObsidianPanel,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, BronzeEdge),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // 5 Resources + Population
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ResourceBadge("🌾", "${res.food}", BrightGold)
                    ResourceBadge("🪵", "${res.wood}", Color(0xFFD7A86E))
                    ResourceBadge("🪨", "${res.stone}", Color(0xFFCFD8DC))
                    ResourceBadge("⚔", "${res.iron}", Color(0xFFB0BEC5))
                    ResourceBadge("🪙", "${res.gold}", RoyalGold)
                    Surface(color = SlateSurface, shape = RoundedCornerShape(8.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.Group, contentDescription = "السكان", tint = LapisGlow, modifier = Modifier.size(14.dp))
                            Text("$popUsed/${gameState.playerKingdom.populationCap}", style = MaterialTheme.typography.labelSmall, color = ParchmentText)
                        }
                    }
                }
            }

            // Explicit Peace / War / Returning_to_Peace Status & Quick Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    onClick = {
                        when (peaceState) {
                            PeaceWarState.PEACE -> onDeclareWar()
                            PeaceWarState.WAR -> onRequestPeace()
                            PeaceWarState.RETURNING_TO_PEACE -> onRequestPeace()
                        }
                    },
                    color = statusColor.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, statusColor),
                    modifier = Modifier.testTag("peace_war_toggle_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            if (peaceState == PeaceWarState.WAR) Icons.Default.Warning else Icons.Default.Security,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(14.dp)
                        )
                        val label = if (peaceState == PeaceWarState.RETURNING_TO_PEACE && outsideMilitaryCount > 0) {
                            "عودة ($outsideMilitaryCount بالخارج)"
                        } else peaceState.labelAr
                        Text(label, style = MaterialTheme.typography.labelSmall, color = statusColor, fontWeight = FontWeight.Bold)
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Speed toggle
                    Surface(
                        onClick = onToggleSpeed,
                        color = SlateSurface,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("speed_toggle_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.FastForward, contentDescription = "سرعة اللعبة", tint = BrightGold, modifier = Modifier.size(15.dp))
                            Text("${simSpeed}x", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                        }
                    }

                    IconButton(onClick = onPause, modifier = Modifier.testTag("pause_button")) {
                        Icon(
                            if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = "إيقاف مؤقت",
                            tint = ParchmentText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResourceBadge(icon: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(icon, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.labelLarge, color = color, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun MinimapPanel(
    gameState: GameState,
    chunkManager: ChunkManager,
    camera: CameraState,
    onJump: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianPanel,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = modifier
            .size(width = 132.dp, height = 104.dp)
            .testTag("minimap_panel")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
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

            // Sample terrain in steps of 2 tiles for ultra-fast mobile minimap drawing
            for (ty in 0 until gameState.worldHeight step 2) {
                for (tx in 0 until gameState.worldWidth step 2) {
                    if (chunkManager.getFog(tx, ty) == FogState.UNEXPLORED) continue
                    val col = when (chunkManager.getTerrain(tx, ty)) {
                        TerrainType.RIVER, TerrainType.LAKE -> WaterDeep
                        TerrainType.FOREST -> ForestBase
                        TerrainType.MOUNTAIN -> MountainBase
                        else -> GrassBase
                    }
                    drawRect(col, Offset(tx * sx, ty * sy), Size(sx * 2.2f, sy * 2.2f))
                }
            }

            // Kingdom territory dots
            drawCircle(
                LapisPlayer.copy(alpha = 0.35f),
                radius = gameState.playerKingdom.territory.radius * sx,
                center = Offset(gameState.playerKingdom.territory.centerX * sx, gameState.playerKingdom.territory.centerY * sy)
            )
            drawCircle(
                CrimsonEnemy.copy(alpha = 0.35f),
                radius = gameState.enemyKingdom.territory.radius * sx,
                center = Offset(gameState.enemyKingdom.territory.centerX * sx, gameState.enemyKingdom.territory.centerY * sy)
            )

            // Buildings
            gameState.buildings.forEach { b ->
                if (b.faction == Faction.PLAYER || chunkManager.getFog(b.centerX.toInt(), b.centerY.toInt()) != FogState.UNEXPLORED) {
                    drawRect(
                        if (b.faction == Faction.PLAYER) LapisGlow else CrimsonEnemy,
                        Offset(b.tileX * sx, b.tileY * sy),
                        Size((b.sizeTiles * sx).coerceAtLeast(3f), (b.sizeTiles * sy).coerceAtLeast(3f))
                    )
                }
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
    }
}

@Composable
fun BottomCommandBar(
    onOpenBuild: () -> Unit,
    onOpenResearch: () -> Unit,
    onOpenRoc: () -> Unit,
    onSelectAllMilitary: () -> Unit,
    onSelectAllWorkers: () -> Unit,
    onFocusRoc: () -> Unit,
    onOpenMenu: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = ObsidianPanel,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.2.dp, BronzeEdge),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CmdChip("بناء", Icons.Default.Build, RoyalGold, "cmd_build_btn", onOpenBuild)
            CmdChip("أبحاث", Icons.Default.Science, LapisGlow, "cmd_research_btn", onOpenResearch)
            CmdChip("الرخ", Icons.Default.FlightTakeoff, SkyRocGlow, "cmd_roc_btn") {
                onFocusRoc()
                onOpenRoc()
            }
            CmdChip("الجيش", Icons.Default.Shield, CrimsonEnemy, "cmd_select_army_btn", onSelectAllMilitary)
            CmdChip("العمال", Icons.Default.Group, EmeraldPeace, "cmd_select_workers_btn", onSelectAllWorkers)
            CmdChip("القائمة", Icons.Default.Menu, ParchmentText, "cmd_menu_btn", onOpenMenu)
        }
    }
}

@Composable
private fun CmdChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = SlateSurface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.45f)),
        modifier = Modifier.testTag(tag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(18.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = ParchmentText)
        }
    }
}

@Composable
fun BuildingSelectionCard(
    building: Building,
    gameState: GameState,
    onTrain: (UnitType) -> Unit,
    onUpgrade: () -> Unit,
    onAssignFarmer: () -> Unit,
    onOpenRocPanel: () -> Unit,
    onClose: () -> Unit
) {
    val def = GameConfig.BUILDING_DEFS[building.type]
    Surface(
        color = ObsidianPanel,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = Modifier.widthIn(max = 310.dp).padding(6.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("${building.type.labelAr} (م${building.level})", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                    Text("الصحة: ${building.hp.toInt()}/${building.maxHp.toInt()}", style = MaterialTheme.typography.labelSmall, color = MutedSand)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }

            if (!building.isComplete) {
                Text("قيد الإنشاء: ${(building.buildProgress * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = SkyRocGlow)
                LinearProgressIndicator(progress = { building.buildProgress }, modifier = Modifier.fillMaxWidth(), color = RoyalGold)
            } else {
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
                        modifier = Modifier.fillMaxWidth()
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

                if (building.level < 3) {
                    val upCost = def?.upgradeBaseCost?.scale(1f + (building.level - 1) * 0.7f) ?: ResourceAmounts()
                    OutlinedButton(
                        onClick = onUpgrade,
                        enabled = gameState.playerKingdom.resources.canAfford(upCost),
                        border = BorderStroke(1.dp, BronzeEdge),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Upgrade, contentDescription = null, tint = BrightGold, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ترقية (${upCost.wood}خ ${upCost.stone}ح ${upCost.gold}ذ)", color = ParchmentText, style = MaterialTheme.typography.labelSmall)
                    }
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
    Surface(
        color = ObsidianPanel,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = Modifier.widthIn(max = 420.dp).padding(8.dp).testTag("build_menu_panel")
    ) {
        Column(modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("قائمة البناء والتشييد", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText) }
            }
            listOf(
                BuildingType.FARM,
                BuildingType.HOUSE,
                BuildingType.STORAGE,
                BuildingType.BARRACKS,
                BuildingType.TOWER,
                BuildingType.ROC_NEST
            ).forEach { type ->
                val def = GameConfig.BUILDING_DEFS[type]!!
                val affordable = gameState.playerKingdom.resources.canAfford(def.cost)
                Surface(
                    onClick = { onSelectBuilding(type) },
                    enabled = affordable,
                    color = if (affordable) SlateSurface else SlateSurface.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, if (affordable) BronzeEdge else Color.Transparent),
                    modifier = Modifier.fillMaxWidth().testTag("build_item_${type.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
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
                        Text("وضع", style = MaterialTheme.typography.labelLarge, color = if (affordable) EmeraldPeace else MutedSand)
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
        color = ObsidianPanel,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = Modifier.widthIn(max = 460.dp).padding(8.dp).testTag("research_menu_panel")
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
        color = ObsidianPanel,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = Modifier.widthIn(min = 280.dp, max = 340.dp).padding(12.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("إيقاف مؤقت", style = MaterialTheme.typography.headlineMedium, color = BrightGold)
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
        color = ObsidianPanel,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = Modifier.widthIn(min = 320.dp, max = 440.dp).padding(10.dp)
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
        color = ObsidianPanel,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, BronzeEdge),
        modifier = Modifier.widthIn(min = 300.dp, max = 400.dp).padding(10.dp)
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
        CommandMode.ORDER_ATTACK_MOVE -> "انقر على هدف الهجوم"
        CommandMode.NORMAL -> return
    }
    Surface(
        color = LapisPlayer.copy(alpha = 0.9f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, BrightGold)
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge, color = ParchmentText)
            Surface(onClick = onCancel, color = ObsidianSolid, shape = CircleShape) {
                Text("إلغاء", style = MaterialTheme.typography.labelSmall, color = BrightGold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
    }
}
