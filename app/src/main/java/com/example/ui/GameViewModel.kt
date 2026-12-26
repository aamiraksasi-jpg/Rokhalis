package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.game.audio.GameSoundManager
import com.example.game.audio.RtsSound
import com.example.game.config.GameConfig
import com.example.game.data.SaveManager
import com.example.game.data.SaveSlotEntity
import com.example.game.engine.RocManager
import com.example.game.engine.WorldManager
import com.example.game.model.AttackPriority
import com.example.game.model.BuildingType
import com.example.game.model.CommandMode
import com.example.game.model.Faction
import com.example.game.model.GameDifficulty
import com.example.game.model.GameState
import com.example.game.model.GraphicsSettings
import com.example.game.model.ResearchType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.hypot

enum class AppScreen {
    MENU,
    GAME
}

enum class ActivePanel {
    NONE,
    BUILD,
    RESEARCH,
    ROC,
    PAUSE,
    SAVE_LOAD,
    SETTINGS
}

data class CameraState(
    val centerX: Float = 18f,
    val centerY: Float = 40f,
    val zoom: Float = 1.0f
)

sealed class PendingDeploymentAction {
    data class Move(val unitIds: Set<String>, val x: Float, val y: Float) : PendingDeploymentAction()
    data class AttackMove(val unitIds: Set<String>, val x: Float, val y: Float) : PendingDeploymentAction()
    data class Guard(val unitIds: Set<String>, val x: Float, val y: Float) : PendingDeploymentAction()
    data class AttackEntity(val unitIds: Set<String>, val targetId: String, val x: Float, val y: Float) : PendingDeploymentAction()
    data class GroupAttackEntity(val unitIds: Set<String>, val targetId: String, val x: Float, val y: Float) : PendingDeploymentAction()
    data class Reinforcements(val destX: Float, val destY: Float, val excludeIds: Set<String>) : PendingDeploymentAction()
    data class RocDeploy(val x: Float, val y: Float, val targetBuildingId: String?) : PendingDeploymentAction()
}

data class HudUiState(
    val screen: AppScreen = AppScreen.MENU,
    val isPaused: Boolean = false,
    val selectedDifficulty: GameDifficulty = GameDifficulty.NORMAL,
    val gameState: GameState? = null,
    val camera: CameraState = CameraState(),
    val selectedUnitIds: Set<String> = emptySet(),
    val selectedBuildingId: String? = null,
    val selectedResourceNodeId: String? = null,
    val selectedSettlementId: String? = null,
    val selectedRoc: Boolean = false,
    val idleWorkerCycleIndex: Int = 0,
    val commandMode: CommandMode = CommandMode.NORMAL,
    val pendingBuildingType: BuildingType? = null,
    val pendingWarWarning: PendingDeploymentAction? = null,
    val activePanel: ActivePanel = ActivePanel.NONE,
    val toastAr: String? = null,
    val simSpeed: Float = 1.0f
)

class GameViewModel(application: Application) : AndroidViewModel(application) {

    val worldManager = WorldManager()
    val soundManager = GameSoundManager()
    private val saveManager = SaveManager(application)

    private val _uiState = MutableStateFlow(HudUiState())
    val uiState: StateFlow<HudUiState> = _uiState.asStateFlow()

    val saveSlots: StateFlow<List<SaveSlotEntity>> = saveManager.allSlots
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var loopJob: Job? = null
    private var autosaveTimer = 0f

    fun setDifficulty(difficulty: GameDifficulty) {
        _uiState.update { it.copy(selectedDifficulty = difficulty) }
    }

    fun startNewGame(difficulty: GameDifficulty = _uiState.value.selectedDifficulty) {
        val state = worldManager.createNewGame(difficulty = difficulty)
        val home = state.playerKingdom.territory
        _uiState.update {
            HudUiState(
                screen = AppScreen.GAME,
                isPaused = false,
                selectedDifficulty = difficulty,
                gameState = state,
                camera = CameraState(centerX = home.centerX, centerY = home.centerY, zoom = 1.05f)
            )
        }
        startSimulationLoop()
    }

    fun continueLatestSave() {
        viewModelScope.launch {
            val latest = saveSlots.value.firstOrNull() ?: run {
                showToast("لا توجد ملفات حفظ بعد")
                return@launch
            }
            loadSlot(latest.slotId)
        }
    }

    fun loadSlot(slotId: String) {
        viewModelScope.launch {
            val result = saveManager.loadGame(slotId)
            val loaded = result.getOrNull()
            if (loaded != null) {
                worldManager.restoreFromState(loaded)
                val home = loaded.playerKingdom.territory
                _uiState.update {
                    HudUiState(
                        screen = AppScreen.GAME,
                        isPaused = false,
                        selectedDifficulty = loaded.difficulty,
                        gameState = loaded,
                        camera = CameraState(centerX = home.centerX, centerY = home.centerY, zoom = 1.05f),
                        toastAr = "تم تحميل اللعبة المحفوظة بنجاح"
                    )
                }
                startSimulationLoop()
            } else {
                showToast("تعذر تحميل ملف الحفظ")
            }
        }
    }

    fun saveGame(slotId: String = "manual_1", titleAr: String = "حفظ يدوي") {
        val gs = _uiState.value.gameState ?: return
        viewModelScope.launch {
            val snapshot = worldManager.exportForSave(gs)
            val res = saveManager.saveGame(slotId, titleAr, snapshot)
            showToast(if (res.isSuccess) "تم حفظ التقدم محلياً ($titleAr)" else "فشل الحفظ المحلي")
        }
    }

    fun deleteSlot(slotId: String) {
        viewModelScope.launch { saveManager.deleteSlot(slotId) }
    }

    fun returnToMenu() {
        saveGame("autosave", "حفظ تلقائي")
        loopJob?.cancel()
        _uiState.update { it.copy(screen = AppScreen.MENU, activePanel = ActivePanel.NONE, isPaused = true) }
    }

