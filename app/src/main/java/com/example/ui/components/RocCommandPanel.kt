package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.game.config.GameConfig
import com.example.game.engine.RocManager
import com.example.game.model.BuildingType
import com.example.game.model.CommandMode
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.ResearchType
import com.example.game.model.UnitType
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeEdge
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.MutedSand
import com.example.ui.theme.ObsidianPanel
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SlateSurface

@Composable
fun RocCommandPanel(
    gameState: GameState,
    onClose: () -> Unit,
    onLoadAll: () -> Unit,
    onLoadType: (UnitType) -> Unit,
    onSetCommandMode: (CommandMode) -> Unit,
    onUnloadHere: () -> Unit,
    onRecallAll: () -> Unit,
    onSetPriority: (List<UnitType>) -> Unit,
    onSetWaveSize: (Int) -> Unit,
    onUpgradeRoc: (ResearchType) -> Unit,
    onToggleAutoExplore: () -> Unit = {}
) {
    val roc = gameState.playerRoc
    val cap = RocManager.carryingCapacity(roc)
    val speed = RocManager.flightSpeed(roc)
    val vision = RocManager.visionRadius(roc)
    val deployInt = RocManager.deployIntervalSec(roc)
    val hasNest = gameState.buildings.any { it.faction == Faction.PLAYER && it.type == BuildingType.ROC_NEST && it.isComplete }

    val loadedUnits = gameState.units.filter { it.id in roc.loadedUnitIds.toSet() }
    val loadedDemolition = loadedUnits.count { it.type == UnitType.DEMOLITION }
    val loadedInfantry = loadedUnits.count { it.type == UnitType.INFANTRY }
    val loadedArchers = loadedUnits.count { it.type == UnitType.ARCHER }

    Surface(
        color = androidx.compose.ui.graphics.Color(0xC6101412),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, BronzeEdge.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .testTag("roc_command_panel")
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Illustrated Roc Hero Card Header
            val previewRoc = if (LocalInspectionMode.current) painterResource(R.drawable.mythical_roc_unit_1798409352214) else null
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(62.dp)
                    .clip(RoundedCornerShape(10.dp))
            ) {
                AsyncImage(
                    model = R.drawable.mythical_roc_unit_1798409352214,
                    contentDescription = "طائر الرخ الأسطوري",
                    placeholder = previewRoc,
                    error = previewRoc,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x220E1216),
                                1.0f to Color(0xDA0E1216)
                            )
                        )
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.align(Alignment.TopEnd).testTag("close_roc_panel")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
                Row(
                    modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.FlightTakeoff, contentDescription = null, tint = BrightGold)
                    Column {
                        Text("طائر الرخ الأسطوري", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                        Text("استكشاف ونقل جوي • لا يتلقى ضرراً", style = MaterialTheme.typography.labelSmall, color = EmeraldPeace)
                    }
                }
            }

            if (!hasNest) {
                Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp)) {
                    Text(
                        "ملاحظة: قم ببناء «عش الرخ» داخل حدود مملكتك لتفعيل تحميل الجيوش وترقيات الطائر.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = BrightGold,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Stats Strip
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatChip("السعة", "${roc.loadedUnitIds.size}/$cap")
                StatChip("السرعة", String.format("%.1f", speed))
                StatChip("الرؤية", String.format("%.0f", vision))
                StatChip("الإنزال", "${String.format("%.1f", deployInt)}ث")
            }

            HorizontalDivider(color = BronzeEdge.copy(alpha = 0.4f))

            // Loaded army breakdown
            Text("القوات المحمّلة: هدم ($loadedDemolition) • مشاة ($loadedInfantry) • رماة ($loadedArchers)", style = MaterialTheme.typography.bodyMedium, color = ParchmentText)

            // Load buttons
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = onLoadAll,
                    enabled = hasNest,
                    colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                    modifier = Modifier.weight(1f).testTag("roc_load_all_btn")
                ) {
                    Text("تحميل الكل", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = { onLoadType(UnitType.DEMOLITION) },
                    enabled = hasNest,
                    border = BorderStroke(1.dp, BronzeEdge),
                    modifier = Modifier.weight(1f)
                ) { Text("هدم", color = ParchmentText) }
                OutlinedButton(
                    onClick = { onLoadType(UnitType.INFANTRY) },
                    enabled = hasNest,
                    border = BorderStroke(1.dp, BronzeEdge),
                    modifier = Modifier.weight(1f)
                ) { Text("مشاة", color = ParchmentText) }
                OutlinedButton(
                    onClick = { onLoadType(UnitType.ARCHER) },
                    enabled = hasNest,
                    border = BorderStroke(1.dp, BronzeEdge),
                    modifier = Modifier.weight(1f)
                ) { Text("رماة", color = ParchmentText) }
            }

            // Priority Order Selector
            Text("ترتيب أمواج الإنزال الجوي:", style = MaterialTheme.typography.labelLarge, color = BrightGold)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val p1 = listOf(UnitType.DEMOLITION, UnitType.INFANTRY, UnitType.ARCHER)
                val p2 = listOf(UnitType.INFANTRY, UnitType.ARCHER, UnitType.DEMOLITION)
                val p3 = listOf(UnitType.ARCHER, UnitType.INFANTRY, UnitType.DEMOLITION)
                PriorityChip("الهدم أولاً", roc.priorityOrder == p1) { onSetPriority(p1) }
                PriorityChip("المشاة أولاً", roc.priorityOrder == p2) { onSetPriority(p2) }
                PriorityChip("الرماة أولاً", roc.priorityOrder == p3) { onSetPriority(p3) }
            }

            // Wave Size
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("حجم الدفعة (الموجة): ${roc.waveSize} وحدات", style = MaterialTheme.typography.bodyMedium, color = ParchmentText)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(2, 3, 5, 8).forEach { sz ->
                        PriorityChip("$sz", roc.waveSize == sz) { onSetWaveSize(sz) }
                    }
                }
            }

            // Strategic Aerial Commands
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = { onSetCommandMode(CommandMode.SET_ROC_DESTINATION) },
                    colors = ButtonDefaults.buttonColors(containerColor = SlateSurface, contentColor = BrightGold),
                    border = BorderStroke(1.dp, BronzeEdge),
                    modifier = Modifier.weight(1f).testTag("roc_move_btn")
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("توجيه", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = { onSetCommandMode(CommandMode.SET_DEPLOYMENT_POINT) },
                    enabled = roc.loadedUnitIds.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid),
                    modifier = Modifier.weight(1f).testTag("roc_deploy_btn")
                ) {
                    Icon(Icons.Default.FlightTakeoff, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("إنزال", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = onRecallAll,
                    colors = ButtonDefaults.buttonColors(containerColor = SlateSurface, contentColor = ParchmentText),
                    border = BorderStroke(1.dp, BronzeEdge),
                    modifier = Modifier.weight(1f).testTag("roc_recall_btn")
                ) {
                    Icon(Icons.Default.Home, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                    Text("عودة", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Automatic Land Exploration Toggle (Roc & Eagle)
            Button(
                onClick = onToggleAutoExplore,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (roc.autoExplore) EmeraldPeace else SlateSurface,
                    contentColor = if (roc.autoExplore) ObsidianSolid else BrightGold
                ),
                border = if (roc.autoExplore) null else BorderStroke(1.dp, BrightGold),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("roc_auto_explore_btn")
            ) {
                Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                Text(
                    if (roc.autoExplore) "إيقاف الاستكشاف التلقائي للأراضي" else "استكشاف الأراضي تلقائياً",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (roc.loadedUnitIds.isNotEmpty()) {
                OutlinedButton(
                    onClick = onUnloadHere,
                    border = BorderStroke(1.dp, BronzeEdge),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Shield, contentDescription = null, tint = BrightGold, modifier = Modifier.padding(end = 4.dp))
                    Text("تفريغ فوري في موقع الرخ الحالي", color = ParchmentText)
                }
            }

            HorizontalDivider(color = BronzeEdge.copy(alpha = 0.4f))

            // Independent Roc Upgrades (Levels 1-5)
            Text("ترقيات طائر الرخ (المستوى 1–5)", style = MaterialTheme.typography.labelLarge, color = BrightGold)
            listOf(
                ResearchType.ROC_FLIGHT_SPEED to "م${roc.speedLevel}",
                ResearchType.ROC_CAPACITY to "م${roc.capacityLevel}",
                ResearchType.ROC_VISION to "م${roc.visionLevel}",
                ResearchType.ROC_DEPLOY_SPEED to "م${roc.deploySpeedLevel}"
            ).forEach { (rType, lvlLabel) ->
                val cur = gameState.playerKingdom.researchLevel(rType)
                val def = GameConfig.RESEARCH_DEFS[rType]!!
                val cost = GameConfig.researchCost(rType, cur)
                val canAfford = gameState.playerKingdom.resources.canAfford(cost) && cur < def.maxLevel && hasNest
                Surface(color = SlateSurface, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${rType.labelAr} ($lvlLabel)", style = MaterialTheme.typography.labelLarge, color = ParchmentText)
                            Text(
                                if (cur >= def.maxLevel) "المستوى الأقصى"
                                else "غذاء ${cost.food} • خشب ${cost.wood} • حجر ${cost.stone} • حديد ${cost.iron} • ذهب ${cost.gold}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSand
                            )
                        }
                        Button(
                            onClick = { onUpgradeRoc(rType) },
                            enabled = canAfford,
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid)
                        ) {
                            Icon(Icons.Default.Upgrade, contentDescription = null)
                            Spacer(Modifier.height(0.dp))
                            Text("ترقية")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatChip(label: String, value: String) {
    Surface(color = SlateSurface, shape = RoundedCornerShape(8.dp), border = BorderStroke(1.dp, BronzeEdge.copy(alpha = 0.4f))) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MutedSand)
            Text(value, style = MaterialTheme.typography.labelLarge, color = BrightGold, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun PriorityChip(label: String, active: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (active) RoyalGold else SlateSurface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, if (active) BrightGold else BronzeEdge.copy(alpha = 0.5f))
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) ObsidianSolid else ParchmentText,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
        )
    }
}
