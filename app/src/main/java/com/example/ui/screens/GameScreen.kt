package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.game.data.SaveSlotEntity
import com.example.game.engine.WorldManager
import com.example.game.model.AttackPriority
import com.example.game.model.CommandMode
import com.example.game.model.Faction
import com.example.game.model.MatchOutcome
import com.example.ui.ActivePanel
import com.example.ui.GameViewModel
import com.example.ui.HudUiState
import com.example.ui.components.BottomCommandBar
import com.example.ui.components.BuildMenuPanel
import com.example.ui.components.BuildingSelectionCard
import com.example.ui.components.CommandModeBanner
import com.example.ui.components.MinimapPanel
import com.example.ui.components.PauseMenuPanel
import com.example.ui.components.ResearchMenuPanel
import com.example.ui.components.ResourceSiteInfoCard
import com.example.ui.components.RocCommandPanel
import com.example.ui.components.SaveLoadPanel
import com.example.ui.components.SettingsPanel
import com.example.ui.components.SettlementsOverviewPanel
import com.example.ui.components.TopResourceHud
import com.example.ui.components.WarOverviewPanel
import com.example.ui.components.WorldCanvas
import com.example.ui.components.renderers.UnitPortrait
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeBevel
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.FogUnexplored
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GameScreen(
    uiState: HudUiState,
    worldManager: WorldManager,
    saveSlots: List<SaveSlotEntity>,
    viewModel: GameViewModel
) {
    val gameState = uiState.gameState ?: return
    val popUsed = remember(gameState.units, gameState.buildings) {
        worldManager.buildingManager.populationUsed(gameState, Faction.PLAYER)
    }
    val storageCap = remember(gameState.buildings, gameState.playerKingdom.researchLevels) {
        worldManager.resourceManager.storageCapacityPerResource(gameState, Faction.PLAYER)
    }
    val idleWorkersCount = remember(gameState.units, gameState.buildings) {
        worldManager.unitManager.getIdleWorkers(gameState, Faction.PLAYER).size
    }
    val outsideCount = remember(gameState.units, gameState.playerKingdom.territory, gameState.playerKingdom.settlements) {
        worldManager.peaceWarManager.countDeployedUnitsOutside(gameState, Faction.PLAYER)
    }
    val peaceCooldownSec = remember(
        gameState.elapsedTime.toInt(),
        gameState.playerKingdom.peaceWarState,
        gameState.playerKingdom.lastCombatTime,
        gameState.playerKingdom.warStartedAt
    ) {
        worldManager.peaceWarManager.remainingPeaceCooldownSec(gameState, Faction.PLAYER).toInt()
    }
    val selectedBuilding = remember(uiState.selectedBuildingId, gameState.buildings) {
        gameState.buildings.find { it.id == uiState.selectedBuildingId }
    }
    val selectedResourceNode = remember(uiState.selectedResourceNodeId, gameState.resourceNodes) {
        uiState.selectedResourceNodeId?.let { id ->
            gameState.resourceNodes.find { it.id == id }
        }
    }
    val activeAlertsCount = remember(gameState.warAlerts) {
        gameState.warAlerts.count { it.isActive }
    }
    val activeAttackCount = remember(gameState.warAlerts) {
        gameState.warAlerts.count { it.isActive && it.type.severity >= 3 }
    }

    // Bottom command bar: hidden by default, auto-hides 6s after opening or last interaction
    var isBottomBarOpen by remember { mutableStateOf(false) }
    var bottomBarTick by remember { mutableIntStateOf(0) }
    var showMinimap by remember { mutableStateOf(false) }

    LaunchedEffect(isBottomBarOpen, bottomBarTick) {
        if (isBottomBarOpen) {
            delay(6000L)
            isBottomBarOpen = false
        }
    }

    BackHandler {
        when {
            uiState.pendingWarWarning != null -> viewModel.cancelPendingDeployment()
            uiState.commandMode != CommandMode.NORMAL -> viewModel.cancelCommandMode()
            uiState.activePanel != ActivePanel.NONE -> viewModel.setPanel(ActivePanel.NONE)
            showMinimap -> showMinimap = false
            isBottomBarOpen -> isBottomBarOpen = false
            else -> viewModel.togglePause()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FogUnexplored)
    ) {
        // Fullscreen interactive RTS World Canvas (100% edge-to-edge)
        WorldCanvas(
            gameState = gameState,
            chunkManager = worldManager.chunkManager,
            camera = uiState.camera,
            selectedUnitIds = uiState.selectedUnitIds,
            selectedBuildingId = uiState.selectedBuildingId,
            selectedResourceNodeId = uiState.selectedResourceNodeId,
            selectedRoc = uiState.selectedRoc,
            commandMode = uiState.commandMode,
            pendingBuildingType = uiState.pendingBuildingType,
            onPan = { dx, dy -> viewModel.panCamera(dx, dy) },
            onZoom = { scale -> viewModel.zoomCamera(scale) },
            onTapWorld = { wx, wy, unitHitRadius -> viewModel.handleWorldTap(wx, wy, unitHitRadius) },
            onLongPressWorld = { wx, wy -> viewModel.handleWorldLongPress(wx, wy) }
        )

        // Minimal, translucent, cutout-safe floating HUD overlay
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 6.dp, vertical = 4.dp)
        ) {
            val sheetMaxHeight = (maxHeight * 0.33f).coerceAtLeast(136.dp)
            val cardBottomPadding = if (isBottomBarOpen) 56.dp else 4.dp
            val cardMaxHeight = (maxHeight * 0.32f).coerceAtLeast(124.dp)

            // TOP: Translucent icon+number pills ONLY (resources, pop, idle workers, status icon, speed, sound, pause)
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TopResourceHud(
                    gameState = gameState,
                    popUsed = popUsed,
                    idleWorkersCount = idleWorkersCount,
                    storageCap = storageCap,
                    outsideMilitaryCount = outsideCount,
                    peaceCooldownSec = peaceCooldownSec,
                    simSpeed = uiState.simSpeed,
                    isPaused = uiState.isPaused,
                    onIdleWorkersClick = { viewModel.selectNextIdleWorker() },
                    autoWorkEnabled = gameState.autoWorkEnabled,
                    onToggleAutoWork = { viewModel.toggleAutoWork() },
                    onDeclareWar = { viewModel.declareWar() },
                    onRequestPeace = { viewModel.requestPeace() },
                    onToggleSpeed = {
                        val next = when (uiState.simSpeed) {
                            1.0f -> 1.5f
                            1.5f -> 2.0f
                            else -> 1.0f
                        }
                        viewModel.setSimSpeed(next)
                    },
                    onToggleSound = { viewModel.toggleSound() },
                    onPause = { viewModel.togglePause() }
                )

                if (uiState.commandMode != CommandMode.NORMAL) {
                    CommandModeBanner(uiState.commandMode) { viewModel.cancelCommandMode() }
                }

                // Compact translucent toast pill
                AnimatedVisibility(visible = uiState.toastAr != null && uiState.activePanel == ActivePanel.NONE) {
                    uiState.toastAr?.let { msg ->
                        Surface(
                            onClick = { viewModel.dismissToast() },
                            color = Color(0x99101412),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(0.8.dp, BronzeBevel.copy(alpha = 0.65f))
                        ) {
                            Text(
                                msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = BrightGold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // TOP-START: Floating attack alert icon jumping directly to active attack location
            val hasBattleTarget = activeAttackCount > 0 || gameState.activeBattlePoints.isNotEmpty()
            AnimatedVisibility(
                visible = hasBattleTarget && uiState.activePanel == ActivePanel.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(top = 48.dp, start = 2.dp)
            ) {
                Surface(
                    onClick = { viewModel.jumpToActiveAttack() },
                    color = CrimsonEnemy.copy(alpha = 0.88f),
                    shape = CircleShape,
                    border = BorderStroke(1.5.dp, BrightGold),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("attack_alert_jump_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.NotificationsActive,
                            contentDescription = "انتقال إلى موقع الهجوم",
                            tint = BrightGold,
                            modifier = Modifier.size(18.dp)
                        )
                        if (activeAttackCount > 0) {
                            Text(
                                "$activeAttackCount",
                                style = MaterialTheme.typography.labelSmall,
                                color = ParchmentText,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // BOTTOM-START (above toggle): Saved army groups 1..3 (tap to save/select/focus, long-press to overwrite/clear)
            if (uiState.activePanel == ActivePanel.NONE) {
                val aliveMilitaryIds = remember(gameState.units) {
                    gameState.units
                        .filter { it.faction == Faction.PLAYER && it.type.isMilitary && it.hp > 0f }
                        .map { it.id }
                        .toSet()
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = 50.dp),
                    verticalArrangement = Arrangement.spacedBy((-8).dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    listOf(1, 2, 3).forEach { slot ->
                        val groupIds = gameState.armyGroups
                            .find { it.slot == slot }
                            ?.unitIds
                            ?.filter { it in aliveMilitaryIds }
                            .orEmpty()
                        val populated = groupIds.isNotEmpty()
                        val isGroupSelected = populated && uiState.selectedUnitIds == groupIds.toSet()
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .clip(CircleShape)
                                .combinedClickable(
                                    onClick = { viewModel.handleArmyGroupTap(slot) },
                                    onLongClick = { viewModel.saveArmyGroup(slot) }
                                )
                                .testTag("army_group_btn_$slot"),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                color = when {
                                    isGroupSelected -> RoyalGold.copy(alpha = 0.52f)
                                    populated -> Color(0x4A101412)
                                    else -> Color(0x28101412)
                                },
                                shape = CircleShape,
                                border = BorderStroke(
                                    width = if (isGroupSelected) 1.0.dp else 0.75.dp,
                                    color = when {
                                        isGroupSelected -> BrightGold.copy(alpha = 0.85f)
                                        populated -> BrightGold.copy(alpha = 0.52f)
                                        else -> Color(0x38D9C6A0)
                                    }
                                ),
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = if (populated) "$slot·${groupIds.size}" else "$slot",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = when {
                                            isGroupSelected -> ObsidianSolid
                                            populated -> BrightGold.copy(alpha = 0.82f)
                                            else -> ParchmentText.copy(alpha = 0.52f)
                                        },
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // BOTTOM-START: Single toggle icon + collapsible icon-only command bar (auto-hides after 6s)
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = Color(0x88101412),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, if (isBottomBarOpen) BrightGold else Color(0x66D9C6A0))
                ) {
                    IconButton(
                        onClick = {
                            isBottomBarOpen = !isBottomBarOpen
                            if (isBottomBarOpen) bottomBarTick++
                        },
                        modifier = Modifier.testTag("bottom_bar_toggle_btn")
                    ) {
                        Icon(
                            imageVector = if (isBottomBarOpen) Icons.Default.Close else Icons.Default.Apps,
                            contentDescription = if (isBottomBarOpen) "إخفاء الشريط" else "إظهار الأدوات",
                            tint = BrightGold,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isBottomBarOpen,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    BottomCommandBar(
                        onOpenBuild = { viewModel.setPanel(ActivePanel.BUILD) },
                        onPlantTree = { viewModel.setCommandMode(CommandMode.PLANT_TREE) },
                        onOpenSettlements = { viewModel.setPanel(ActivePanel.SETTLEMENTS) },
                        onToggleMinimap = { showMinimap = !showMinimap },
                        onOpenWarOverview = { viewModel.setPanel(ActivePanel.WAR_OVERVIEW) },
                        activeAlertsCount = activeAlertsCount,
                        onOpenResearch = { viewModel.setPanel(ActivePanel.RESEARCH) },
                        onOpenRoc = { viewModel.setPanel(ActivePanel.ROC) },
                        onSelectAllMilitary = { viewModel.selectAllMilitary() },
                        onSelectAllWorkers = { viewModel.selectAllWorkers() },
                        onFocusRoc = { viewModel.focusRoc() },
                        onOpenMenu = { viewModel.setPanel(ActivePanel.PAUSE) },
                        onInteraction = { bottomBarTick++ }
                    )
                }
            }

            // BOTTOM-END: Minimap shown ONLY when toggled via its icon
            AnimatedVisibility(
                visible = showMinimap && uiState.activePanel == ActivePanel.NONE,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 2.dp)
            ) {
                MinimapPanel(
                    gameState = gameState,
                    chunkManager = worldManager.chunkManager,
                    camera = uiState.camera,
                    onJump = { wx, wy -> viewModel.jumpCameraTo(wx, wy) },
                    onClose = { showMinimap = false }
                )
            }

            // Contextual Selection Card (compact bottom-anchored sheet <= 1/3 screen height)
            if (uiState.activePanel == ActivePanel.NONE && !showMinimap) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = cardBottomPadding, start = 48.dp, end = 4.dp)
                        .fillMaxWidth()
                        .widthIn(max = 600.dp)
                        .heightIn(max = cardMaxHeight)
                ) {
                    when {
                        selectedBuilding != null -> BuildingSelectionCard(
                            building = selectedBuilding,
                            gameState = gameState,
                            storageCapPerResource = storageCap,
                            onTrain = { uType -> viewModel.trainUnit(selectedBuilding.id, uType) },
                            onUpgrade = { viewModel.upgradeBuilding(selectedBuilding.id) },
                            onAssignFarmer = { viewModel.autoAssignWorkerToFarm(selectedBuilding.id) },
                            onRepair = { viewModel.repairBuildingWithWorker(selectedBuilding.id) },
                            onOpenRocPanel = { viewModel.setPanel(ActivePanel.ROC) },
                            onSetRallyPoint = { viewModel.startRallyPointPlacement(selectedBuilding.id) },
                            onClearRallyPoint = { viewModel.clearRallyPoint(selectedBuilding.id) },
                            onInvadeSettlement = { stlId -> viewModel.invadeSettlement(stlId) },
                            onClose = { viewModel.clearSelection() }
                        )
                        selectedResourceNode != null -> ResourceSiteInfoCard(
                            node = selectedResourceNode,
                            siteNameAr = worldManager.resourceManager.siteNameAr(selectedResourceNode),
                            assignedWorkers = worldManager.resourceManager.assignedWorkersCount(gameState, selectedResourceNode.id),
                            insideOwnedTerritory = gameState.playerKingdom.containsPoint(
                                selectedResourceNode.tileX + 0.5f,
                                selectedResourceNode.tileY + 0.5f
                            ),
                            gameState = gameState,
                            onUpgrade = { viewModel.upgradeResourceSite(selectedResourceNode.id) },
                            onAssignWorker = { viewModel.assignIdleWorkerToSite(selectedResourceNode.id) },
                            onPlantTree = { viewModel.setCommandMode(CommandMode.PLANT_TREE) },
                            onClose = { viewModel.clearSelection() }
                        )
                        uiState.selectedRoc -> {
                            val exploring = gameState.playerRoc.autoExplore
                            Surface(
                                color = Color(0xC6101412),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BrightGold.copy(alpha = 0.8f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(2.dp)
                                    .testTag("roc_quick_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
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
                                            val previewRoc = if (LocalInspectionMode.current) painterResource(R.drawable.mythical_roc_unit_1798409352214) else null
                                            AsyncImage(
                                                model = R.drawable.mythical_roc_unit_1798409352214,
                                                contentDescription = "طائر الرخ",
                                                placeholder = previewRoc,
                                                error = previewRoc,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.size(40.dp).clip(CircleShape)
                                            )
                                            Text(
                                                "طائر الرخ" + if (exploring) " • استكشاف" else "",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = BrightGold
                                            )
                                        }
                                        IconButton(
                                            onClick = { viewModel.clearSelection() },
                                            modifier = Modifier.testTag("roc_quick_close_btn")
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Button(
                                            onClick = { viewModel.toggleRocAutoExplore() },
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (exploring) EmeraldPeace else RoyalGold,
                                                contentColor = ObsidianSolid
                                            ),
                                            modifier = Modifier.height(48.dp).testTag("roc_quick_auto_explore_btn")
                                        ) {
                                            Text(
                                                if (exploring) "إيقاف" else "استكشاف",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Button(
                                            onClick = { viewModel.setCommandMode(CommandMode.SET_ROC_DESTINATION) },
                                            modifier = Modifier.height(48.dp).testTag("roc_quick_move_btn")
                                        ) { Text("توجيه", style = MaterialTheme.typography.labelSmall) }
                                        Button(
                                            onClick = { viewModel.setPanel(ActivePanel.ROC) },
                                            modifier = Modifier.height(48.dp).testTag("roc_quick_open_panel_btn")
                                        ) { Text("الأوامر", style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                        uiState.selectedUnitIds.isNotEmpty() -> {
                            val selectedUnits = remember(uiState.selectedUnitIds, gameState.units) {
                                gameState.units.filter { it.id in uiState.selectedUnitIds }
                            }
                            val hasMilitary = remember(selectedUnits) { selectedUnits.any { it.type.isMilitary } }
                            val leadUnit = selectedUnits.firstOrNull()
                            Surface(
                                color = Color(0xC6101412),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.2.dp, BronzeBevel.copy(alpha = 0.78f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(2.dp)
                                    .testTag("unit_selection_card")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            if (leadUnit != null) {
                                                UnitPortrait(unitType = leadUnit.type, faction = leadUnit.faction, size = 40.dp)
                                            }
                                            Column {
                                                Text(
                                                    "${uiState.selectedUnitIds.size} وحدة",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = BrightGold
                                                )
                                                if (leadUnit != null) {
                                                    Text(
                                                        "${leadUnit.type.labelAr} • ${leadUnit.hp.toInt()}/${leadUnit.maxHp.toInt()}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ParchmentText
                                                    )
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = { viewModel.clearSelection() },
                                            modifier = Modifier.testTag("unit_card_close_btn")
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    if (!hasMilitary) {
                                        Button(
                                            onClick = { viewModel.orderStop() },
                                            modifier = Modifier.height(48.dp).testTag("cmd_worker_stop_btn")
                                        ) { Text("إيقاف", style = MaterialTheme.typography.labelSmall) }
                                    } else {
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Button(
                                                onClick = { viewModel.setCommandMode(CommandMode.ORDER_GROUP_ATTACK) },
                                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                                modifier = Modifier.height(48.dp).testTag("cmd_group_attack_btn")
                                            ) { Text("هجوم", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.setCommandMode(CommandMode.ORDER_ATTACK_MOVE) },
                                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy.copy(alpha = 0.85f), contentColor = ParchmentText),
                                                modifier = Modifier.height(48.dp).testTag("cmd_attack_move_btn")
                                            ) { Text("تحرك وهجوم", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.orderHoldPosition() },
                                                modifier = Modifier.height(48.dp).testTag("cmd_hold_position_btn")
                                            ) { Text("ثبات", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.orderStop() },
                                                modifier = Modifier.height(48.dp).testTag("cmd_stop_btn")
                                            ) { Text("إيقاف", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.setCommandMode(CommandMode.ORDER_GUARD_LOCATION) },
                                                modifier = Modifier.height(48.dp).testTag("cmd_guard_location_btn")
                                            ) { Text("حراسة", style = MaterialTheme.typography.labelSmall) }
                                        }
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Button(
                                                onClick = { viewModel.orderAttackPriority(AttackPriority.TOWERS) },
                                                modifier = Modifier.height(48.dp).testTag("cmd_priority_towers_btn")
                                            ) { Text("الأبراج", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.orderAttackPriority(AttackPriority.ECONOMIC) },
                                                modifier = Modifier.height(48.dp).testTag("cmd_priority_economic_btn")
                                            ) { Text("الاقتصاد", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.requestReinforcements() },
                                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid),
                                                modifier = Modifier.height(48.dp).testTag("cmd_reinforcements_btn")
                                            ) { Text("تعزيزات", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.orderRetreat() },
                                                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                                                modifier = Modifier.height(48.dp).testTag("cmd_retreat_btn")
                                            ) { Text("انسحاب", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.recallAndReloadIntoRoc() },
                                                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                                                modifier = Modifier.height(48.dp).testTag("cmd_reload_roc_btn")
                                            ) { Text("للرخ", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // BOTTOM-ANCHORED COMPACT PANELS (never > 1/3 screen height, dismissed by tapping the map)
            if (uiState.activePanel != ActivePanel.NONE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 2.dp)
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .heightIn(max = sheetMaxHeight)
                ) {
                    when (uiState.activePanel) {
                        ActivePanel.BUILD -> BuildMenuPanel(
                            gameState = gameState,
                            onSelectBuilding = { viewModel.startBuildingPlacement(it) },
                            onClose = { viewModel.setPanel(ActivePanel.NONE) }
                        )
                        ActivePanel.RESEARCH -> ResearchMenuPanel(
                            gameState = gameState,
                            onResearch = { viewModel.performResearch(it) },
                            onClose = { viewModel.setPanel(ActivePanel.NONE) }
                        )
                        ActivePanel.ROC -> RocCommandPanel(
                            gameState = gameState,
                            onClose = { viewModel.setPanel(ActivePanel.NONE) },
                            onLoadAll = { viewModel.loadArmyIntoRoc() },
                            onLoadType = { viewModel.loadArmyIntoRoc(it) },
                            onSetCommandMode = { viewModel.setCommandMode(it) },
                            onUnloadHere = { viewModel.unloadRocAtPosition() },
                            onRecallAll = { viewModel.recallArmyAndRoc() },
                            onSetPriority = { viewModel.setRocPriority(it) },
                            onSetWaveSize = { viewModel.setRocWaveSize(it) },
                            onUpgradeRoc = { viewModel.performResearch(it) },
                            onToggleAutoExplore = { viewModel.toggleRocAutoExplore() }
                        )
                        ActivePanel.PAUSE -> PauseMenuPanel(
                            onResume = { viewModel.setPanel(ActivePanel.NONE) },
                            onOpenSaveLoad = { viewModel.setPanel(ActivePanel.SAVE_LOAD) },
                            onOpenSettings = { viewModel.setPanel(ActivePanel.SETTINGS) },
                            onReturnMainMenu = { viewModel.returnToMenu() }
                        )
                        ActivePanel.SAVE_LOAD -> SaveLoadPanel(
                            slots = saveSlots,
                            inGame = true,
                            onSave = { id, title -> viewModel.saveGame(id, title) },
                            onLoad = { viewModel.loadSlot(it) },
                            onDelete = { viewModel.deleteSlot(it) },
                            onClose = { viewModel.setPanel(ActivePanel.NONE) }
                        )
                        ActivePanel.SETTINGS -> SettingsPanel(
                            settings = gameState.settings,
                            onChange = { viewModel.updateGraphicsSettings(it) },
                            onClose = { viewModel.setPanel(ActivePanel.NONE) }
                        )
                        ActivePanel.SETTLEMENTS -> SettlementsOverviewPanel(
                            gameState = gameState,
                            onFocusSettlement = { x, y ->
                                viewModel.jumpCameraTo(x, y)
                                viewModel.setPanel(ActivePanel.NONE)
                            },
                            onInvadeSettlement = { stlId -> viewModel.invadeSettlement(stlId) },
                            onFoundNewSettlement = { viewModel.startFoundSettlement() },
                            onClose = { viewModel.setPanel(ActivePanel.NONE) }
                        )
                        ActivePanel.WAR_OVERVIEW -> WarOverviewPanel(
                            gameState = gameState,
                            onDeclareWar = { viewModel.declareWarAgainstKingdom(it) },
                            onNegotiatePeace = { viewModel.negotiatePeaceWithKingdom(it) },
                            onCeasefire = { viewModel.establishCeasefireWithKingdom(it) },
                            onFormAlliance = { allyId, enemyId -> viewModel.formAllianceWithKingdom(allyId, enemyId) },
                            onFocusPoint = { x, y ->
                                viewModel.jumpCameraTo(x, y)
                                viewModel.setPanel(ActivePanel.NONE)
                            },
                            onFocusAlert = { viewModel.focusAlert(it) },
                            onClose = { viewModel.setPanel(ActivePanel.NONE) }
                        )
                        ActivePanel.NONE -> Unit
                    }
                }
            }

            // Pre-deployment Arabic War Warning Confirmation Dialog (compact translucent side/center card)
            if (uiState.pendingWarWarning != null) {
                Surface(
                    color = Color(0xD9141010),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.6.dp, CrimsonEnemy),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 320.dp)
                        .padding(10.dp)
                        .testTag("war_deployment_warning_dialog")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "تحذير الحرب",
                                style = MaterialTheme.typography.titleMedium,
                                color = BrightGold,
                                fontWeight = FontWeight.Bold
                            )
                            IconButton(onClick = { viewModel.cancelPendingDeployment() }) {
                                Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText, modifier = Modifier.size(18.dp))
                            }
                        }
                        Text(
                            "خروج الجيش يعطّل حماية السلام ويعرّض مملكتك للهجوم.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ParchmentText
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { viewModel.cancelPendingDeployment() },
                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("cancel_war_deploy_btn")
                            ) {
                                Text("إلغاء", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { viewModel.confirmPendingDeployment() },
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("confirm_war_deploy_btn")
                            ) {
                                Text("متابعة", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Victory / Defeat Overlay
            if (gameState.outcome != MatchOutcome.ONGOING) {
                Surface(
                    color = Color(0xD9101412),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.6.dp, if (gameState.outcome == MatchOutcome.VICTORY) EmeraldPeace else CrimsonEnemy),
                    modifier = Modifier.align(Alignment.Center).widthIn(max = 320.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            if (gameState.outcome == MatchOutcome.VICTORY) "انتصار عظيم!" else "سقطت المملكة",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (gameState.outcome == MatchOutcome.VICTORY) EmeraldPeace else CrimsonEnemy
                        )
                        Text(gameState.statusMessageAr, style = MaterialTheme.typography.bodySmall, color = ParchmentText)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { viewModel.startNewGame(gameState.difficulty) },
                                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                                modifier = Modifier.height(48.dp)
                            ) { Text("جديدة") }
                            Button(onClick = { viewModel.returnToMenu() }, modifier = Modifier.height(48.dp)) { Text("القائمة") }
                        }
                    }
                }
            }
        }
    }
}
