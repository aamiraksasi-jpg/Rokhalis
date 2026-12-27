package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.example.game.config.GameConfig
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
import com.example.ui.components.IdleWorkersButton
import com.example.ui.components.MinimapPanel
import com.example.ui.components.PauseMenuPanel
import com.example.ui.components.ResearchMenuPanel
import com.example.ui.components.ResourceSiteInfoCard
import com.example.ui.components.RocCommandPanel
import com.example.ui.components.SaveLoadPanel
import com.example.ui.components.SettingsPanel
import com.example.ui.components.SettlementsOverviewPanel
import com.example.ui.components.TopResourceHud
import com.example.ui.components.WorldCanvas
import com.example.ui.components.renderers.UnitPortrait
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeBevel
import com.example.ui.theme.BronzeEdge
import com.example.ui.theme.CarvedStoneDark
import com.example.ui.theme.CarvedStoneMid
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.FogUnexplored
import com.example.ui.theme.ObsidianPanel
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold

@Composable
fun GameScreen(
    uiState: HudUiState,
    worldManager: WorldManager,
    saveSlots: List<SaveSlotEntity>,
    viewModel: GameViewModel
) {
    val gameState = uiState.gameState ?: return
    val popUsed = worldManager.buildingManager.populationUsed(gameState, Faction.PLAYER)
    val storageCap = worldManager.resourceManager.storageCapacityPerResource(gameState, Faction.PLAYER)
    val idleWorkersCount = worldManager.unitManager.getIdleWorkers(gameState, Faction.PLAYER).size
    val outsideCount = worldManager.peaceWarManager.countDeployedUnitsOutside(gameState, Faction.PLAYER)
    val peaceCooldownSec = worldManager.peaceWarManager.remainingPeaceCooldownSec(gameState, Faction.PLAYER).toInt()
    val selectedBuilding = gameState.buildings.find { it.id == uiState.selectedBuildingId }
    val selectedResourceNode = uiState.selectedResourceNodeId?.let { id ->
        gameState.resourceNodes.find { it.id == id }
    }

    BackHandler {
        when {
            uiState.pendingWarWarning != null -> viewModel.cancelPendingDeployment()
            uiState.commandMode != CommandMode.NORMAL -> viewModel.cancelCommandMode()
            uiState.activePanel != ActivePanel.NONE -> viewModel.setPanel(ActivePanel.NONE)
            else -> viewModel.togglePause()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FogUnexplored)
    ) {
        // Fullscreen interactive RTS World Canvas (fills 100% edge-to-edge behind cutouts & transient bars)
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
            onTapWorld = { wx, wy -> viewModel.handleWorldTap(wx, wy) },
            onLongPressWorld = { wx, wy -> viewModel.handleWorldLongPress(wx, wy) }
        )

        // Display-cutout-safe adaptive HUD overlay (no reflow when system bars appear transiently on edge swipe)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            val isPortrait = maxHeight >= maxWidth
            val isCompactHeight = maxHeight < 420.dp
            val minimapReservedEnd = if (isPortrait) 0.dp else 140.dp
            val cardBottomPadding = if (isPortrait) 64.dp else 56.dp
            val cardMaxHeight = (maxHeight - if (isCompactHeight) 122.dp else 142.dp).coerceAtLeast(130.dp)
            val modalMaxHeight = (maxHeight - 16.dp).coerceAtLeast(200.dp)

            // TOP: Compact single-row Resource bar + Idle Workers button in landscape
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isPortrait) {
                    TopResourceHud(
                        gameState = gameState,
                        popUsed = popUsed,
                        storageCap = storageCap,
                        outsideMilitaryCount = outsideCount,
                        peaceCooldownSec = peaceCooldownSec,
                        simSpeed = uiState.simSpeed,
                        isPaused = uiState.isPaused,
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
                    IdleWorkersButton(
                        idleCount = idleWorkersCount,
                        onClick = { viewModel.selectNextIdleWorker() },
                        modifier = Modifier.align(Alignment.Start)
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TopResourceHud(
                            gameState = gameState,
                            popUsed = popUsed,
                            storageCap = storageCap,
                            outsideMilitaryCount = outsideCount,
                            peaceCooldownSec = peaceCooldownSec,
                            simSpeed = uiState.simSpeed,
                            isPaused = uiState.isPaused,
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
                            onPause = { viewModel.togglePause() },
                            modifier = Modifier.weight(1f)
                        )
                        IdleWorkersButton(
                            idleCount = idleWorkersCount,
                            onClick = { viewModel.selectNextIdleWorker() }
                        )
                    }
                }

                // Active command mode instruction banner
                if (uiState.commandMode != CommandMode.NORMAL) {
                    CommandModeBanner(uiState.commandMode) { viewModel.cancelCommandMode() }
                }

                // Clear vulnerability / returning-to-peace / enemy-exposed status banners
                if (gameState.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.WAR && !gameState.playerKingdom.defeated) {
                    Surface(
                        color = com.example.ui.theme.CrimsonEnemy.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.2.dp, BrightGold),
                        modifier = Modifier.testTag("kingdom_vulnerable_banner")
                    ) {
                        Text(
                            "تحذير: مملكتك مكشوفة للغزو والهجوم حتى يعود جيشك ويستقر الوضع",
                            style = MaterialTheme.typography.labelSmall,
                            color = com.example.ui.theme.ParchmentText,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                } else if (gameState.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.RETURNING_TO_PEACE && !gameState.playerKingdom.defeated) {
                    val details = buildList {
                        if (outsideCount > 0) add("قوات بالخارج: $outsideCount")
                        if (peaceCooldownSec > 0) add("مهلة السلام: ${peaceCooldownSec}ث")
                    }.joinToString(" • ")
                    Surface(
                        color = com.example.ui.theme.AmberReturning.copy(alpha = 0.94f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.2.dp, CarvedStoneDark),
                        modifier = Modifier.testTag("kingdom_returning_banner")
                    ) {
                        Text(
                            if (details.isNotEmpty()) "عودة للحماية ($details) — تجنّب القتال لاستعادة السلام"
                            else "عودة للحماية: انتظر هدوء القتال لاستعادة السلام الكامل",
                            style = MaterialTheme.typography.labelSmall,
                            color = CarvedStoneDark,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                } else if (
                    gameState.enemyKingdom.peaceWarState == com.example.game.model.PeaceWarState.WAR &&
                    !gameState.enemyKingdom.defeated &&
                    gameState.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.PEACE
                ) {
                    Surface(
                        color = com.example.ui.theme.AmberReturning.copy(alpha = 0.92f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.2.dp, CarvedStoneDark),
                        modifier = Modifier.testTag("enemy_exposed_banner")
                    ) {
                        Text(
                            "المملكة المعادية مكشوفة الآن بسبب خروج جيشها!",
                            style = MaterialTheme.typography.labelSmall,
                            color = CarvedStoneDark,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }

                // Active tappable early-warning alert banner (tapping locates threat on map)
                val latestActiveAlert = gameState.warAlerts.firstOrNull { it.isActive }
                if (latestActiveAlert != null && uiState.activePanel == ActivePanel.NONE) {
                    com.example.ui.components.ActiveAlertBanner(
                        alert = latestActiveAlert,
                        onLocate = { viewModel.focusAlert(latestActiveAlert.id) },
                        onOpenOverview = { viewModel.setPanel(ActivePanel.WAR_OVERVIEW) }
                    )
                }

                // Live status toast pill
                AnimatedVisibility(visible = uiState.toastAr != null && uiState.activePanel == ActivePanel.NONE) {
                    uiState.toastAr?.let { msg ->
                        Surface(
                            onClick = { viewModel.dismissToast() },
                            color = CarvedStoneDark.copy(alpha = 0.94f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.2.dp, BronzeBevel.copy(alpha = 0.8f))
                        ) {
                            Text(
                                msg,
                                style = MaterialTheme.typography.labelSmall,
                                color = BrightGold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Quick Settlement switcher pills (appear once player founds external settlements)
                if (gameState.playerKingdom.settlements.isNotEmpty() && uiState.activePanel == ActivePanel.NONE) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.Start)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        gameState.playerKingdom.settlements.forEach { s ->
                            val isSelected = s.id == uiState.selectedSettlementId
                            Surface(
                                onClick = { viewModel.focusSettlement(s.id) },
                                color = if (isSelected) CarvedStoneMid else CarvedStoneDark.copy(alpha = 0.90f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.2.dp, if (isSelected) BrightGold else BronzeEdge),
                                modifier = Modifier.height(48.dp).testTag("settlement_chip_${s.id}")
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                                    Text(s.nameAr, style = MaterialTheme.typography.labelSmall, color = if (isSelected) BrightGold else ParchmentText)
                                }
                            }
                        }
                    }
                }
            }

            // BOTTOM-END: Interactive Minimap (compact on short landscape screens, lifted on portrait)
            MinimapPanel(
                gameState = gameState,
                chunkManager = worldManager.chunkManager,
                camera = uiState.camera,
                onJump = { wx, wy -> viewModel.jumpCameraTo(wx, wy) },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = if (isPortrait) 64.dp else 0.dp)
            )

            // BOTTOM-CENTER / BOTTOM-START: Quick one-handed RTS Command Bar (never overlaps Minimap)
            BottomCommandBar(
                onOpenBuild = { viewModel.setPanel(ActivePanel.BUILD) },
                onPlantTree = { viewModel.setCommandMode(CommandMode.PLANT_TREE) },
                onOpenSettlements = { viewModel.setPanel(ActivePanel.SETTLEMENTS) },
                onOpenWarOverview = { viewModel.setPanel(ActivePanel.WAR_OVERVIEW) },
                activeAlertsCount = gameState.warAlerts.count { it.isActive },
                onOpenResearch = { viewModel.setPanel(ActivePanel.RESEARCH) },
                onOpenRoc = { viewModel.setPanel(ActivePanel.ROC) },
                onSelectAllMilitary = { viewModel.selectAllMilitary() },
                onSelectAllWorkers = { viewModel.selectAllWorkers() },
                onFocusRoc = { viewModel.focusRoc() },
                onOpenMenu = { viewModel.setPanel(ActivePanel.PAUSE) },
                modifier = Modifier
                    .align(if (isPortrait) Alignment.BottomCenter else Alignment.BottomStart)
                    .padding(end = minimapReservedEnd)
            )

            // BOTTOM-START (lifted cleanly above command bar): Contextual Selection Card
            if (uiState.activePanel == ActivePanel.NONE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(bottom = cardBottomPadding)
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
                                color = ObsidianPanel,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BrightGold),
                                modifier = Modifier
                                    .widthIn(max = 350.dp)
                                    .padding(4.dp)
                                    .testTag("roc_quick_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        "طائر الرخ الأسطوري" + if (exploring) " • يستكشف تلقائياً" else "",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = BrightGold
                                    )
                                    Row(
                                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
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
                                                if (exploring) "إيقاف الاستكشاف" else "استكشاف تلقائي",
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
                            val selectedUnits = gameState.units.filter { it.id in uiState.selectedUnitIds }
                            val hasMilitary = selectedUnits.any { it.type.isMilitary }
                            val leadUnit = selectedUnits.firstOrNull()
                            Surface(
                                color = CarvedStoneDark.copy(alpha = 0.96f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.8.dp, BronzeBevel),
                                modifier = Modifier
                                    .widthIn(max = 365.dp)
                                    .padding(4.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .padding(8.dp)
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (leadUnit != null) {
                                            UnitPortrait(unitType = leadUnit.type, faction = leadUnit.faction, size = 46.dp)
                                        }
                                        Column {
                                            Text(
                                                "المحدد: ${uiState.selectedUnitIds.size} وحدة" + if (hasMilitary) " (أوامر عسكرية)" else " (عمال)",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = BrightGold
                                            )
                                            if (leadUnit != null) {
                                                Text(
                                                    "${leadUnit.type.labelAr} • الصحة ${leadUnit.hp.toInt()}/${leadUnit.maxHp.toInt()}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ParchmentText
                                                )
                                            }
                                        }
                                    }
                                    if (!hasMilitary) {
                                        Text(
                                            "انقر على الأرض للتحرك، المورد للجمع، أو مبنى متضرر للإصلاح",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ParchmentText
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(
                                                onClick = { viewModel.orderStop() },
                                                modifier = Modifier.height(48.dp).testTag("cmd_worker_stop_btn")
                                            ) { Text("إيقاف", style = MaterialTheme.typography.labelSmall) }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Button(
                                                onClick = { viewModel.setCommandMode(CommandMode.ORDER_GROUP_ATTACK) },
                                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                                modifier = Modifier.height(48.dp).testTag("cmd_group_attack_btn")
                                            ) { Text("هجوم جماعي", style = MaterialTheme.typography.labelSmall) }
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
                                            ) { Text("حراسة موقع", style = MaterialTheme.typography.labelSmall) }
                                        }
                                        Row(
                                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Button(
                                                onClick = { viewModel.orderAttackPriority(AttackPriority.TOWERS) },
                                                modifier = Modifier.height(48.dp).testTag("cmd_priority_towers_btn")
                                            ) { Text("أولوية الأبراج", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.orderAttackPriority(AttackPriority.ECONOMIC) },
                                                modifier = Modifier.height(48.dp).testTag("cmd_priority_economic_btn")
                                            ) { Text("أولوية الاقتصاد", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.requestReinforcements() },
                                                colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid),
                                                modifier = Modifier.height(48.dp).testTag("cmd_reinforcements_btn")
                                            ) { Text("طلب تعزيزات", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.orderRetreat() },
                                                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                                                modifier = Modifier.height(48.dp).testTag("cmd_retreat_btn")
                                            ) { Text("انسحاب", style = MaterialTheme.typography.labelSmall) }
                                            Button(
                                                onClick = { viewModel.recallAndReloadIntoRoc() },
                                                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                                                modifier = Modifier.height(48.dp).testTag("cmd_reload_roc_btn")
                                            ) { Text("تحميل بالرخ", style = MaterialTheme.typography.labelSmall) }
                                        }
                                        Text(
                                            "انقر مباشرة على عدو لتنفيذ هجوم مباشر، أو على الأرض للتحرك",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ParchmentText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // CENTER MODAL PANELS (Build / Research / Roc Command / Pause / Save-Load / Settings)
            if (uiState.activePanel != ActivePanel.NONE) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .heightIn(max = modalMaxHeight)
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
                        ActivePanel.WAR_OVERVIEW -> com.example.ui.components.WarOverviewPanel(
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

            // Pre-deployment Arabic War Warning Confirmation Dialog
            if (uiState.pendingWarWarning != null) {
                Surface(
                    color = CarvedStoneDark.copy(alpha = 0.98f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(2.2.dp, CrimsonEnemy),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .widthIn(max = 420.dp)
                        .padding(12.dp)
                        .testTag("war_deployment_warning_dialog")
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "تحذير: خروج الجيش يفعّل حالة الحرب",
                            style = MaterialTheme.typography.titleMedium,
                            color = BrightGold,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "إرسال أي وحدة عسكرية خارج حدود مملكتك أو مستوطناتك سيُعطّل حماية السلام فوراً ويُعرّض مملكتك الرئيسية للغزو والهجوم حتى تعود جميع القوات وينتهي القتال وتنقضي مهلة السلام.",
                            style = MaterialTheme.typography.bodySmall,
                            color = ParchmentText
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                Text("إلغاء (البقاء في السلام)", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                onClick = { viewModel.confirmPendingDeployment() },
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("confirm_war_deploy_btn")
                            ) {
                                Text("متابعة وإرسال القوات", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Victory / Defeat Overlay
            if (gameState.outcome != MatchOutcome.ONGOING) {
                Surface(
                    color = ObsidianPanel,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(2.dp, if (gameState.outcome == MatchOutcome.VICTORY) EmeraldPeace else CrimsonEnemy),
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            if (gameState.outcome == MatchOutcome.VICTORY) "انتصار عظيم!" else "سقطت المملكة",
                            style = MaterialTheme.typography.displayLarge,
                            color = if (gameState.outcome == MatchOutcome.VICTORY) EmeraldPeace else CrimsonEnemy
                        )
                        Text(gameState.statusMessageAr, style = MaterialTheme.typography.bodyMedium, color = ParchmentText)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { viewModel.startNewGame(gameState.difficulty) },
                                colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid)
                            ) { Text("معركة جديدة") }
                            Button(onClick = { viewModel.returnToMenu() }) { Text("القائمة الرئيسية") }
                        }
                    }
                }
            }
        }
    }
}
