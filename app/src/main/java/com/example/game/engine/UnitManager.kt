package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.AttackPriority
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitStance
import com.example.game.model.UnitType
import com.example.game.model.VisualEffect
import kotlin.math.hypot

class UnitManager(
    private val pathfindingManager: PathfindingManager,
    private val resourceManager: ResourceManager,
    private val agricultureManager: AgricultureManager,
    private val territoryManager: TerritoryManager,
    private val peaceWarManager: PeaceWarManager? = null,
    private val diplomacyManager: DiplomacyManager = DiplomacyManager()
) {

    /**
     * Strict idle worker detection:
     * A worker is NOT idle if gathering, building, repairing, transporting resources,
     * farming, moving toward an assigned task, loaded in Roc, or assigned to any active farm cycle.
     */
    fun getIdleWorkers(state: GameState, faction: Faction = Faction.PLAYER): List<UnitEntity> {
        val activeFarmWorkers = state.buildings
            .filter { it.faction == faction && it.type == BuildingType.FARM && it.isComplete }
            .mapNotNull { it.farmState?.assignedWorkerId }
            .toSet()

        return state.units.filter { u ->
            u.faction == faction &&
                u.type == UnitType.WORKER &&
                u.activity == UnitActivity.IDLE &&
                u.carryingAmount == 0 &&
                u.targetEntityId == null &&
                u.targetX == null &&
                u.targetY == null &&
                u.id !in activeFarmWorkers
        }
    }

    fun updateUnits(state: GameState, chunks: ChunkManager, dt: Float): GameState {
        var nodes = state.resourceNodes
        val buildings = state.buildings.toMutableList()
        val units = state.units.toMutableList()
        val effects = state.effects.toMutableList()
        var seq = state.nextEntitySeq
        var nextPlayerRes = state.playerKingdom.resources
        var nextEnemyRes = state.enemyKingdom.resources
        val playerCap = resourceManager.storageCapacityPerResource(state, Faction.PLAYER)
        val enemyCap = resourceManager.storageCapacityPerResource(state, Faction.ENEMY)

        fun deposit(faction: Faction, type: ResourceType, amount: Int): Int {
            return if (faction == Faction.PLAYER) {
                val cur = nextPlayerRes[type]
                val nextVal = (cur + amount).coerceAtMost(playerCap)
                val added = (nextVal - cur).coerceAtLeast(0)
                nextPlayerRes = nextPlayerRes.withAdded(type, added)
                added
            } else {
                val cur = nextEnemyRes[type]
                val nextVal = (cur + amount).coerceAtMost(enemyCap)
                val added = (nextVal - cur).coerceAtLeast(0)
                nextEnemyRes = nextEnemyRes.withAdded(type, added)
                added
            }
        }

        for (i in units.indices) {
            var u = units[i]
            if (u.hp <= 0f || u.activity == UnitActivity.LOADED_IN_ROC) continue

            val def = GameConfig.UNIT_DEFS[u.type] ?: continue
            val kingdom = state.kingdom(u.faction)
            val speedMult = 1f + kingdom.researchLevel(ResearchType.UNIT_SPEED) * 0.12f
            val moveSpeed = def.speed * speedMult
            val difficultyGatherBonus = if (u.faction == Faction.ENEMY) {
                GameConfig.AI_DIFFICULTY[state.difficulty]?.gatherBonus ?: 1.0f
            } else 1.0f
            val gatherMult = resourceManager.gatherSpeedMultiplier(kingdom) * difficultyGatherBonus
            val carryBonus = resourceManager.workerCarryBonus(kingdom)

            val anim = (u.animPhase + dt * (if (u.targetX != null) 7f else 2f)) % (Math.PI.toFloat() * 2f)
            u = u.copy(animPhase = anim)

            when (u.activity) {
                UnitActivity.IDLE -> {
                    val outside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)
                    u = u.copy(isDeployedOutside = outside)
                }

                UnitActivity.HOLDING -> {
                    val outside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)
                    u = u.copy(targetX = null, targetY = null, path = emptyList(), isDeployedOutside = outside)
                }

                UnitActivity.GUARDING -> {
                    if (u.targetX != null && u.targetY != null) {
                        u = moveAlongTarget(u, state, chunks, moveSpeed, dt)
                    }
                    val outside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)
                    u = u.copy(isDeployedOutside = outside)
                }

                UnitActivity.MOVING -> {
                    u = moveAlongTarget(u, state, chunks, moveSpeed, dt)
                    val outside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)
                    u = u.copy(isDeployedOutside = outside)
                    if (u.targetX == null) {
                        u = u.copy(
                            activity = UnitActivity.IDLE,
                            isAttackMoving = false,
                            attackMoveX = null,
                            attackMoveY = null
                        )
                    }
                }

                UnitActivity.RETREATING -> {
                    if (territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)) {
                        u = u.copy(activity = UnitActivity.IDLE, targetX = null, targetY = null, path = emptyList(), isDeployedOutside = false)
                    } else {
                        u = moveAlongTarget(u, state, chunks, moveSpeed * 1.1f, dt)
                        u = u.copy(isDeployedOutside = true)
                    }
                }

                UnitActivity.ATTACKING -> {
                    val tx = u.targetX
                    val ty = u.targetY
                    if (tx != null && ty != null) {
                        val dist = hypot(tx - u.x, ty - u.y)
                        if (dist > def.attackRange * 0.9f) {
                            u = moveAlongTarget(u, state, chunks, moveSpeed, dt)
                        }
                    }
                    u = u.copy(isDeployedOutside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y))
                }

                UnitActivity.REPAIRING -> {
                    val bIdx = buildings.indexOfFirst { it.id == u.targetEntityId && it.isComplete && it.hp < it.maxHp }
                    if (bIdx < 0) {
                        u = u.copy(activity = UnitActivity.IDLE, targetEntityId = null, targetX = null, targetY = null)
                    } else {
                        val b = buildings[bIdx]
                        val dist = hypot(b.centerX - u.x, b.centerY - u.y)
                        if (dist > b.sizeTiles * 0.65f + 0.9f) {
                            u = moveAlongTarget(u.copy(targetX = b.centerX, targetY = b.centerY), state, chunks, moveSpeed, dt)
                        } else {
                            buildings[bIdx] = b.copy(hp = (b.hp + dt * 22f * gatherMult).coerceAtMost(b.maxHp))
                        }
                    }
                }

                UnitActivity.BUILDING -> {
                    val bIdx = buildings.indexOfFirst { it.id == u.targetEntityId && !it.isComplete }
                    if (bIdx < 0) {
                        val builtFarm = buildings.find { it.id == u.targetEntityId && it.type == BuildingType.FARM }
                        u = if (builtFarm != null) {
                            val bFIdx = buildings.indexOfFirst { it.id == builtFarm.id }
                            if (bFIdx >= 0 && builtFarm.farmState?.assignedWorkerId == null) {
                                buildings[bFIdx] = builtFarm.copy(
                                    farmState = (builtFarm.farmState ?: com.example.game.model.FarmState()).copy(assignedWorkerId = u.id)
                                )
                            }
                            u.copy(activity = UnitActivity.FARMING, targetX = builtFarm.centerX, targetY = builtFarm.centerY)
                        } else {
                            u.copy(activity = UnitActivity.IDLE, targetEntityId = null, targetX = null, targetY = null)
                        }
                    } else {
                        val b = buildings[bIdx]
                        val dist = hypot(b.centerX - u.x, b.centerY - u.y)
                        if (dist > b.sizeTiles * 0.65f + 0.9f) {
                            u = moveAlongTarget(u.copy(targetX = b.centerX, targetY = b.centerY), state, chunks, moveSpeed, dt)
                        } else {
                            val bDef = GameConfig.BUILDING_DEFS[b.type]
                            val buildTime = bDef?.buildTimeSec ?: 8f
                            val delta = (dt * gatherMult) / buildTime
                            val np = (b.buildProgress + delta).coerceAtMost(1f)
                            val newHp = (b.hp + b.maxHp * delta).coerceAtMost(b.maxHp)
                            val done = np >= 1f
                            buildings[bIdx] = b.copy(
                                buildProgress = np,
                                hp = newHp,
                                isComplete = done
                            )
                            if (done) {
                                effects.add(VisualEffect("fx_${seq++}", FxKind.BUILD_DUST, b.centerX, b.centerY, 0.7f, 0.7f))
                            }
                        }
                    }
                }

                UnitActivity.FARMING -> {
                    val farm = buildings.find { it.id == u.targetEntityId && it.type == BuildingType.FARM && it.isComplete }
                    if (farm == null) {
                        u = u.copy(activity = UnitActivity.IDLE, targetEntityId = null, targetX = null, targetY = null)
                    } else {
                        val dist = hypot(farm.centerX - u.x, farm.centerY - u.y)
                        if (dist > 1.3f) {
                            u = moveAlongTarget(u.copy(targetX = farm.centerX, targetY = farm.centerY), state, chunks, moveSpeed, dt)
                        }
                    }
                }

                UnitActivity.GATHERING -> {
                    val node = nodes.find { it.id == u.targetEntityId }
                    if (node == null || node.isDepleted || node.remaining <= 0) {
                        val fallback = resourceManager.nearestNode(nodes, u.carryingType ?: node?.type, u.x, u.y)
                        u = if (fallback != null && hypot(fallback.tileX + 0.5f - u.x, fallback.tileY + 0.5f - u.y) < 18f) {
                            u.copy(targetEntityId = fallback.id, targetX = fallback.tileX + 0.5f, targetY = fallback.tileY + 0.5f, path = emptyList())
                        } else {
                            u.copy(activity = UnitActivity.IDLE, targetEntityId = null, targetX = null, targetY = null)
                        }
                    } else {
                        val nx = node.tileX + 0.5f
                        val ny = node.tileY + 0.5f
                        val dist = hypot(nx - u.x, ny - u.y)
                        if (dist > 1.35f) {
                            u = moveAlongTarget(u.copy(targetX = nx, targetY = ny), state, chunks, moveSpeed, dt)
                        } else {
                            val rDef = GameConfig.RESOURCE_DEFS[node.type]
                            val siteDef = GameConfig.resourceSiteLevelDef(node.level)
                            val dur = (rDef?.gatherDurationSec ?: 2.2f) / (gatherMult * siteDef.productionSpeedMult)
                            val timer = u.gatherTimer + dt
                            if (timer >= dur) {
                                val takeAmt = ((rDef?.carryCapacity ?: 12) * carryBonus * siteDef.extractionEfficiency).toInt()
                                val (newNodes, taken) = resourceManager.depleteNode(nodes, node.id, takeAmt)
                                nodes = newNodes
                                val storage = findNearestReachableStorage(buildings, chunks, u.faction, u.x, u.y)
                                effects.add(VisualEffect("fx_${seq++}", FxKind.GATHER_SPARK, nx, ny, 0.45f, 0.45f))
                                u = u.copy(
                                    gatherTimer = 0f,
                                    carryingType = node.type,
                                    carryingAmount = taken,
                                    activity = UnitActivity.RETURNING_RESOURCE,
                                    targetX = storage?.centerX,
                                    targetY = storage?.centerY,
                                    path = emptyList()
                                )
                            } else {
                                u = u.copy(gatherTimer = timer, facingRight = nx >= u.x)
                            }
                        }
                    }
                }

                UnitActivity.RETURNING_RESOURCE -> {
                    val storage = findNearestReachableStorage(buildings, chunks, u.faction, u.x, u.y)
                    if (storage == null) {
                        u = u.copy(activity = UnitActivity.IDLE)
                    } else {
                        val dist = hypot(storage.centerX - u.x, storage.centerY - u.y)
                        if (dist > storage.sizeTiles * 0.65f + 1.0f) {
                            u = moveAlongTarget(u.copy(targetX = storage.centerX, targetY = storage.centerY), state, chunks, moveSpeed, dt)
                        } else {
                            val cType = u.carryingType
                            val cAmt = u.carryingAmount
                            if (cType != null && cAmt > 0) {
                                val added = deposit(u.faction, cType, cAmt)
                                val popText = if (added > 0) "+$added ${cType.labelAr}" else "المخزن ممتلئ"
                                effects.add(
                                    VisualEffect(
                                        id = "fx_${seq++}",
                                        kind = FxKind.TEXT_POP,
                                        x = storage.centerX,
                                        y = storage.centerY - 0.8f,
                                        life = 0.85f,
                                        maxLife = 0.85f,
                                        label = popText
                                    )
                                )
                            }
                            val farmTarget = buildings.find { it.id == u.targetEntityId && it.type == BuildingType.FARM }
                            val nodeTarget = nodes.find { it.id == u.targetEntityId && !it.isDepleted && it.remaining > 0 }
                            u = when {
                                farmTarget != null -> u.copy(
                                    carryingAmount = 0,
                                    activity = UnitActivity.FARMING,
                                    targetX = farmTarget.centerX,
                                    targetY = farmTarget.centerY,
                                    path = emptyList()
                                )
                                nodeTarget != null -> u.copy(
                                    carryingAmount = 0,
                                    activity = UnitActivity.GATHERING,
                                    targetX = nodeTarget.tileX + 0.5f,
                                    targetY = nodeTarget.tileY + 0.5f,
                                    path = emptyList()
                                )
                                else -> {
                                    val nextNode = cType?.let { resourceManager.nearestNode(nodes, it, u.x, u.y) }
                                    if (nextNode != null) {
                                        u.copy(
                                            carryingAmount = 0,
                                            activity = UnitActivity.GATHERING,
                                            targetEntityId = nextNode.id,
                                            targetX = nextNode.tileX + 0.5f,
                                            targetY = nextNode.tileY + 0.5f,
                                            path = emptyList()
                                        )
                                    } else {
                                        u.copy(carryingAmount = 0, carryingType = null, activity = UnitActivity.IDLE, targetX = null, targetY = null)
                                    }
                                }
                            }
                        }
                    }
                }

                UnitActivity.LOADED_IN_ROC -> Unit
            }

            units[i] = u
        }

        applySoftSeparation(units, state)

        return state.copy(
            units = units,
            buildings = buildings,
            resourceNodes = nodes,
            effects = effects.takeLast(60),
            nextEntitySeq = seq,
            playerKingdom = state.playerKingdom.copy(resources = nextPlayerRes),
            enemyKingdom = state.enemyKingdom.copy(resources = nextEnemyRes)
        )
    }

    /**
     * Picks the nearest completed Storage/TownCenter that is walkable and reachable by pathfinding.
     */
    private fun findNearestReachableStorage(
        buildings: List<com.example.game.model.Building>,
        chunks: ChunkManager,
        faction: Faction,
        x: Float,
        y: Float
    ): com.example.game.model.Building? {
        val candidates = buildings
            .filter {
                it.faction == faction && it.isComplete &&
                    (it.type == BuildingType.STORAGE ||
                        it.type == BuildingType.TOWN_CENTER ||
                        it.type == BuildingType.SETTLEMENT_CENTER)
            }
            .sortedBy {
                val dx = it.centerX - x
                val dy = it.centerY - y
                dx * dx + dy * dy
            }
        if (candidates.size <= 1) return candidates.firstOrNull()
        // Verify reachability for nearest candidates; fall back cleanly to closest if path search capped
        return candidates.firstOrNull { b ->
            val path = pathfindingManager.findPath(chunks, x, y, b.centerX, b.centerY, maxNodes = 160)
            path.isNotEmpty()
        } ?: candidates.firstOrNull()
    }

    private fun moveAlongTarget(u: UnitEntity, state: GameState, chunks: ChunkManager, speed: Float, dt: Float): UnitEntity {
        val tx = u.targetX ?: return u
        val ty = u.targetY ?: return u

        var path = u.path
        if (path.isEmpty()) {
            val d = hypot(tx - u.x, ty - u.y)
            if (d <= 0.35f) return u.copy(targetX = null, targetY = null, path = emptyList())
            path = pathfindingManager.findPath(chunks, u.x, u.y, tx, ty)
        }

        val wp = path.firstOrNull() ?: return u.copy(targetX = null, targetY = null, path = emptyList())
        val dx = wp.x - u.x
        val dy = wp.y - u.y
        val dist = hypot(dx, dy)
        val step = speed * dt

        val alreadyInProtected = territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, u.x, u.y)
        val alreadyInFort = isBlockedByFortification(state, u.faction, u.x, u.y, u.effectiveKingdomId)
        return if (dist <= step + 0.08f) {
            val nx = wp.x.coerceIn(0.6f, chunks.worldWidth - 0.6f)
            val ny = wp.y.coerceIn(0.6f, chunks.worldHeight - 0.6f)
            if (!alreadyInProtected && territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, nx, ny)) {
                return u.copy(
                    targetX = null,
                    targetY = null,
                    path = emptyList(),
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null
                )
            }
            if (!alreadyInFort && isBlockedByFortification(state, u.faction, nx, ny, u.effectiveKingdomId)) {
                return u.copy(
                    targetX = null,
                    targetY = null,
                    path = emptyList()
                )
            }
            val rest = path.drop(1)
            u.copy(
                x = nx,
                y = ny,
                path = rest,
                targetX = if (rest.isEmpty()) null else u.targetX,
                targetY = if (rest.isEmpty()) null else u.targetY,
                facingRight = if (kotlin.math.abs(dx) > 0.03f) dx >= 0f else u.facingRight
            )
        } else {
            val nx = (u.x + (dx / dist) * step).coerceIn(0.6f, chunks.worldWidth - 0.6f)
            val ny = (u.y + (dy / dist) * step).coerceIn(0.6f, chunks.worldHeight - 0.6f)
            if (!alreadyInProtected && territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, nx, ny)) {
                return u.copy(
                    targetX = null,
                    targetY = null,
                    path = emptyList(),
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null
                )
            }
            if (!alreadyInFort && isBlockedByFortification(state, u.faction, nx, ny, u.effectiveKingdomId)) {
                return u.copy(
                    targetX = null,
                    targetY = null,
                    path = emptyList()
                )
            }
            u.copy(
                x = nx,
                y = ny,
                path = path,
                facingRight = if (kotlin.math.abs(dx) > 0.03f) dx >= 0f else u.facingRight
            )
        }
    }

    /**
     * Completed WALL blocks all ground units; completed GATE lets friendly & allied kingdom units pass
     * while blocking hostile units (including rival enemy kingdoms) until destroyed.
     */
    fun isBlockedByFortification(
        state: GameState,
        faction: Faction,
        x: Float,
        y: Float,
        ownerKingdomId: String = ""
    ): Boolean {
        return state.buildings.any { b ->
            if (!b.isComplete || b.hp <= 0f) return@any false
            val blocksThisUnit = when (b.type) {
                BuildingType.WALL -> true
                BuildingType.GATE -> diplomacyManager.areHostile(state, b.faction, b.ownerKingdomId, faction, ownerKingdomId)
                else -> false
            }
            blocksThisUnit &&
                x >= b.tileX + 0.05f && x <= b.tileX + b.sizeTiles - 0.05f &&
                y >= b.tileY + 0.05f && y <= b.tileY + b.sizeTiles - 0.05f
        }
    }

    private fun applySoftSeparation(units: MutableList<UnitEntity>, state: GameState) {
        val worldW = state.worldWidth
        val worldH = state.worldHeight
        val count = units.size
        if (count < 2) return

        // Spatial hash grid (cell size 1.5 tiles) keeps separation fast even with large armies
        val cellSize = 1.5f
        val buckets = HashMap<Long, MutableList<Int>>(count)
        for (i in 0 until count) {
            val u = units[i]
            if (u.activity == UnitActivity.LOADED_IN_ROC) continue
            val cx = (u.x / cellSize).toInt()
            val cy = (u.y / cellSize).toInt()
            val key = (cx.toLong() shl 32) or (cy.toLong() and 0xFFFFFFFFL)
            buckets.getOrPut(key) { ArrayList(4) }.add(i)
        }

        val pushes = ArrayList<Pair<Float, Float>>(count)
        for (i in 0 until count) {
            val a = units[i]
            if (a.activity == UnitActivity.LOADED_IN_ROC || a.activity == UnitActivity.HOLDING) {
                pushes.add(0f to 0f)
                continue
            }
            val aMilitary = a.type != UnitType.WORKER
            val cx = (a.x / cellSize).toInt()
            val cy = (a.y / cellSize).toInt()
            var px = 0f
            var py = 0f
            for (ox in -1..1) {
                for (oy in -1..1) {
                    val key = ((cx + ox).toLong() shl 32) or ((cy + oy).toLong() and 0xFFFFFFFFL)
                    val list = buckets[key] ?: continue
                    for (j in list) {
                        if (i == j) continue
                        val b = units[j]
                        val minDist = if (aMilitary && b.type != UnitType.WORKER) 0.98f else 0.78f
                        val dx = a.x - b.x
                        val dy = a.y - b.y
                        val d2 = dx * dx + dy * dy
                        if (d2 < minDist * minDist) {
                            if (d2 < 0.0001f) {
                                // Deterministic golden-angle spread breaks exact stacking
                                val angle = (i * 2.39996f)
                                px += kotlin.math.cos(angle) * 0.14f
                                py += kotlin.math.sin(angle) * 0.14f
                            } else {
                                val sq = kotlin.math.sqrt(d2)
                                val push = (minDist - sq) * 0.24f
                                px += (dx / sq) * push
                                py += (dy / sq) * push
                            }
                        }
                    }
                }
            }
            val mag = hypot(px, py)
            if (mag > 0.20f) {
                val scale = 0.20f / mag
                pushes.add((px * scale) to (py * scale))
            } else {
                pushes.add(px to py)
            }
        }

        for (i in 0 until count) {
            val (px, py) = pushes[i]
            if (px == 0f && py == 0f) continue
            val a = units[i]
            val nx = (a.x + px).coerceIn(0.6f, worldW - 0.6f)
            val ny = (a.y + py).coerceIn(0.6f, worldH - 0.6f)
            val alreadyProtected = territoryManager.isInEnemyProtectedMainKingdom(state, a.faction, a.x, a.y)
            val alreadyInFort = isBlockedByFortification(state, a.faction, a.x, a.y, a.effectiveKingdomId)
            val entersProtected = !alreadyProtected && territoryManager.isInEnemyProtectedMainKingdom(state, a.faction, nx, ny)
            val entersFort = !alreadyInFort && isBlockedByFortification(state, a.faction, nx, ny, a.effectiveKingdomId)
            if (!entersProtected && !entersFort) {
                units[i] = a.copy(x = nx, y = ny)
            }
        }
    }

    private fun isTargetInsideProtectedMainKingdom(
        state: GameState,
        attackerFaction: Faction,
        targetId: String,
        tx: Float,
        ty: Float,
        attackerKingdomId: String = ""
    ): Boolean {
        val targetUnit = state.units.find { it.id == targetId }
        if (targetUnit != null && targetUnit.effectiveKingdomId != com.example.game.model.effectiveKingdomId(attackerFaction, attackerKingdomId)) {
            if (peaceWarManager?.isUnitProtectedByDiplomacy(state, attackerFaction, attackerKingdomId, targetUnit) == true) return true
        }
        val targetBld = state.buildings.find { it.id == targetId }
        if (targetBld != null && targetBld.effectiveKingdomId != com.example.game.model.effectiveKingdomId(attackerFaction, attackerKingdomId)) {
            if (peaceWarManager?.isBuildingProtectedByDiplomacy(state, attackerFaction, attackerKingdomId, targetBld) == true) return true
        }
        return territoryManager.isInEnemyProtectedMainKingdom(state, attackerFaction, tx, ty)
    }

    fun issueMoveOrder(state: GameState, unitIds: Set<String>, destX: Float, destY: Float): GameState {
        var blockedByPeace = false
        val exposedFactions = mutableSetOf<Faction>()
        val updated = state.units.mapIndexed { idx, u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else {
                val rawTx = destX.coerceIn(1f, state.worldWidth - 2f)
                val rawTy = destY.coerceIn(1f, state.worldHeight - 2f)
                val (safeBaseX, safeBaseY) = if (territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, rawTx, rawTy)) {
                    blockedByPeace = true
                    territoryManager.findSafePointOutsideProtectedKingdom(state, u.faction, rawTx, rawTy, buffer = 1.15f)
                } else {
                    rawTx to rawTy
                }
                val offsetX = ((idx % 3) - 1) * 0.7f
                val offsetY = ((idx / 3) % 3 - 1) * 0.7f
                val tx = (safeBaseX + offsetX).coerceIn(1f, state.worldWidth - 2f)
                val ty = (safeBaseY + offsetY).coerceIn(1f, state.worldHeight - 2f)
                val finalPos = if (territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, tx, ty)) {
                    safeBaseX to safeBaseY
                } else {
                    tx to ty
                }
                if (u.type.isMilitary && !territoryManager.isInsideKingdom(state, u.faction, finalPos.first, finalPos.second)) {
                    exposedFactions.add(u.faction)
                }
                u.copy(
                    activity = UnitActivity.MOVING,
                    stance = UnitStance.NORMAL,
                    guardX = null,
                    guardY = null,
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null,
                    targetX = finalPos.first,
                    targetY = finalPos.second,
                    targetEntityId = null,
                    path = emptyList(),
                    manuallyStopped = false
                )
            }
        }
        var next = state.copy(units = updated)
        exposedFactions.forEach { faction ->
            next = peaceWarManager?.exposeKingdomForOffensive(next, faction) ?: next
        }
        if (blockedByPeace) {
            next = next.copy(statusMessageAr = "مملكة العدو محمية بالسلام — تم إيقاف الوحدات عند الحدود للمراقبة فقط")
        }
        return next
    }

    fun issueAttackMoveOrder(state: GameState, unitIds: Set<String>, destX: Float, destY: Float): GameState {
        var blockedByPeace = false
        val exposedFactions = mutableSetOf<Faction>()
        val updated = state.units.mapIndexed { idx, u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else {
                val rawTx = destX.coerceIn(1f, state.worldWidth - 2f)
                val rawTy = destY.coerceIn(1f, state.worldHeight - 2f)
                val (safeBaseX, safeBaseY) = if (territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, rawTx, rawTy)) {
                    blockedByPeace = true
                    territoryManager.findSafePointOutsideProtectedKingdom(state, u.faction, rawTx, rawTy, buffer = 1.15f)
                } else {
                    rawTx to rawTy
                }
                val offsetX = ((idx % 3) - 1) * 0.7f
                val offsetY = ((idx / 3) % 3 - 1) * 0.7f
                val tx = (safeBaseX + offsetX).coerceIn(1f, state.worldWidth - 2f)
                val ty = (safeBaseY + offsetY).coerceIn(1f, state.worldHeight - 2f)
                val finalPos = if (territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, tx, ty)) {
                    safeBaseX to safeBaseY
                } else {
                    tx to ty
                }
                if (u.type.isMilitary && !territoryManager.isInsideKingdom(state, u.faction, finalPos.first, finalPos.second)) {
                    exposedFactions.add(u.faction)
                }
                u.copy(
                    activity = UnitActivity.MOVING,
                    stance = UnitStance.NORMAL,
                    guardX = null,
                    guardY = null,
                    isAttackMoving = true,
                    attackMoveX = finalPos.first,
                    attackMoveY = finalPos.second,
                    targetX = finalPos.first,
                    targetY = finalPos.second,
                    targetEntityId = null,
                    path = emptyList(),
                    manuallyStopped = false
                )
            }
        }
        var next = state.copy(units = updated, statusMessageAr = "تم أمر الوحدات بالتحرك والهجوم")
        exposedFactions.forEach { faction ->
            next = peaceWarManager?.exposeKingdomForOffensive(next, faction) ?: next
        }
        if (blockedByPeace) {
            next = next.copy(statusMessageAr = "مملكة العدو محمية بالسلام — تم إيقاف الهجوم عند الحدود")
        }
        return next
    }

    fun issueHoldPositionOrder(state: GameState, unitIds: Set<String>): GameState {
        val updated = state.units.map { u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else u.copy(
                activity = UnitActivity.HOLDING,
                stance = UnitStance.HOLD_POSITION,
                guardX = null,
                guardY = null,
                isAttackMoving = false,
                attackMoveX = null,
                attackMoveY = null,
                targetEntityId = null,
                targetX = null,
                targetY = null,
                path = emptyList(),
                manuallyStopped = false
            )
        }
        return state.copy(units = updated, statusMessageAr = "أُمرت الوحدات بالثبات في مواقعها")
    }

    fun issueStopOrder(state: GameState, unitIds: Set<String>): GameState {
        val updated = state.units.map { u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else u.copy(
                activity = UnitActivity.IDLE,
                stance = UnitStance.NORMAL,
                guardX = null,
                guardY = null,
                isAttackMoving = false,
                attackMoveX = null,
                attackMoveY = null,
                targetEntityId = null,
                targetX = null,
                targetY = null,
                path = emptyList(),
                manuallyStopped = u.type == UnitType.WORKER
            )
        }
        return state.copy(units = updated, statusMessageAr = "تم إيقاف الوحدات المحددة")
    }

    fun issueGuardLocationOrder(state: GameState, unitIds: Set<String>, guardX: Float, guardY: Float): GameState {
        val rawGx = guardX.coerceIn(1f, state.worldWidth - 2f)
        val rawGy = guardY.coerceIn(1f, state.worldHeight - 2f)
        var blockedByPeace = false
        val exposedFactions = mutableSetOf<Faction>()
        val updated = state.units.mapIndexed { idx, u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else {
                val (gx, gy) = if (territoryManager.isInEnemyProtectedMainKingdom(state, u.faction, rawGx, rawGy)) {
                    blockedByPeace = true
                    territoryManager.findSafePointOutsideProtectedKingdom(state, u.faction, rawGx, rawGy, buffer = 1.15f)
                } else {
                    rawGx to rawGy
                }
                val offsetX = ((idx % 3) - 1) * 0.65f
                val offsetY = ((idx / 3) % 3 - 1) * 0.65f
                val ux = (gx + offsetX).coerceIn(1f, state.worldWidth - 2f)
                val uy = (gy + offsetY).coerceIn(1f, state.worldHeight - 2f)
                if (u.type.isMilitary && !territoryManager.isInsideKingdom(state, u.faction, ux, uy)) {
                    exposedFactions.add(u.faction)
                }
                u.copy(
                    activity = UnitActivity.GUARDING,
                    stance = UnitStance.GUARD,
                    guardX = ux,
                    guardY = uy,
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null,
                    targetEntityId = null,
                    targetX = ux,
                    targetY = uy,
                    path = emptyList()
                )
            }
        }
        var next = state.copy(units = updated, statusMessageAr = "تم إسناد مهمة حراسة الموقع للوحدات المحددة")
        exposedFactions.forEach { faction ->
            next = peaceWarManager?.exposeKingdomForOffensive(next, faction) ?: next
        }
        if (blockedByPeace) {
            next = next.copy(statusMessageAr = "مملكة العدو محمية بالسلام — تم تمركز الحرس خارج حدودها")
        }
        return next
    }

    fun issueRetreatOrder(state: GameState, unitIds: Set<String>): GameState {
        var count = 0
        val updated = state.units.map { u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else {
                count++
                val home = state.kingdom(u.faction).territory
                u.copy(
                    activity = UnitActivity.RETREATING,
                    stance = UnitStance.NORMAL,
                    guardX = null,
                    guardY = null,
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null,
                    targetEntityId = null,
                    targetX = home.centerX,
                    targetY = home.centerY,
                    path = emptyList()
                )
            }
        }
        return state.copy(
            units = updated,
            statusMessageAr = if (count > 0) "انسحاب $count وحدة إلى داخل حدود المملكة" else state.statusMessageAr
        )
    }

    fun issueGroupTargetAttackOrder(
        state: GameState,
        unitIds: Set<String>,
        targetId: String,
        tx: Float,
        ty: Float
    ): GameState {
        val firstAttacker = state.units.firstOrNull { it.id in unitIds && it.type.isMilitary && it.activity != UnitActivity.LOADED_IN_ROC }
            ?: return state.copy(statusMessageAr = "لا توجد وحدات عسكرية محددة للهجوم الجماعي")
        if (isTargetInsideProtectedMainKingdom(state, firstAttacker.faction, targetId, tx, ty, firstAttacker.ownerKingdomId)) {
            return state.copy(statusMessageAr = "هذه المملكة محمية بالسلام أو محايدة/حليفة — أعلن الحرب أولاً أو استكشف فقط")
        }
        var count = 0
        val exposedFactions = mutableSetOf<Faction>()
        val updated = state.units.map { u ->
            if (u.id in unitIds && u.type.isMilitary && u.activity != UnitActivity.LOADED_IN_ROC) {
                count++
                if (!territoryManager.isInsideKingdom(state, u.faction, tx, ty)) {
                    exposedFactions.add(u.faction)
                }
                u.copy(
                    activity = UnitActivity.ATTACKING,
                    stance = UnitStance.NORMAL,
                    guardX = null,
                    guardY = null,
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null,
                    targetEntityId = targetId,
                    targetX = tx,
                    targetY = ty,
                    path = emptyList()
                )
            } else u
        }
        var next = state.copy(
            units = updated,
            statusMessageAr = if (count > 0) "هجوم جماعي مركز لـ $count وحدة على الهدف!" else "لا توجد وحدات عسكرية محددة للهجوم الجماعي"
        )
        exposedFactions.forEach { faction ->
            next = peaceWarManager?.exposeKingdomForOffensive(next, faction) ?: next
        }
        return next
    }

    fun issuePriorityOrder(
        state: GameState,
        unitIds: Set<String>,
        priority: AttackPriority
    ): GameState {
        var count = 0
        val updated = state.units.map { u ->
            if (u.id in unitIds && u.type.isMilitary && u.activity != UnitActivity.LOADED_IN_ROC) {
                count++
                u.copy(
                    attackPriority = priority,
                    targetEntityId = null,
                    path = emptyList()
                )
            } else u
        }
        val msg = when {
            count == 0 -> "لا توجد وحدات عسكرية محددة لتغيير الأولوية"
            priority == AttackPriority.TOWERS -> "أولوية الهجوم: الأبراج الدفاعية ($count وحدة)"
            priority == AttackPriority.ECONOMIC -> "أولوية الهجوم: المباني الاقتصادية ($count وحدة)"
            else -> "أولوية الهجوم: متوازن ($count وحدة)"
        }
        return state.copy(units = updated, statusMessageAr = msg)
    }

    fun requestReinforcements(
        state: GameState,
        faction: Faction,
        destX: Float,
        destY: Float,
        excludeIds: Set<String> = emptySet()
    ): GameState {
        val candidates = state.units.filter { u ->
            u.faction == faction &&
                u.type.isMilitary &&
                u.id !in excludeIds &&
                u.activity != UnitActivity.LOADED_IN_ROC &&
                u.activity != UnitActivity.ATTACKING &&
                territoryManager.isInsideKingdom(state, faction, u.x, u.y)
        }.map { it.id }.toSet()

        if (candidates.isEmpty()) {
            return if (faction == Faction.PLAYER) {
                state.copy(statusMessageAr = "لا توجد تعزيزات احتياطية داخل المملكة — درّب المزيد من الجنود بالثكنة")
            } else state
        }

        val moved = issueAttackMoveOrder(state, candidates, destX, destY)
        return if (faction == Faction.PLAYER) {
            moved.copy(statusMessageAr = "تم إرسال ${candidates.size} وحدة كتعزيزات عسكرية!")
        } else moved
    }

    fun issueBuildOrder(state: GameState, workerIds: Set<String>, buildingId: String): GameState {
        val b = state.buildings.find { it.id == buildingId && !it.isComplete } ?: return state
        var dispatched = 0
        val updated = state.units.map { u ->
            if (u.id in workerIds && u.type == UnitType.WORKER && u.activity != UnitActivity.LOADED_IN_ROC) {
                dispatched++
                u.copy(
                    activity = UnitActivity.BUILDING,
                    stance = UnitStance.NORMAL,
                    guardX = null,
                    guardY = null,
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null,
                    targetEntityId = buildingId,
                    targetX = b.centerX,
                    targetY = b.centerY,
                    path = emptyList(),
                    manuallyStopped = false
                )
            } else u
        }
        return if (dispatched > 0) {
            state.copy(units = updated, statusMessageAr = "تم إرسال العمال لإكمال ${b.type.labelAr}")
        } else state
    }

    fun issueRepairOrder(state: GameState, workerIds: Set<String>, buildingId: String): GameState {
        val b = state.buildings.find { it.id == buildingId && it.isComplete && it.hp < it.maxHp } ?: return state
        val updated = state.units.map { u ->
            if (u.id in workerIds && u.type == UnitType.WORKER && u.activity != UnitActivity.LOADED_IN_ROC) {
                u.copy(
                    activity = UnitActivity.REPAIRING,
                    targetEntityId = buildingId,
                    targetX = b.centerX,
                    targetY = b.centerY,
                    path = emptyList(),
                    manuallyStopped = false
                )
            } else u
        }
        return state.copy(units = updated, statusMessageAr = "تم إرسال العمال لإصلاح ${b.type.labelAr}")
    }

    fun issueGatherOrder(state: GameState, workerIds: Set<String>, nodeId: String): GameState {
        val node = state.resourceNodes.find { it.id == nodeId } ?: return state
        if (node.isDepleted || node.remaining <= 0) {
            return state.copy(statusMessageAr = "هذا المورد استُنفد بالكامل")
        }
        val cap = resourceManager.workerCapacity(node)
        val already = resourceManager.assignedWorkersCount(state, nodeId)
        var slotsLeft = (cap - already).coerceAtLeast(0)
        if (slotsLeft == 0) {
            return state.copy(statusMessageAr = "بلغ الموقع سعة العمال القصوى ($already/$cap) — رقِّ الموقع لزيادة السعة!")
        }

        val updated = state.units.map { u ->
            if (slotsLeft > 0 && u.id in workerIds && u.type == UnitType.WORKER && u.activity != UnitActivity.LOADED_IN_ROC) {
                val alreadyHere = u.targetEntityId == nodeId &&
                    (u.activity == UnitActivity.GATHERING || u.activity == UnitActivity.RETURNING_RESOURCE)
                if (!alreadyHere) slotsLeft--
                u.copy(
                    activity = UnitActivity.GATHERING,
                    targetEntityId = nodeId,
                    targetX = node.tileX + 0.5f,
                    targetY = node.tileY + 0.5f,
                    path = emptyList(),
                    manuallyStopped = false
                )
            } else u
        }
        return state.copy(units = updated, statusMessageAr = "تم إرسال العمال إلى ${resourceManager.siteNameAr(node.type)}")
    }

    fun issueAttackOrder(state: GameState, unitIds: Set<String>, targetId: String, tx: Float, ty: Float): GameState {
        val firstAttacker = state.units.firstOrNull { it.id in unitIds && it.activity != UnitActivity.LOADED_IN_ROC }
            ?: return state
        if (isTargetInsideProtectedMainKingdom(state, firstAttacker.faction, targetId, tx, ty, firstAttacker.ownerKingdomId)) {
            return state.copy(statusMessageAr = "هذه المملكة محمية بالسلام أو محايدة/حليفة — أعلن الحرب أولاً أو استكشف فقط")
        }
        val exposedFactions = mutableSetOf<Faction>()
        val updated = state.units.map { u ->
            if (u.id in unitIds && u.activity != UnitActivity.LOADED_IN_ROC) {
                if (u.type.isMilitary && !territoryManager.isInsideKingdom(state, u.faction, tx, ty)) {
                    exposedFactions.add(u.faction)
                }
                u.copy(
                    activity = UnitActivity.ATTACKING,
                    stance = UnitStance.NORMAL,
                    guardX = null,
                    guardY = null,
                    isAttackMoving = false,
                    attackMoveX = null,
                    attackMoveY = null,
                    targetEntityId = targetId,
                    targetX = tx,
                    targetY = ty,
                    path = emptyList(),
                    manuallyStopped = false
                )
            } else u
        }
        var next = state.copy(units = updated, statusMessageAr = "أُمر الجيش بالهجوم المباشر!")
        exposedFactions.forEach { faction ->
            next = peaceWarManager?.exposeKingdomForOffensive(next, faction) ?: next
        }
        return next
    }
}
