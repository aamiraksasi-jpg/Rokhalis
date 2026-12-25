package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitType
import com.example.game.model.Vec2
import com.example.game.model.VisualEffect
import kotlin.math.hypot

class UnitManager(
    private val pathfindingManager: PathfindingManager,
    private val resourceManager: ResourceManager,
    private val agricultureManager: AgricultureManager,
    private val territoryManager: TerritoryManager
) {

    fun updateUnits(state: GameState, chunks: ChunkManager, dt: Float): GameState {
        var nodes = state.resourceNodes
        val buildings = state.buildings.toMutableList()
        val units = state.units.toMutableList()
        val effects = state.effects.toMutableList()
        var seq = state.nextEntitySeq
        var nextPlayerRes = state.playerKingdom.resources
        var nextEnemyRes = state.enemyKingdom.resources

        fun deposit(faction: Faction, type: ResourceType, amount: Int) {
            if (faction == Faction.PLAYER) nextPlayerRes = nextPlayerRes.withAdded(type, amount)
            else nextEnemyRes = nextEnemyRes.withAdded(type, amount)
        }

        for (i in units.indices) {
            var u = units[i]
            if (u.hp <= 0f || u.activity == UnitActivity.LOADED_IN_ROC) continue

            val def = GameConfig.UNIT_DEFS[u.type] ?: continue
            val kingdom = state.kingdom(u.faction)
            val speedMult = 1f + kingdom.researchLevel(ResearchType.UNIT_SPEED) * 0.12f
            val moveSpeed = def.speed * speedMult
            val gatherMult = resourceManager.gatherSpeedMultiplier(kingdom)
            val carryBonus = resourceManager.workerCarryBonus(kingdom)

            val anim = (u.animPhase + dt * (if (u.targetX != null) 7f else 2f)) % (Math.PI.toFloat() * 2f)
            u = u.copy(animPhase = anim)

            when (u.activity) {
                UnitActivity.IDLE -> {
                    // Check if standing inside home territory
                    val outside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)
                    u = u.copy(isDeployedOutside = outside)
                }

                UnitActivity.MOVING -> {
                    u = moveAlongTarget(u, chunks, moveSpeed, dt)
                    val outside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)
                    u = u.copy(isDeployedOutside = outside)
                    if (u.targetX == null) {
                        u = u.copy(activity = UnitActivity.IDLE)
                    }
                }

                UnitActivity.RETREATING -> {
                    if (territoryManager.isInsideKingdom(state, u.faction, u.x, u.y)) {
                        u = u.copy(activity = UnitActivity.IDLE, targetX = null, targetY = null, path = emptyList(), isDeployedOutside = false)
                    } else {
                        u = moveAlongTarget(u, chunks, moveSpeed * 1.1f, dt)
                        u = u.copy(isDeployedOutside = true)
                    }
                }

                UnitActivity.ATTACKING -> {
                    // Move toward attack target if out of range
                    val tx = u.targetX
                    val ty = u.targetY
                    if (tx != null && ty != null) {
                        val dist = hypot(tx - u.x, ty - u.y)
                        if (dist > def.attackRange * 0.9f) {
                            u = moveAlongTarget(u, chunks, moveSpeed, dt)
                        }
                    }
                    u = u.copy(isDeployedOutside = !territoryManager.isInsideKingdom(state, u.faction, u.x, u.y))
                }

                UnitActivity.BUILDING -> {
                    val bIdx = buildings.indexOfFirst { it.id == u.targetEntityId && !it.isComplete }
                    if (bIdx < 0) {
                        // If worker just finished a farm, start farming it automatically!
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
                            u = moveAlongTarget(u.copy(targetX = b.centerX, targetY = b.centerY), chunks, moveSpeed, dt)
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
                            u = moveAlongTarget(u.copy(targetX = farm.centerX, targetY = farm.centerY), chunks, moveSpeed, dt)
                        }
                    }
                }

                UnitActivity.GATHERING -> {
                    val node = nodes.find { it.id == u.targetEntityId }
                    if (node == null) {
                        // Try finding another nearby node of the last gathered type
                        val fallback = resourceManager.nearestNode(nodes, u.carryingType, u.x, u.y)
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
                            u = moveAlongTarget(u.copy(targetX = nx, targetY = ny), chunks, moveSpeed, dt)
                        } else {
                            val rDef = GameConfig.RESOURCE_DEFS[node.type]
                            val dur = (rDef?.gatherDurationSec ?: 2.2f) / gatherMult
                            val timer = u.gatherTimer + dt
                            if (timer >= dur) {
                                val takeAmt = ((rDef?.carryCapacity ?: 12) * carryBonus).toInt()
                                val (newNodes, taken) = resourceManager.depleteNode(nodes, node.id, takeAmt)
                                nodes = newNodes
                                val storage = agricultureManager.findNearestStorage(buildings, u.faction, u.x, u.y)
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
                    val storage = agricultureManager.findNearestStorage(buildings, u.faction, u.x, u.y)
                    if (storage == null) {
                        u = u.copy(activity = UnitActivity.IDLE)
                    } else {
                        val dist = hypot(storage.centerX - u.x, storage.centerY - u.y)
                        if (dist > storage.sizeTiles * 0.65f + 1.0f) {
                            u = moveAlongTarget(u.copy(targetX = storage.centerX, targetY = storage.centerY), chunks, moveSpeed, dt)
                        } else {
                            val cType = u.carryingType
                            val cAmt = u.carryingAmount
                            if (cType != null && cAmt > 0) {
                                deposit(u.faction, cType, cAmt)
                                effects.add(
                                    VisualEffect(
                                        id = "fx_${seq++}",
                                        kind = FxKind.TEXT_POP,
                                        x = storage.centerX,
                                        y = storage.centerY - 0.8f,
                                        life = 0.85f,
                                        maxLife = 0.85f,
                                        label = "+$cAmt ${cType.labelAr}"
                                    )
                                )
                            }
                            // Decide whether to return to assigned farm or resource node
                            val farmTarget = buildings.find { it.id == u.targetEntityId && it.type == BuildingType.FARM }
                            val nodeTarget = nodes.find { it.id == u.targetEntityId }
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

        // Light unit separation so armies read crisply instead of stacking on a single pixel
        applySoftSeparation(units, state.worldWidth, state.worldHeight)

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

    private fun moveAlongTarget(u: UnitEntity, chunks: ChunkManager, speed: Float, dt: Float): UnitEntity {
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

        return if (dist <= step + 0.08f) {
            val rest = path.drop(1)
            u.copy(
                x = wp.x.coerceIn(0.6f, chunks.worldWidth - 0.6f),
                y = wp.y.coerceIn(0.6f, chunks.worldHeight - 0.6f),
                path = rest,
                targetX = if (rest.isEmpty()) null else u.targetX,
                targetY = if (rest.isEmpty()) null else u.targetY,
                facingRight = if (kotlin.math.abs(dx) > 0.03f) dx >= 0f else u.facingRight
            )
        } else {
            val nx = (u.x + (dx / dist) * step).coerceIn(0.6f, chunks.worldWidth - 0.6f)
            val ny = (u.y + (dy / dist) * step).coerceIn(0.6f, chunks.worldHeight - 0.6f)
            u.copy(
                x = nx,
                y = ny,
                path = path,
                facingRight = if (kotlin.math.abs(dx) > 0.03f) dx >= 0f else u.facingRight
            )
        }
    }

    private fun applySoftSeparation(units: MutableList<UnitEntity>, worldW: Int, worldH: Int) {
        val count = units.size
        if (count < 2) return
        val maxCheck = minOf(count, 90)
        for (i in 0 until maxCheck) {
            val a = units[i]
            if (a.activity == UnitActivity.LOADED_IN_ROC) continue
            var px = 0f
            var py = 0f
            for (j in 0 until maxCheck) {
                if (i == j) continue
                val b = units[j]
                if (b.activity == UnitActivity.LOADED_IN_ROC) continue
                val dx = a.x - b.x
                val dy = a.y - b.y
                val d2 = dx * dx + dy * dy
                if (d2 in 0.0001f..0.42f) {
                    val push = (0.65f - kotlin.math.sqrt(d2)) * 0.08f
                    px += (dx / kotlin.math.sqrt(d2)) * push
                    py += (dy / kotlin.math.sqrt(d2)) * push
                }
            }
            if (px != 0f || py != 0f) {
                units[i] = a.copy(
                    x = (a.x + px).coerceIn(0.6f, worldW - 0.6f),
                    y = (a.y + py).coerceIn(0.6f, worldH - 0.6f)
                )
            }
        }
    }

    fun issueMoveOrder(state: GameState, unitIds: Set<String>, destX: Float, destY: Float): GameState {
        val updated = state.units.mapIndexed { idx, u ->
            if (u.id !in unitIds || u.activity == UnitActivity.LOADED_IN_ROC) u
            else {
                val offsetX = ((idx % 3) - 1) * 0.7f
                val offsetY = ((idx / 3) % 3 - 1) * 0.7f
                u.copy(
                    activity = UnitActivity.MOVING,
                    targetX = (destX + offsetX).coerceIn(1f, state.worldWidth - 2f),
                    targetY = (destY + offsetY).coerceIn(1f, state.worldHeight - 2f),
                    targetEntityId = null,
                    path = emptyList()
                )
            }
        }
        return state.copy(units = updated)
    }

    fun issueGatherOrder(state: GameState, workerIds: Set<String>, nodeId: String): GameState {
        val node = state.resourceNodes.find { it.id == nodeId } ?: return state
        val updated = state.units.map { u ->
            if (u.id in workerIds && u.type == UnitType.WORKER && u.activity != UnitActivity.LOADED_IN_ROC) {
                u.copy(
                    activity = UnitActivity.GATHERING,
                    targetEntityId = nodeId,
                    targetX = node.tileX + 0.5f,
                    targetY = node.tileY + 0.5f,
                    path = emptyList()
                )
            } else u
        }
        return state.copy(units = updated, statusMessageAr = "تم إرسال العمال لجمع ${node.type.labelAr}")
    }

    fun issueAttackOrder(state: GameState, unitIds: Set<String>, targetId: String, tx: Float, ty: Float): GameState {
        val updated = state.units.map { u ->
            if (u.id in unitIds && u.activity != UnitActivity.LOADED_IN_ROC) {
                u.copy(
                    activity = UnitActivity.ATTACKING,
                    targetEntityId = targetId,
                    targetX = tx,
                    targetY = ty,
                    path = emptyList()
                )
            } else u
        }
        return state.copy(units = updated, statusMessageAr = "أُمر الجيش بالهجوم!")
    }
}
