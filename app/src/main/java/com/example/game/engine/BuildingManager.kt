package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FarmState
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.MatchOutcome
import com.example.game.model.TrainingOrder
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.game.model.VisualEffect

class BuildingManager(
    private val resourceManager: ResourceManager,
    private val territoryManager: TerritoryManager
) {

    fun placeBuilding(
        state: GameState,
        chunks: ChunkManager,
        faction: Faction,
        type: BuildingType,
        tileX: Int,
        tileY: Int
    ): GameState {
        if (!territoryManager.canPlaceBuilding(state, chunks, faction, type, tileX, tileY)) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا يمكن البناء هنا: يجب أن يكون داخل حدود المملكة وعلى أرض صالحة")
            } else state
        }
        val def = GameConfig.BUILDING_DEFS[type] ?: return state
        val spent = resourceManager.trySpend(state, faction, def.cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لبناء ${type.labelAr}")
        } else state

        val id = "bld_${spent.nextEntitySeq}"
        val newBuilding = Building(
            id = id,
            faction = faction,
            type = type,
            tileX = tileX,
            tileY = tileY,
            sizeTiles = def.sizeTiles,
            hp = def.maxHp * 0.25f,
            maxHp = def.maxHp,
            buildProgress = 0.05f,
            isComplete = false,
            farmState = if (type == BuildingType.FARM) FarmState() else null
        )

        // Automatically dispatch nearest idle/gathering worker to build
        val worker = spent.units
            .filter { it.faction == faction && it.type == UnitType.WORKER && it.activity != UnitActivity.LOADED_IN_ROC }
            .minByOrNull {
                val isIdleBias = if (it.activity == UnitActivity.IDLE) 0f else 12f
                val dx = it.x - newBuilding.centerX
                val dy = it.y - newBuilding.centerY
                dx * dx + dy * dy + isIdleBias * isIdleBias
            }

        val updatedUnits = if (worker != null) {
            spent.units.map { u ->
                if (u.id == worker.id) {
                    u.copy(
                        activity = UnitActivity.BUILDING,
                        targetEntityId = id,
                        targetX = newBuilding.centerX,
                        targetY = newBuilding.centerY,
                        path = emptyList()
                    )
                } else u
            }
        } else spent.units

        val fx = VisualEffect(
            id = "fx_${spent.nextEntitySeq + 1}",
            kind = FxKind.BUILD_DUST,
            x = newBuilding.centerX,
            y = newBuilding.centerY,
            life = 0.7f,
            maxLife = 0.7f
        )

        val msg = if (faction == Faction.PLAYER) "بدأ بناء ${type.labelAr}" else spent.statusMessageAr
        return spent.copy(
            buildings = spent.buildings + newBuilding,
            units = updatedUnits,
            effects = spent.effects + fx,
            nextEntitySeq = spent.nextEntitySeq + 2,
            statusMessageAr = msg
        )
    }

    fun queueUnitTraining(state: GameState, faction: Faction, buildingId: String, unitType: UnitType): GameState {
        val b = state.buildings.find { it.id == buildingId && it.faction == faction && it.isComplete } ?: return state
        val bDef = GameConfig.BUILDING_DEFS[b.type] ?: return state
        if (unitType !in bDef.canTrain) return state
        if (b.trainingQueue.size >= 6) return state

        val uDef = GameConfig.UNIT_DEFS[unitType] ?: return state
        val currentPop = populationUsed(state, faction)
        val cap = state.kingdom(faction).populationCap
        if (currentPop >= minOf(cap, state.settings.maxPopulationLimit)) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "بلغت الحد السكاني! ابنِ المزيد من المنازل")
            } else state
        }

        val spent = resourceManager.trySpend(state, faction, uDef.cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لتدريب ${unitType.labelAr}")
        } else state

        val order = TrainingOrder(
            unitType = unitType,
            remainingTime = uDef.trainTimeSec,
            totalTime = uDef.trainTimeSec
        )
        val updatedBuildings = spent.buildings.map {
            if (it.id == buildingId) it.copy(trainingQueue = it.trainingQueue + order) else it
        }
        return spent.copy(
            buildings = updatedBuildings,
            statusMessageAr = if (faction == Faction.PLAYER) "جاري تدريب ${unitType.labelAr}" else spent.statusMessageAr
        )
    }

    fun upgradeBuilding(state: GameState, faction: Faction, buildingId: String): GameState {
        val b = state.buildings.find { it.id == buildingId && it.faction == faction && it.isComplete } ?: return state
        val maxLvl = if (b.type == BuildingType.STORAGE) 5 else 3
        if (b.level >= maxLvl || b.isUpgrading) return state
        val def = GameConfig.BUILDING_DEFS[b.type] ?: return state
        val cost = def.upgradeBaseCost.scale(1f + (b.level - 1) * 0.7f)
        val spent = resourceManager.trySpend(state, faction, cost) ?: return if (faction == Faction.PLAYER) {
            state.copy(statusMessageAr = "الموارد غير كافية لترقية ${b.type.labelAr}")
        } else state

        if (b.type == BuildingType.STORAGE) {
            val durIdx = (b.level - 1).coerceIn(0, GameConfig.STORAGE_UPGRADE_DURATION_SEC.lastIndex)
            val dur = GameConfig.STORAGE_UPGRADE_DURATION_SEC[durIdx]
            val updated = spent.buildings.map {
                if (it.id == buildingId) it.copy(upgradeRemainingSec = dur, upgradeTotalSec = dur) else it
            }
            return spent.copy(
                buildings = updated,
                statusMessageAr = if (faction == Faction.PLAYER) "بدأت ترقية المخزن للمستوى ${b.level + 1}" else spent.statusMessageAr
            )
        }

        val updated = spent.buildings.map {
            if (it.id == buildingId) {
                val newMaxHp = it.maxHp * 1.28f
                it.copy(level = it.level + 1, maxHp = newMaxHp, hp = minOf(newMaxHp, it.hp + newMaxHp * 0.3f))
            } else it
        }
        return spent.copy(
            buildings = updated,
            statusMessageAr = if (faction == Faction.PLAYER) "تمت ترقية ${b.type.labelAr} للمستوى ${b.level + 1}" else spent.statusMessageAr
        )
    }

    fun updateBuildings(state: GameState, dt: Float): GameState {
        var nextSeq = state.nextEntitySeq
        val spawnedUnits = mutableListOf<UnitEntity>()
        val updatedBuildings = mutableListOf<Building>()

        for (b in state.buildings) {
            if (b.hp <= 0f) continue

            // Process training queues for completed buildings
            var queue = b.trainingQueue
            if (b.isComplete && queue.isNotEmpty()) {
                val head = queue.first()
                val speedBonus = 1f + (b.level - 1) * 0.25f
                val rem = head.remainingTime - dt * speedBonus
                if (rem <= 0f) {
                    val uDef = GameConfig.UNIT_DEFS[head.unitType]
                    if (uDef != null) {
                        val angle = (nextSeq * 1.1f) % (Math.PI.toFloat() * 2f)
                        val sx = (b.centerX + kotlin.math.cos(angle) * (b.sizeTiles * 0.65f + 0.9f))
                            .coerceIn(1f, state.worldWidth - 2f)
                        val sy = (b.centerY + kotlin.math.sin(angle) * (b.sizeTiles * 0.65f + 0.9f))
                            .coerceIn(1f, state.worldHeight - 2f)
                        spawnedUnits.add(
                            UnitEntity(
                                id = "u_${nextSeq++}",
                                faction = b.faction,
                                type = head.unitType,
                                x = sx,
                                y = sy,
                                hp = uDef.maxHp,
                                maxHp = uDef.maxHp,
                                activity = UnitActivity.IDLE
                            )
                        )
                    }
                    queue = queue.drop(1)
                } else {
                    queue = listOf(head.copy(remainingTime = rem)) + queue.drop(1)
                }
            }

            var curB = b
            if (curB.upgradeRemainingSec > 0f) {
                val uRem = (curB.upgradeRemainingSec - dt).coerceAtLeast(0f)
                curB = if (uRem <= 0f) {
                    val newMaxHp = curB.maxHp * 1.22f
                    curB.copy(
                        level = curB.level + 1,
                        maxHp = newMaxHp,
                        hp = minOf(newMaxHp, curB.hp + newMaxHp * 0.3f),
                        upgradeRemainingSec = 0f,
                        upgradeTotalSec = 0f
                    )
                } else {
                    curB.copy(upgradeRemainingSec = uRem)
                }
            }

            updatedBuildings.add(curB.copy(trainingQueue = queue, attackCooldown = (curB.attackCooldown - dt).coerceAtLeast(0f)))
        }

        val playerPop = recalcPopCap(updatedBuildings, Faction.PLAYER)
        val enemyPop = recalcPopCap(updatedBuildings, Faction.ENEMY)

        val playerHasTC = updatedBuildings.any { it.faction == Faction.PLAYER && it.type == BuildingType.TOWN_CENTER }
        val enemyHasTC = updatedBuildings.any { it.faction == Faction.ENEMY && it.type == BuildingType.TOWN_CENTER }

        val outcome = when {
            state.outcome != MatchOutcome.ONGOING -> state.outcome
            !enemyHasTC -> MatchOutcome.VICTORY
            !playerHasTC -> MatchOutcome.DEFEAT
            else -> MatchOutcome.ONGOING
        }

        return state.copy(
            buildings = updatedBuildings,
            units = state.units + spawnedUnits,
            nextEntitySeq = nextSeq,
            playerKingdom = state.playerKingdom.copy(populationCap = playerPop, defeated = !playerHasTC),
            enemyKingdom = state.enemyKingdom.copy(populationCap = enemyPop, defeated = !enemyHasTC),
            outcome = outcome,
            statusMessageAr = when (outcome) {
                MatchOutcome.VICTORY -> "انتصار! تم تدمير المركز المدني للعدو"
                MatchOutcome.DEFEAT -> "هزيمة! سقط المركز المدني لمملكتك"
                MatchOutcome.ONGOING -> state.statusMessageAr
            }
        )
    }

    fun recalcPopCap(buildings: List<Building>, faction: Faction): Int {
        val bonus = buildings
            .filter { it.faction == faction && it.isComplete }
            .sumOf { b ->
                val defBonus = GameConfig.BUILDING_DEFS[b.type]?.populationBonus ?: 0
                if (b.type == BuildingType.HOUSE) defBonus + (b.level - 1) * 3 else defBonus
            }
        return (4 + bonus).coerceAtLeast(GameConfig.MAX_POPULATION_BASE - 4)
    }

    fun populationUsed(state: GameState, faction: Faction): Int {
        val activeUnits = state.units.count { it.faction == faction }
        val queued = state.buildings
            .filter { it.faction == faction }
            .sumOf { it.trainingQueue.size }
        return activeUnits + queued
    }
}