    private fun startSimulationLoop() {
        loopJob?.cancel()
        autosaveTimer = 0f
        loopJob = viewModelScope.launch {
            var lastNs = System.nanoTime()
            while (true) {
                delay(50L) // 20 Hz simulation tick for crisp smoothness + great Android battery efficiency
                val nowNs = System.nanoTime()
                val rawDt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.01f, 0.08f)
                lastNs = nowNs

                val current = _uiState.value
                if (current.screen != AppScreen.GAME || current.isPaused) continue
                val gs = current.gameState ?: continue

                soundManager.enabled = gs.settings.soundEnabled
                val stepped = worldManager.stepSimulation(
                    gs,
                    rawDt * current.simSpeed,
                    current.camera.centerX,
                    current.camera.centerY
                )
                dispatchSimulationSounds(gs, stepped)

                _uiState.update { it.copy(gameState = stepped) }

                autosaveTimer += rawDt
                if (autosaveTimer >= 45f) {
                    autosaveTimer = 0f
                    val snap = worldManager.exportForSave(stepped)
                    launch { saveManager.saveGame("autosave", "حفظ تلقائي", snap) }
                }
            }
        }
    }

    fun togglePause() {
        _uiState.update {
            val nextPaused = !it.isPaused
            it.copy(
                isPaused = nextPaused,
                activePanel = if (nextPaused) ActivePanel.PAUSE else ActivePanel.NONE
            )
        }
    }

    fun setPanel(panel: ActivePanel) {
        _uiState.update {
            val opening = if (it.activePanel == panel) ActivePanel.NONE else panel
            it.copy(
                activePanel = opening,
                isPaused = opening == ActivePanel.PAUSE || opening == ActivePanel.SAVE_LOAD || opening == ActivePanel.SETTINGS,
                commandMode = if (opening != ActivePanel.NONE) CommandMode.NORMAL else it.commandMode,
                pendingBuildingType = null
            )
        }
    }

    fun setSimSpeed(speed: Float) {
        _uiState.update { it.copy(simSpeed = speed.coerceIn(0.5f, 2.0f)) }
    }

    fun panCamera(deltaWorldX: Float, deltaWorldY: Float) {
        val gs = _uiState.value.gameState ?: return
        _uiState.update { st ->
            st.copy(
                camera = st.camera.copy(
                    centerX = (st.camera.centerX + deltaWorldX).coerceIn(2f, gs.worldWidth - 2f),
                    centerY = (st.camera.centerY + deltaWorldY).coerceIn(2f, gs.worldHeight - 2f)
                )
            )
        }
    }

    fun zoomCamera(scaleFactor: Float) {
        _uiState.update { st ->
            st.copy(
                camera = st.camera.copy(
                    zoom = (st.camera.zoom * scaleFactor).coerceIn(0.55f, 2.2f)
                )
            )
        }
    }

    fun jumpCameraTo(worldX: Float, worldY: Float) {
        val gs = _uiState.value.gameState ?: return
        _uiState.update {
            it.copy(
                camera = it.camera.copy(
                    centerX = worldX.coerceIn(2f, gs.worldWidth - 2f),
                    centerY = worldY.coerceIn(2f, gs.worldHeight - 2f)
                )
            )
        }
    }

    fun focusRoc() {
        val gs = _uiState.value.gameState ?: return
        soundManager.play(RtsSound.ROC_CRY)
        _uiState.update {
            it.copy(
                selectedRoc = true,
                selectedBuildingId = null,
                selectedResourceNodeId = null,
                selectedUnitIds = emptySet(),
                camera = it.camera.copy(centerX = gs.playerRoc.x, centerY = gs.playerRoc.y)
            )
        }
    }

    fun startBuildingPlacement(type: BuildingType) {
        _uiState.update {
            it.copy(
                commandMode = CommandMode.PLACE_BUILDING,
                pendingBuildingType = type,
                activePanel = ActivePanel.NONE,
                isPaused = false,
                toastAr = "انقر داخل حدود مملكتك لوضع ${type.labelAr}"
            )
        }
    }

    fun setCommandMode(mode: CommandMode) {
        _uiState.update {
            it.copy(
                commandMode = mode,
                pendingBuildingType = null,
                activePanel = ActivePanel.NONE,
                isPaused = false,
                toastAr = when (mode) {
                    CommandMode.SET_ROC_DESTINATION -> "انقر على الخريطة لتوجيه طائر الرخ"
                    CommandMode.SET_DEPLOYMENT_POINT -> "انقر على موقع الإنزال الجوي للجيوش"
                    CommandMode.ORDER_ATTACK_MOVE -> "انقر على موقع للتحرك والاشتباك في الطريق"
                    CommandMode.ORDER_GROUP_ATTACK -> "انقر على عدو أو مبنى معادٍ لهجوم جماعي مركّز"
                    CommandMode.ORDER_GUARD_LOCATION -> "انقر على موقع على الخريطة لحراسته والدفاع عنه"
                    CommandMode.BUY_TERRITORY -> {
                        val activeSettlementId = _uiState.value.selectedSettlementId
                        val settlement = _uiState.value.gameState?.playerKingdom?.settlements?.find { it.id == activeSettlementId }
                        if (settlement != null) {
                            val price = GameConfig.nextTerritoryPriceGold(settlement.purchasesCount)
                            "انقر على أرض ملاصقة لحدود ${settlement.nameAr} لتوسيعها ($price ذهب)"
                        } else {
                            val price = GameConfig.nextTerritoryPriceGold(_uiState.value.gameState?.playerKingdom?.purchasesCount ?: 0)
                            "انقر على إحدى القطع الذهبية المجاورة لشرائها ($price ذهب)"
                        }
                    }
                    CommandMode.BUY_REMOTE_LAND -> "انقر على أرض موارد محايدة على الخريطة لشرائها وتأسيس مستوطنة خارجية"
                    CommandMode.SET_RALLY_POINT -> "انقر على الخريطة لتعيين نقطة التجمع"
                    CommandMode.PLANT_TREE -> "انقر داخل حدود مملكتك لغرس الأشجار (${GameConfig.TREE_PLANT_COST.food} غذاء • ${GameConfig.TREE_PLANT_COST.gold} ذهب)"
                    CommandMode.PLACE_BUILDING -> it.toastAr
                    CommandMode.NORMAL -> null
                }
            )
        }
    }

    fun startRallyPointPlacement(buildingId: String) {
        val gs = _uiState.value.gameState ?: return
        val b = gs.buildings.find { it.id == buildingId && it.faction == Faction.PLAYER } ?: return
        val hint = if (b.type == BuildingType.TOWN_CENTER || b.type == BuildingType.SETTLEMENT_CENTER) {
            "انقر على غابة، منجم، مزرعة، أو أرض خالية لتعيين راية تجمع العمال"
        } else {
            "انقر على موقع على الخريطة لتعيين راية تجمع جنود هذه الثكنة"
        }
        _uiState.update {
            it.copy(
                selectedBuildingId = buildingId,
                selectedUnitIds = emptySet(),
                selectedResourceNodeId = null,
                selectedRoc = false,
                commandMode = CommandMode.SET_RALLY_POINT,
                pendingBuildingType = null,
                activePanel = ActivePanel.NONE,
                isPaused = false,
                toastAr = hint
            )
        }
    }

    fun clearRallyPoint(buildingId: String) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.clearBuildingRallyPoint(gs, buildingId)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun cancelCommandMode() {
        _uiState.update { it.copy(commandMode = CommandMode.NORMAL, pendingBuildingType = null) }
    }

    fun handleWorldTap(worldX: Float, worldY: Float) {
        val st = _uiState.value
        val gs = st.gameState ?: return

        when (st.commandMode) {
            CommandMode.PLACE_BUILDING -> {
                val type = st.pendingBuildingType ?: return
                val tx = worldX.toInt() - (GameConfig.BUILDING_DEFS[type]?.sizeTiles ?: 2) / 2
                val ty = worldY.toInt() - (GameConfig.BUILDING_DEFS[type]?.sizeTiles ?: 2) / 2
                val next = worldManager.placePlayerBuilding(gs, type, tx, ty)
                val placed = next.buildings.size > gs.buildings.size
                if (placed) soundManager.play(RtsSound.BUILD_START)
                _uiState.update {
                    it.copy(
                        gameState = next,
                        commandMode = if (placed) CommandMode.NORMAL else CommandMode.PLACE_BUILDING,
                        pendingBuildingType = if (placed) null else type,
                        toastAr = next.statusMessageAr
                    )
                }
                return
            }

            CommandMode.SET_ROC_DESTINATION -> {
                val next = RocManager.sendRocTo(gs, Faction.PLAYER, worldX, worldY)
                _uiState.update {
                    it.copy(gameState = next, commandMode = CommandMode.NORMAL, selectedRoc = true, toastAr = next.statusMessageAr)
                }
                return
            }

            CommandMode.SET_DEPLOYMENT_POINT -> {
                val enemyTarget = gs.buildings.find {
                    it.faction == Faction.ENEMY &&
                        worldX in (it.tileX - 0.5f)..(it.tileX + it.sizeTiles + 0.5f) &&
                        worldY in (it.tileY - 0.5f)..(it.tileY + it.sizeTiles + 0.5f)
                }
                if (shouldWarnBeforeExternalDeploy(gs, emptySet(), worldX, worldY, isRocDeploy = true)) {
                    _uiState.update {
                        it.copy(
                            pendingWarWarning = PendingDeploymentAction.RocDeploy(worldX, worldY, enemyTarget?.id),
                            commandMode = CommandMode.NORMAL
                        )
                    }
                    return
                }
                val next = worldManager.deploymentManager.startWaveDeployment(
                    gs, Faction.PLAYER, worldX, worldY, enemyTarget?.id
                )
                _uiState.update {
                    it.copy(gameState = next, commandMode = CommandMode.NORMAL, toastAr = next.statusMessageAr)
                }
                return
            }

            CommandMode.ORDER_ATTACK_MOVE -> {
                val targetUnit = gs.units.find {
                    it.faction == Faction.ENEMY && it.activity != UnitActivity.LOADED_IN_ROC &&
                        hypot(it.x - worldX, it.y - worldY) < 1.2f
                }
                val targetBld = if (targetUnit == null) gs.buildings.find {
                    it.faction == Faction.ENEMY &&
                        worldX in (it.tileX - 0.4f)..(it.tileX + it.sizeTiles + 0.4f) &&
                        worldY in (it.tileY - 0.4f)..(it.tileY + it.sizeTiles + 0.4f)
                } else null
                val destX = targetUnit?.x ?: targetBld?.centerX ?: worldX
                val destY = targetUnit?.y ?: targetBld?.centerY ?: worldY
                val targetProtected = when {
                    targetUnit != null -> worldManager.peaceWarManager.isUnitProtected(gs, targetUnit)
                    targetBld != null -> worldManager.peaceWarManager.isBuildingProtected(gs, targetBld)
                    else -> false
                }
                if (!targetProtected && shouldWarnBeforeExternalDeploy(gs, st.selectedUnitIds, destX, destY)) {
                    val action = when {
                        targetUnit != null -> PendingDeploymentAction.AttackEntity(st.selectedUnitIds, targetUnit.id, destX, destY)
                        targetBld != null -> PendingDeploymentAction.AttackEntity(st.selectedUnitIds, targetBld.id, destX, destY)
                        else -> PendingDeploymentAction.AttackMove(st.selectedUnitIds, worldX, worldY)
                    }
                    _uiState.update { it.copy(pendingWarWarning = action, commandMode = CommandMode.NORMAL) }
                    return
                }
                val next = if (targetUnit != null) {
                    worldManager.unitManager.issueAttackOrder(gs, st.selectedUnitIds, targetUnit.id, targetUnit.x, targetUnit.y)
                } else if (targetBld != null) {
                    worldManager.unitManager.issueAttackOrder(gs, st.selectedUnitIds, targetBld.id, targetBld.centerX, targetBld.centerY)
                } else {
                    worldManager.unitManager.issueAttackMoveOrder(gs, st.selectedUnitIds, worldX, worldY)
                }
                _uiState.update { it.copy(gameState = next, commandMode = CommandMode.NORMAL, toastAr = next.statusMessageAr) }
                return
            }

            CommandMode.ORDER_GROUP_ATTACK -> {
                val targetUnit = gs.units.find {
                    it.faction == Faction.ENEMY && it.activity != UnitActivity.LOADED_IN_ROC &&
                        hypot(it.x - worldX, it.y - worldY) < 1.5f
                }
                val targetBld = if (targetUnit == null) gs.buildings.find {
                    it.faction == Faction.ENEMY &&
                        worldX in (it.tileX - 0.5f)..(it.tileX + it.sizeTiles + 0.5f) &&
                        worldY in (it.tileY - 0.5f)..(it.tileY + it.sizeTiles + 0.5f)
                } else null
                val destX = targetUnit?.x ?: targetBld?.centerX ?: worldX
                val destY = targetUnit?.y ?: targetBld?.centerY ?: worldY
                val targetId = targetUnit?.id ?: targetBld?.id
                val targetProtected = when {
                    targetUnit != null -> worldManager.peaceWarManager.isUnitProtected(gs, targetUnit)
                    targetBld != null -> worldManager.peaceWarManager.isBuildingProtected(gs, targetBld)
                    else -> false
                }
                if (targetId != null && !targetProtected && shouldWarnBeforeExternalDeploy(gs, st.selectedUnitIds, destX, destY)) {
                    _uiState.update {
                        it.copy(
                            pendingWarWarning = PendingDeploymentAction.GroupAttackEntity(st.selectedUnitIds, targetId, destX, destY),
                            commandMode = CommandMode.NORMAL
                        )
                    }
                    return
                }
                val next = when {
                    targetUnit != null -> worldManager.unitManager.issueGroupTargetAttackOrder(
                        gs, st.selectedUnitIds, targetUnit.id, targetUnit.x, targetUnit.y
                    )
                    targetBld != null -> worldManager.unitManager.issueGroupTargetAttackOrder(
                        gs, st.selectedUnitIds, targetBld.id, targetBld.centerX, targetBld.centerY
                    )
                    else -> gs.copy(statusMessageAr = "انقر مباشرة فوق وحدة معادية أو مبنى للعدو لتنفيذ الهجوم الجماعي")
                }
                val done = targetUnit != null || targetBld != null
                _uiState.update {
                    it.copy(
                        gameState = next,
                        commandMode = if (done) CommandMode.NORMAL else CommandMode.ORDER_GROUP_ATTACK,
                        toastAr = next.statusMessageAr
                    )
                }
                return
            }

            CommandMode.ORDER_GUARD_LOCATION -> {
                if (shouldWarnBeforeExternalDeploy(gs, st.selectedUnitIds, worldX, worldY)) {
                    _uiState.update {
                        it.copy(
                            pendingWarWarning = PendingDeploymentAction.Guard(st.selectedUnitIds, worldX, worldY),
                            commandMode = CommandMode.NORMAL
                        )
                    }
                    return
                }
                val next = worldManager.unitManager.issueGuardLocationOrder(gs, st.selectedUnitIds, worldX, worldY)
                _uiState.update { it.copy(gameState = next, commandMode = CommandMode.NORMAL, toastAr = next.statusMessageAr) }
                return
            }

            CommandMode.BUY_TERRITORY -> {
                val activeSettlementId = st.selectedSettlementId
                val settlement = gs.playerKingdom.settlements.find { it.id == activeSettlementId }
                if (settlement != null) {
                    val next = worldManager.expandPlayerSettlement(gs, settlement.id, worldX, worldY)
                    val expanded = (next.playerKingdom.settlements.find { it.id == settlement.id }?.purchasesCount ?: 0) > settlement.purchasesCount
                    _uiState.update {
                        it.copy(
                            gameState = next,
                            commandMode = if (expanded) CommandMode.NORMAL else CommandMode.BUY_TERRITORY,
                            toastAr = next.statusMessageAr
                        )
                    }
                    return
                }
                val slots = worldManager.territoryManager.purchasableAdjacentSlots(gs, Faction.PLAYER)
                val chosen = slots.minByOrNull { hypot(it.centerX - worldX, it.centerY - worldY) }
                if (chosen != null && hypot(chosen.centerX - worldX, chosen.centerY - worldY) <= chosen.radius + 1.5f) {
                    val next = worldManager.purchasePlayerTerritory(gs, chosen.centerX, chosen.centerY)
                    val bought = next.playerKingdom.purchasesCount > gs.playerKingdom.purchasesCount
                    _uiState.update {
                        it.copy(
                            gameState = next,
                            commandMode = if (bought) CommandMode.NORMAL else CommandMode.BUY_TERRITORY,
                            toastAr = next.statusMessageAr
                        )
                    }
                } else {
                    val next = worldManager.purchasePlayerTerritory(gs, worldX, worldY)
                    _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
                }
                return
            }

            CommandMode.BUY_REMOTE_LAND -> {
                val parcel = gs.landParcels.find { it.contains(worldX, worldY) }
                if (parcel != null) {
                    val next = worldManager.purchaseRemoteParcel(gs, parcel.id)
                    val bought = next.playerKingdom.settlements.size > gs.playerKingdom.settlements.size
                    if (bought) soundManager.play(RtsSound.SETTLEMENT_FOUNDED)
                    val newStl = if (bought) next.playerKingdom.settlements.lastOrNull() else null
                    _uiState.update {
                        it.copy(
                            gameState = next,
                            commandMode = if (bought) CommandMode.NORMAL else CommandMode.BUY_REMOTE_LAND,
                            selectedSettlementId = newStl?.id ?: it.selectedSettlementId,
                            camera = if (newStl != null) it.camera.copy(centerX = parcel.centerX, centerY = parcel.centerY) else it.camera,
                            toastAr = next.statusMessageAr
                        )
                    }
                } else {
                    showToast("انقر مباشرة داخل حدود قطعة أرض محايدة لشرائها كمستوطنة خارجية")
                }
                return
            }

            CommandMode.SET_RALLY_POINT -> {
                val bldId = st.selectedBuildingId
                if (bldId != null) {
                    val next = worldManager.setBuildingRallyPoint(gs, bldId, worldX, worldY)
                    _uiState.update {
                        it.copy(
                            gameState = next,
                            commandMode = CommandMode.NORMAL,
                            toastAr = next.statusMessageAr
                        )
                    }
                } else {
                    _uiState.update { it.copy(commandMode = CommandMode.NORMAL) }
                }
                return
            }

            CommandMode.PLANT_TREE -> {
                val next = worldManager.plantPlayerTree(gs, worldX.toInt(), worldY.toInt())
                _uiState.update {
                    it.copy(
                        gameState = next,
                        commandMode = CommandMode.PLANT_TREE,
                        toastAr = next.statusMessageAr
                    )
                }
                return
            }

            CommandMode.NORMAL -> Unit
        }

        // 1. Check if tapping on player's Mythical Roc
        if (hypot(worldX - gs.playerRoc.x, worldY - gs.playerRoc.y) < 1.9f) {
            _uiState.update {
                it.copy(selectedRoc = true, selectedBuildingId = null, selectedResourceNodeId = null, selectedUnitIds = emptySet())
            }
            return
        }

        // 2. If units are currently selected, tapping a resource node or farm assigns workers; damaged friendly building repairs; enemy attacks; ground moves
        if (st.selectedUnitIds.isNotEmpty()) {
            val clickedNode = gs.resourceNodes.find { hypot(it.tileX + 0.5f - worldX, it.tileY + 0.5f - worldY) < 1.15f }
            val hasWorkers = gs.units.any { it.id in st.selectedUnitIds && it.type == UnitType.WORKER }
            if (clickedNode != null && hasWorkers) {
                val next = worldManager.unitManager.issueGatherOrder(gs, st.selectedUnitIds, clickedNode.id)
                _uiState.update { it.copy(gameState = next, selectedResourceNodeId = clickedNode.id, toastAr = next.statusMessageAr) }
                return
            }

            val clickedFarm = gs.buildings.find {
                it.faction == Faction.PLAYER && it.type == BuildingType.FARM && it.isComplete &&
                    worldX in (it.tileX.toFloat())..(it.tileX + it.sizeTiles.toFloat()) &&
                    worldY in (it.tileY.toFloat())..(it.tileY + it.sizeTiles.toFloat())
            }
            if (clickedFarm != null && hasWorkers) {
                val workerId = gs.units.first { it.id in st.selectedUnitIds && it.type == UnitType.WORKER }.id
                val next = worldManager.agricultureManager.assignWorkerToFarm(gs, workerId, clickedFarm.id)
                _uiState.update { it.copy(gameState = next, toastAr = "تم تعيين عامل للزراعة والحصاد") }
                return
            }

            val damagedFriendly = gs.buildings.find {
                it.faction == Faction.PLAYER && it.isComplete && it.hp < it.maxHp &&
                    worldX in (it.tileX.toFloat())..(it.tileX + it.sizeTiles.toFloat()) &&
                    worldY in (it.tileY.toFloat())..(it.tileY + it.sizeTiles.toFloat())
            }
            if (damagedFriendly != null && hasWorkers) {
                val next = worldManager.unitManager.issueRepairOrder(gs, st.selectedUnitIds, damagedFriendly.id)
                _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
                return
            }

            val enemyUnit = gs.units.find {
                it.faction == Faction.ENEMY && it.activity != UnitActivity.LOADED_IN_ROC &&
                    hypot(it.x - worldX, it.y - worldY) < 1.0f
            }
            if (enemyUnit != null) {
                val protected = worldManager.peaceWarManager.isUnitProtected(gs, enemyUnit)
                if (!protected && shouldWarnBeforeExternalDeploy(gs, st.selectedUnitIds, enemyUnit.x, enemyUnit.y)) {
                    _uiState.update {
                        it.copy(pendingWarWarning = PendingDeploymentAction.AttackEntity(st.selectedUnitIds, enemyUnit.id, enemyUnit.x, enemyUnit.y))
                    }
                    return
                }
                val next = worldManager.unitManager.issueAttackOrder(gs, st.selectedUnitIds, enemyUnit.id, enemyUnit.x, enemyUnit.y)
                _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
                return
            }

            val enemyBld = gs.buildings.find {
                it.faction == Faction.ENEMY &&
                    worldX in (it.tileX.toFloat())..(it.tileX + it.sizeTiles.toFloat()) &&
                    worldY in (it.tileY.toFloat())..(it.tileY + it.sizeTiles.toFloat())
            }
            if (enemyBld != null) {
                val protected = worldManager.peaceWarManager.isBuildingProtected(gs, enemyBld)
                if (!protected && shouldWarnBeforeExternalDeploy(gs, st.selectedUnitIds, enemyBld.centerX, enemyBld.centerY)) {
                    _uiState.update {
                        it.copy(pendingWarWarning = PendingDeploymentAction.AttackEntity(st.selectedUnitIds, enemyBld.id, enemyBld.centerX, enemyBld.centerY))
                    }
                    return
                }
                val next = worldManager.unitManager.issueAttackOrder(gs, st.selectedUnitIds, enemyBld.id, enemyBld.centerX, enemyBld.centerY)
                _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
                return
            }
        }

        // 3. Select player unit if tapped directly
        val clickedUnit = gs.units.find {
            it.faction == Faction.PLAYER && it.activity != UnitActivity.LOADED_IN_ROC &&
                hypot(it.x - worldX, it.y - worldY) < 1.0f
        }
        if (clickedUnit != null) {
            _uiState.update {
                it.copy(selectedUnitIds = setOf(clickedUnit.id), selectedBuildingId = null, selectedResourceNodeId = null, selectedRoc = false)
            }
            return
        }

        // 4. Select player building if tapped
        val clickedBld = gs.buildings.find {
            it.faction == Faction.PLAYER &&
                worldX in (it.tileX.toFloat())..(it.tileX + it.sizeTiles.toFloat()) &&
                worldY in (it.tileY.toFloat())..(it.tileY + it.sizeTiles.toFloat())
        }
        if (clickedBld != null) {
            val owningSettlement = if (clickedBld.type == BuildingType.SETTLEMENT_CENTER) {
                gs.playerKingdom.settlements.find { it.centerBuildingId == clickedBld.id || it.containsPoint(clickedBld.centerX, clickedBld.centerY) }
            } else null
            _uiState.update {
                it.copy(
                    selectedBuildingId = clickedBld.id,
                    selectedSettlementId = owningSettlement?.id,
                    selectedResourceNodeId = null,
                    selectedUnitIds = emptySet(),
                    selectedRoc = false
                )
            }
            return
        }

        // 5. Select resource site (gold mine, iron mine, stone quarry, woodcutting center) to inspect & upgrade
        val clickedNodeInfo = gs.resourceNodes.find { hypot(it.tileX + 0.5f - worldX, it.tileY + 0.5f - worldY) < 1.15f }
        if (clickedNodeInfo != null) {
            _uiState.update {
                it.copy(selectedResourceNodeId = clickedNodeInfo.id, selectedBuildingId = null, selectedUnitIds = emptySet(), selectedRoc = false)
            }
            return
        }

        // 6. If units were selected and user tapped open terrain -> warn BEFORE moving military outside kingdom during PEACE!
        if (st.selectedUnitIds.isNotEmpty()) {
            if (shouldWarnBeforeExternalDeploy(gs, st.selectedUnitIds, worldX, worldY)) {
                _uiState.update {
                    it.copy(pendingWarWarning = PendingDeploymentAction.Move(st.selectedUnitIds, worldX, worldY))
                }
                return
            }
            val next = worldManager.unitManager.issueMoveOrder(gs, st.selectedUnitIds, worldX, worldY)
            _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
        } else {
            _uiState.update { it.copy(selectedBuildingId = null, selectedResourceNodeId = null, selectedRoc = false) }
        }
    }

    fun handleWorldLongPress(worldX: Float, worldY: Float) {
        val gs = _uiState.value.gameState ?: return
        // Multi-unit group selection within 5.5 tiles around long press
        val nearbyIds = gs.units
            .filter {
                it.faction == Faction.PLAYER &&
                    it.activity != UnitActivity.LOADED_IN_ROC &&
                    hypot(it.x - worldX, it.y - worldY) <= 5.5f
            }
            .map { it.id }
            .toSet()
        if (nearbyIds.isNotEmpty()) {
            _uiState.update {
                it.copy(
                    selectedUnitIds = nearbyIds,
                    selectedBuildingId = null,
                    selectedRoc = false,
                    toastAr = "تم تحديد ${nearbyIds.size} وحدة كمجموعة"
                )
            }
        }
    }

    fun selectAllMilitary() {
        val gs = _uiState.value.gameState ?: return
        val ids = gs.units
            .filter { it.faction == Faction.PLAYER && it.type.isMilitary && it.activity != UnitActivity.LOADED_IN_ROC }
            .map { it.id }
            .toSet()
        _uiState.update {
            it.copy(
                selectedUnitIds = ids,
                selectedBuildingId = null,
                selectedResourceNodeId = null,
                selectedRoc = false,
                toastAr = if (ids.isEmpty()) "لا توجد قوات عسكرية متاحة" else "تم تحديد كامل الجيش (${ids.size})"
            )
        }
    }

    fun selectAllWorkers() {
        val gs = _uiState.value.gameState ?: return
        val ids = gs.units
            .filter { it.faction == Faction.PLAYER && it.type == UnitType.WORKER }
            .map { it.id }
            .toSet()
        _uiState.update {
            it.copy(
                selectedUnitIds = ids,
                selectedBuildingId = null,
                selectedResourceNodeId = null,
                selectedRoc = false,
                toastAr = "تم تحديد جميع العمال (${ids.size})"
            )
        }
    }

    fun selectNextIdleWorker() {
        val gs = _uiState.value.gameState ?: return
        val idle = worldManager.unitManager.getIdleWorkers(gs, Faction.PLAYER)
        if (idle.isEmpty()) {
            showToast("لا يوجد عمال غير نشطين حالياً")
            return
        }
        val idx = _uiState.value.idleWorkerCycleIndex % idle.size
        val worker = idle[idx]
        _uiState.update {
            it.copy(
                selectedUnitIds = setOf(worker.id),
                selectedBuildingId = null,
                selectedResourceNodeId = null,
                selectedRoc = false,
                idleWorkerCycleIndex = (idx + 1) % idle.size,
                camera = it.camera.copy(centerX = worker.x, centerY = worker.y),
                toastAr = "عامل غير نشط (${idx + 1}/${idle.size})"
            )
        }
    }

    fun upgradeResourceSite(nodeId: String) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.startResourceSiteUpgrade(gs, nodeId)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun assignIdleWorkerToSite(nodeId: String) {
        val gs = _uiState.value.gameState ?: return
        val idle = worldManager.unitManager.getIdleWorkers(gs, Faction.PLAYER).firstOrNull()
        if (idle == null) {
            showToast("لا يوجد عامل غير نشط متاح حالياً")
            return
        }
        val next = worldManager.unitManager.issueGatherOrder(gs, setOf(idle.id), nodeId)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun trainUnit(buildingId: String, type: UnitType) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.trainPlayerUnit(gs, buildingId, type)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun upgradeBuilding(buildingId: String) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.upgradePlayerBuilding(gs, buildingId)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun performResearch(type: ResearchType) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.performResearch(gs, type)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun loadArmyIntoRoc(onlyType: UnitType? = null) {
        val gs = _uiState.value.gameState ?: return
        val unitIds = if (onlyType != null) {
            gs.units.filter { it.faction == Faction.PLAYER && it.type == onlyType && it.activity != UnitActivity.LOADED_IN_ROC }.map { it.id }
        } else null
        val next = worldManager.deploymentManager.loadMilitaryUnitsIntoRoc(gs, Faction.PLAYER, unitIds)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun unloadRocAtPosition() {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.deploymentManager.unloadAllAtHome(gs, Faction.PLAYER)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun recallArmyAndRoc() {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.deploymentManager.recallAllTroopsAndRoc(gs, Faction.PLAYER)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun setRocPriority(order: List<UnitType>) {
        val gs = _uiState.value.gameState ?: return
        val next = RocManager.setPriorityOrder(gs, Faction.PLAYER, order)
        _uiState.update { it.copy(gameState = next) }
    }

    fun setRocWaveSize(size: Int) {
        val gs = _uiState.value.gameState ?: return
        val next = RocManager.setWaveSize(gs, Faction.PLAYER, size)
        _uiState.update { it.copy(gameState = next) }
    }

    fun toggleRocAutoExplore() {
        val gs = _uiState.value.gameState ?: return
        val next = RocManager.toggleAutoExplore(gs, Faction.PLAYER, worldManager.chunkManager)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun declareWar() {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.declareWarAgainst(gs, Faction.ENEMY)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun requestPeace() {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.peaceWarManager.requestReturnToPeace(gs, Faction.PLAYER)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun orderHoldPosition() {
        val st = _uiState.value
        val gs = st.gameState ?: return
        val next = worldManager.unitManager.issueHoldPositionOrder(gs, st.selectedUnitIds)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun orderStop() {
        val st = _uiState.value
        val gs = st.gameState ?: return
        val next = worldManager.unitManager.issueStopOrder(gs, st.selectedUnitIds)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun orderRetreat() {
        val st = _uiState.value
        val gs = st.gameState ?: return
        val next = worldManager.unitManager.issueRetreatOrder(gs, st.selectedUnitIds)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun orderAttackPriority(priority: AttackPriority) {
        val st = _uiState.value
        val gs = st.gameState ?: return
        val next = worldManager.unitManager.issuePriorityOrder(gs, st.selectedUnitIds, priority)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun requestReinforcements() {
        val st = _uiState.value
        val gs = st.gameState ?: return
        val selectedUnits = gs.units.filter { it.id in st.selectedUnitIds && it.activity != UnitActivity.LOADED_IN_ROC }
        val destX = if (selectedUnits.isNotEmpty()) selectedUnits.map { it.x }.average().toFloat() else st.camera.centerX
        val destY = if (selectedUnits.isNotEmpty()) selectedUnits.map { it.y }.average().toFloat() else st.camera.centerY
        val hasReserves = gs.units.any { u ->
            u.faction == Faction.PLAYER &&
                u.type.isMilitary &&
                u.id !in st.selectedUnitIds &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                worldManager.territoryManager.isInsideKingdom(gs, Faction.PLAYER, u.x, u.y)
        }
        if (hasReserves && gs.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.PEACE &&
            !worldManager.territoryManager.isInsideKingdom(gs, Faction.PLAYER, destX, destY)
        ) {
            _uiState.update {
                it.copy(pendingWarWarning = PendingDeploymentAction.Reinforcements(destX, destY, st.selectedUnitIds))
            }
            return
        }
        val next = worldManager.requestReinforcements(gs, destX, destY, st.selectedUnitIds)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun shouldWarnBeforeExternalDeploy(
        gs: GameState,
        unitIds: Set<String>,
        destX: Float,
        destY: Float,
        isRocDeploy: Boolean = false
    ): Boolean {
        if (gs.playerKingdom.defeated || gs.playerKingdom.peaceWarState != com.example.game.model.PeaceWarState.PEACE) {
            return false
        }
        // Moving troops inside the main kingdom OR inside own settlements does NOT trigger war!
        if (worldManager.territoryManager.isInsideKingdom(gs, Faction.PLAYER, destX, destY)) {
            return false
        }
        return if (isRocDeploy) {
            gs.playerRoc.loadedUnitIds.isNotEmpty()
        } else {
            gs.units.any { it.id in unitIds && it.faction == Faction.PLAYER && it.type.isMilitary && it.activity != UnitActivity.LOADED_IN_ROC }
        }
    }

    fun confirmPendingDeployment() {
        val st = _uiState.value
        val gs = st.gameState ?: return
        val action = st.pendingWarWarning ?: return
        val next = when (action) {
            is PendingDeploymentAction.Move -> {
                soundManager.play(RtsSound.ORDER_MOVE)
                worldManager.unitManager.issueMoveOrder(gs, action.unitIds, action.x, action.y)
            }
            is PendingDeploymentAction.AttackMove -> {
                soundManager.play(RtsSound.ORDER_ATTACK)
                worldManager.unitManager.issueAttackMoveOrder(gs, action.unitIds, action.x, action.y)
            }
            is PendingDeploymentAction.Guard -> {
                soundManager.play(RtsSound.ORDER_MOVE)
                worldManager.unitManager.issueGuardLocationOrder(gs, action.unitIds, action.x, action.y)
            }
            is PendingDeploymentAction.AttackEntity -> {
                soundManager.play(RtsSound.ORDER_ATTACK)
                worldManager.unitManager.issueAttackOrder(gs, action.unitIds, action.targetId, action.x, action.y)
            }
            is PendingDeploymentAction.GroupAttackEntity -> {
                soundManager.play(RtsSound.ORDER_ATTACK)
                worldManager.unitManager.issueGroupTargetAttackOrder(gs, action.unitIds, action.targetId, action.x, action.y)
            }
            is PendingDeploymentAction.Reinforcements -> {
                soundManager.play(RtsSound.ORDER_ATTACK)
                worldManager.requestReinforcements(gs, action.destX, action.destY, action.excludeIds)
            }
            is PendingDeploymentAction.RocDeploy -> {
                soundManager.play(RtsSound.ROC_CRY)
                worldManager.deploymentManager.startWaveDeployment(gs, Faction.PLAYER, action.x, action.y, action.targetBuildingId)
            }
        }
        if (next.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.WAR &&
            gs.playerKingdom.peaceWarState != com.example.game.model.PeaceWarState.WAR
        ) {
            soundManager.play(RtsSound.WAR_HORN)
        }
        _uiState.update { it.copy(gameState = next, pendingWarWarning = null, toastAr = next.statusMessageAr) }
    }

    fun cancelPendingDeployment() {
        soundManager.play(RtsSound.SELECT)
        _uiState.update { it.copy(pendingWarWarning = null, toastAr = "تم الإلغاء — بقيت مملكتك تحت حماية السلام") }
    }

    fun toggleSound() {
        val gs = _uiState.value.gameState ?: return
        val nextEnabled = !gs.settings.soundEnabled
        soundManager.enabled = nextEnabled
        if (nextEnabled) soundManager.play(RtsSound.SELECT)
        _uiState.update {
            it.copy(
                gameState = gs.copy(settings = gs.settings.copy(soundEnabled = nextEnabled)),
                toastAr = if (nextEnabled) "تم تفعيل الأصوات" else "تم كتم الأصوات"
            )
        }
    }

    private fun dispatchSimulationSounds(prev: GameState, next: GameState) {
        if (!next.settings.soundEnabled) return
        // Victory / Defeat
        if (prev.outcome == com.example.game.model.MatchOutcome.ONGOING && next.outcome != com.example.game.model.MatchOutcome.ONGOING) {
            soundManager.play(if (next.outcome == com.example.game.model.MatchOutcome.VICTORY) RtsSound.VICTORY else RtsSound.DEFEAT)
            return
        }
        // Peace <-> War transitions (either kingdom entering War triggers war horn!)
        val enteredWar = (prev.playerKingdom.peaceWarState != com.example.game.model.PeaceWarState.WAR &&
            next.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.WAR) ||
            (prev.enemyKingdom.peaceWarState != com.example.game.model.PeaceWarState.WAR &&
                next.enemyKingdom.peaceWarState == com.example.game.model.PeaceWarState.WAR)
        if (enteredWar) {
            soundManager.play(RtsSound.WAR_HORN)
        } else if (prev.playerKingdom.peaceWarState != com.example.game.model.PeaceWarState.PEACE &&
            next.playerKingdom.peaceWarState == com.example.game.model.PeaceWarState.PEACE
        ) {
            soundManager.play(RtsSound.PEACE_CHORD)
        }
        // Settlement conquest / loss fanfare
        if (next.playerKingdom.settlements.size > prev.playerKingdom.settlements.size ||
            next.enemyKingdom.settlements.size > prev.enemyKingdom.settlements.size
        ) {
            soundManager.play(RtsSound.SETTLEMENT_CONQUERED)
        }
        // Newly completed player building chime
        val prevComplete = prev.buildings.count { it.faction == Faction.PLAYER && it.isComplete }
        val nextComplete = next.buildings.count { it.faction == Faction.PLAYER && it.isComplete }
        if (nextComplete > prevComplete) {
            soundManager.play(RtsSound.BUILD_COMPLETE)
        }
        // New projectiles (arrows)
        if (next.projectiles.size > prev.projectiles.size) {
            soundManager.play(RtsSound.ARROW_SHOT)
        }
        // Visual FX -> combat hit / explosion / gather tap
        if (next.effects.size > prev.effects.size) {
            val newest = next.effects.last()
            when (newest.kind) {
                com.example.game.model.FxKind.EXPLOSION -> soundManager.play(RtsSound.EXPLOSION)
                com.example.game.model.FxKind.HIT -> soundManager.play(RtsSound.COMBAT_HIT)
                com.example.game.model.FxKind.DROP_RING -> soundManager.play(RtsSound.ROC_CRY)
                com.example.game.model.FxKind.GATHER_SPARK -> {
                    val isWood = next.resourceNodes.any {
                        it.type == com.example.game.model.ResourceType.WOOD &&
                            hypot(it.tileX + 0.5f - newest.x, it.tileY + 0.5f - newest.y) < 1f
                    }
                    soundManager.play(if (isWood) RtsSound.GATHER_WOOD else RtsSound.GATHER_MINE)
                }
                else -> Unit
            }
        }
    }

    fun recallAndReloadIntoRoc() {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.recallAndReloadIntoRoc(gs, Faction.PLAYER)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun updateGraphicsSettings(settings: GraphicsSettings) {
        val gs = _uiState.value.gameState ?: return
        soundManager.enabled = settings.soundEnabled
        _uiState.update { it.copy(gameState = gs.copy(settings = settings)) }
    }

    fun autoAssignWorkerToFarm(farmId: String) {
        val gs = _uiState.value.gameState ?: return
        val worker = worldManager.unitManager.getIdleWorkers(gs, Faction.PLAYER).firstOrNull()
            ?: gs.units.firstOrNull { it.faction == Faction.PLAYER && it.type == UnitType.WORKER }
        if (worker != null) {
            val next = worldManager.agricultureManager.assignWorkerToFarm(gs, worker.id, farmId)
            _uiState.update { it.copy(gameState = next, toastAr = "تم إرسال عامل للعمل في المزرعة") }
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(
                selectedUnitIds = emptySet(),
                selectedBuildingId = null,
                selectedResourceNodeId = null,
                selectedSettlementId = null,
                selectedRoc = false
            )
        }
    }

    fun startSettlementExpansion(settlementId: String) {
        val gs = _uiState.value.gameState ?: return
        val s = gs.playerKingdom.settlements.find { it.id == settlementId } ?: return
        val price = GameConfig.nextTerritoryPriceGold(s.purchasesCount)
        _uiState.update {
            it.copy(
                selectedSettlementId = settlementId,
                commandMode = CommandMode.BUY_TERRITORY,
                activePanel = ActivePanel.NONE,
                isPaused = false,
                camera = it.camera.copy(centerX = s.baseTerritory.centerX, centerY = s.baseTerritory.centerY),
                toastAr = "انقر على أرض ملاصقة لحدود ${s.nameAr} لتوسيعها ($price ذهب)"
            )
        }
    }

    fun focusSettlement(settlementId: String) {
        val gs = _uiState.value.gameState ?: return
        val s = gs.playerKingdom.settlements.find { it.id == settlementId } ?: return
        _uiState.update {
            it.copy(
                selectedSettlementId = settlementId,
                selectedBuildingId = s.centerBuildingId,
                selectedResourceNodeId = null,
                selectedUnitIds = emptySet(),
                selectedRoc = false,
                camera = it.camera.copy(centerX = s.baseTerritory.centerX, centerY = s.baseTerritory.centerY)
            )
        }
    }

    fun purchaseRemoteParcel(parcelId: String) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.purchaseRemoteParcel(gs, parcelId)
        val newStl = next.playerKingdom.settlements.lastOrNull()
        _uiState.update {
            it.copy(
                gameState = next,
                selectedSettlementId = newStl?.id ?: it.selectedSettlementId,
                toastAr = next.statusMessageAr
            )
        }
    }

    fun expandSettlement(settlementId: String, centerX: Float, centerY: Float) {
        val gs = _uiState.value.gameState ?: return
        val next = worldManager.expandPlayerSettlement(gs, settlementId, centerX, centerY)
        _uiState.update { it.copy(gameState = next, toastAr = next.statusMessageAr) }
    }

    fun dismissToast() {
        _uiState.update { it.copy(toastAr = null) }
    }

    private fun showToast(msg: String) {
        _uiState.update { it.copy(toastAr = msg) }
    }

    override fun onCleared() {
        loopJob?.cancel()
        soundManager.release()
        super.onCleared()
    }
}
