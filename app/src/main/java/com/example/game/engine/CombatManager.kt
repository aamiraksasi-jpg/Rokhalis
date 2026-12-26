package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.AttackPriority
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.MatchOutcome
import com.example.game.model.Projectile
import com.example.game.model.ResearchType
import com.example.game.model.ResourceType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.UnitStance
import com.example.game.model.UnitType
import com.example.game.model.VisualEffect
import kotlin.math.hypot

class CombatManager(
    private val peaceWarManager: PeaceWarManager
) {

    /**
     * Strict combat rules:
     * 1) NEVER targets, attacks, or damages any Roc (Roc remains strictly non-combat).
     * 2) NEVER damages buildings or units protected by PEACE territory.
     * 3) Respects HOLD_POSITION, GUARD, Attack Move, and building priorities (Towers / Economic).
     * 4) Destroying STORAGE incurs configurable resource loss; destroying TOWN_CENTER defeats that kingdom and disables its protection.
     */
    fun updateCombat(state: GameState, dt: Float): GameState {
        val units = state.units.toMutableList()
        val buildings = state.buildings.toMutableList()
        val projectiles = state.projectiles.toMutableList()
        val effects = state.effects.toMutableList()
        var seq = state.nextEntitySeq
        var combatOccurredPlayer = false
        var combatOccurredEnemy = false

        fun markCombat(faction: Faction) {
            if (faction == Faction.PLAYER) combatOccurredPlayer = true else combatOccurredEnemy = true
        }

        // 1. Military units & active attackers
        for (i in units.indices) {
            val u = units[i]
            if (u.hp <= 0f || u.activity == UnitActivity.LOADED_IN_ROC || u.activity == UnitActivity.RETREATING) continue
            if (!u.type.isMilitary && u.activity != UnitActivity.ATTACKING) continue

            val cooldown = (u.attackCooldown - dt).coerceAtLeast(0f)
            val def = GameConfig.UNIT_DEFS[u.type] ?: continue
            val enemyFaction = if (u.faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
            val attackBonus = 1f + state.kingdom(u.faction).researchLevel(ResearchType.UNIT_ATTACK) * 0.2f
            val isHold = u.stance == UnitStance.HOLD_POSITION || u.activity == UnitActivity.HOLDING
            val isGuard = u.stance == UnitStance.GUARD || u.activity == UnitActivity.GUARDING

            // If unit was explicitly ordered to move without attack-move, don't override its walk
            if (u.activity == UnitActivity.MOVING && !u.isAttackMoving && u.targetEntityId == null) {
                units[i] = u.copy(attackCooldown = cooldown)
                continue
            }

            // Explicit target check
            var targetUnitIdx = u.targetEntityId?.let { tid ->
                units.indexOfFirst { it.id == tid && it.faction == enemyFaction && it.hp > 0f && !peaceWarManager.isUnitProtected(state, it) }
            } ?: -1
            var targetBldIdx = if (targetUnitIdx < 0) {
                u.targetEntityId?.let { tid ->
                    buildings.indexOfFirst { it.id == tid && it.faction == enemyFaction && it.hp > 0f && !peaceWarManager.isBuildingProtected(state, it) }
                } ?: -1
            } else -1

            // Validate hold/guard leash on explicit target
            if (isHold) {
                if (targetUnitIdx >= 0 && hypot(units[targetUnitIdx].x - u.x, units[targetUnitIdx].y - u.y) > def.attackRange) {
                    targetUnitIdx = -1
                }
                if (targetBldIdx >= 0) {
                    val tb = buildings[targetBldIdx]
                    if (hypot(tb.centerX - u.x, tb.centerY - u.y) - tb.sizeTiles * 0.45f > def.attackRange) targetBldIdx = -1
                }
            } else if (isGuard && u.guardX != null && u.guardY != null) {
                if (targetUnitIdx >= 0 && hypot(units[targetUnitIdx].x - u.guardX, units[targetUnitIdx].y - u.guardY) > GameConfig.GUARD_DEFENSE_RADIUS) {
                    targetUnitIdx = -1
                }
                if (targetBldIdx >= 0) {
                    val tb = buildings[targetBldIdx]
                    if (hypot(tb.centerX - u.guardX, tb.centerY - u.guardY) > GameConfig.GUARD_DEFENSE_RADIUS) targetBldIdx = -1
                }
            }

            // Auto-acquire enemy targets respecting stance and attack priority
            if (targetUnitIdx < 0 && targetBldIdx < 0) {
                val searchRadius = when {
                    isHold -> def.attackRange
                    isGuard -> GameConfig.GUARD_DEFENSE_RADIUS
                    u.type == UnitType.DEMOLITION || u.attackPriority != AttackPriority.DEFAULT -> 10.5f
                    else -> 7.5f
                }
                val originX = if (isGuard && u.guardX != null) u.guardX else u.x
                val originY = if (isGuard && u.guardY != null) u.guardY else u.y

                when {
                    u.attackPriority == AttackPriority.TOWERS -> {
                        targetBldIdx = findPriorityBuilding(state, buildings, enemyFaction, originX, originY, searchRadius) {
                            it.type == BuildingType.TOWER
                        }
                        if (targetBldIdx < 0) {
                            targetUnitIdx = findNearestVulnerableUnit(state, units, enemyFaction, originX, originY, searchRadius)
                        }
                        if (targetBldIdx < 0 && targetUnitIdx < 0) {
                            targetBldIdx = findNearestVulnerableBuilding(state, buildings, enemyFaction, originX, originY, searchRadius)
                        }
                    }
                    u.attackPriority == AttackPriority.ECONOMIC -> {
                        targetBldIdx = findPriorityBuilding(state, buildings, enemyFaction, originX, originY, searchRadius) {
                            it.type == BuildingType.FARM || it.type == BuildingType.STORAGE || it.type == BuildingType.HOUSE
                        }
                        if (targetBldIdx < 0) {
                            targetUnitIdx = findNearestVulnerableUnit(state, units, enemyFaction, originX, originY, searchRadius)
                        }
                        if (targetBldIdx < 0 && targetUnitIdx < 0) {
                            targetBldIdx = findNearestVulnerableBuilding(state, buildings, enemyFaction, originX, originY, searchRadius)
                        }
                    }
                    u.type == UnitType.DEMOLITION -> {
                        targetBldIdx = findNearestVulnerableBuilding(state, buildings, enemyFaction, originX, originY, searchRadius)
                        if (targetBldIdx < 0) {
                            targetUnitIdx = findNearestVulnerableUnit(state, units, enemyFaction, originX, originY, searchRadius * 0.8f)
                        }
                    }
                    else -> {
                        targetUnitIdx = findNearestVulnerableUnit(state, units, enemyFaction, originX, originY, searchRadius)
                        if (targetUnitIdx < 0) {
                            targetBldIdx = findNearestVulnerableBuilding(state, buildings, enemyFaction, originX, originY, searchRadius)
                        }
                    }
                }
            }

            if (targetUnitIdx >= 0) {
                val target = units[targetUnitIdx]
                val dist = hypot(target.x - u.x, target.y - u.y)
                if (dist <= def.attackRange) {
                    if (cooldown <= 0f) {
                        val dmg = def.attackDamage * attackBonus
                        if (def.attackRange > 2.2f) {
                            projectiles.add(
                                Projectile("p_${seq++}", u.faction, u.x, u.y, target.x, target.y, speed = 2.8f, targetId = target.id, damage = dmg)
                            )
                        } else {
                            val armor = (GameConfig.UNIT_DEFS[target.type]?.armor ?: 0f) +
                                state.kingdom(target.faction).researchLevel(ResearchType.UNIT_ARMOR) * 2f
                            val applied = (dmg - armor).coerceAtLeast(2f)
                            units[targetUnitIdx] = target.copy(hp = target.hp - applied)
                            effects.add(VisualEffect("fx_${seq++}", FxKind.HIT, target.x, target.y, 0.25f, 0.25f))
                        }
                        markCombat(u.faction)
                        markCombat(target.faction)
                        units[i] = u.copy(
                            attackCooldown = def.attackCooldown,
                            facingRight = target.x >= u.x,
                            activity = if (isHold) UnitActivity.HOLDING else if (isGuard) UnitActivity.GUARDING else UnitActivity.ATTACKING,
                            targetEntityId = target.id
                        )
                    } else {
                        units[i] = u.copy(attackCooldown = cooldown, facingRight = target.x >= u.x)
                    }
                } else if (!isHold) {
                    units[i] = u.copy(
                        attackCooldown = cooldown,
                        targetEntityId = target.id,
                        targetX = target.x,
                        targetY = target.y,
                        activity = UnitActivity.ATTACKING
                    )
                } else {
                    units[i] = u.copy(attackCooldown = cooldown, targetEntityId = null)
                }
            } else if (targetBldIdx >= 0) {
                val target = buildings[targetBldIdx]
                val dist = hypot(target.centerX - u.x, target.centerY - u.y) - target.sizeTiles * 0.45f
                if (dist <= def.attackRange) {
                    if (cooldown <= 0f) {
                        val dmg = def.attackDamage * attackBonus * def.buildingBonusMultiplier
                        if (def.attackRange > 2.2f) {
                            projectiles.add(
                                Projectile("p_${seq++}", u.faction, u.x, u.y, target.centerX, target.centerY, speed = 2.6f, targetId = target.id, damage = dmg)
                            )
                        } else {
                            buildings[targetBldIdx] = target.copy(hp = target.hp - dmg, lastCombatTime = state.elapsedTime)
                            effects.add(
                                VisualEffect(
                                    "fx_${seq++}",
                                    if (def.buildingBonusMultiplier > 1.5f) FxKind.EXPLOSION else FxKind.HIT,
                                    target.centerX,
                                    target.centerY,
                                    if (def.buildingBonusMultiplier > 1.5f) 0.45f else 0.25f,
                                    if (def.buildingBonusMultiplier > 1.5f) 0.45f else 0.25f
                                )
                            )
                        }
                        markCombat(u.faction)
                        markCombat(target.faction)
                        units[i] = u.copy(
                            attackCooldown = def.attackCooldown,
                            facingRight = target.centerX >= u.x,
                            activity = if (isHold) UnitActivity.HOLDING else if (isGuard) UnitActivity.GUARDING else UnitActivity.ATTACKING,
                            targetEntityId = target.id
                        )
                    } else {
                        units[i] = u.copy(attackCooldown = cooldown, facingRight = target.centerX >= u.x)
                    }
                } else if (!isHold) {
                    units[i] = u.copy(
                        attackCooldown = cooldown,
                        targetEntityId = target.id,
                        targetX = target.centerX,
                        targetY = target.centerY,
                        activity = UnitActivity.ATTACKING
                    )
                } else {
                    units[i] = u.copy(attackCooldown = cooldown, targetEntityId = null)
                }
            } else {
                // No valid threat right now: resume attack-move, return to guard post, hold, or idle
                units[i] = when {
                    u.isAttackMoving && u.attackMoveX != null && u.attackMoveY != null -> u.copy(
                        attackCooldown = cooldown,
                        activity = UnitActivity.MOVING,
                        targetEntityId = null,
                        targetX = u.attackMoveX,
                        targetY = u.attackMoveY
                    )
                    isGuard && u.guardX != null && u.guardY != null -> {
                        val dGuard = hypot(u.guardX - u.x, u.guardY - u.y)
                        if (dGuard > 1.2f) {
                            u.copy(attackCooldown = cooldown, activity = UnitActivity.GUARDING, targetEntityId = null, targetX = u.guardX, targetY = u.guardY)
                        } else {
                            u.copy(attackCooldown = cooldown, activity = UnitActivity.GUARDING, targetEntityId = null, targetX = null, targetY = null)
                        }
                    }
                    isHold -> u.copy(attackCooldown = cooldown, activity = UnitActivity.HOLDING, targetEntityId = null, targetX = null, targetY = null)
                    u.activity == UnitActivity.ATTACKING -> u.copy(attackCooldown = cooldown, activity = UnitActivity.IDLE, targetEntityId = null, targetX = null, targetY = null)
                    else -> u.copy(attackCooldown = cooldown)
                }
            }
        }

        // 2. Defensive Towers firing at vulnerable ground enemy units (NEVER targeting Rocs!)
        for (i in buildings.indices) {
            val b = buildings[i]
            if (b.type != BuildingType.TOWER || !b.isComplete || b.hp <= 0f) continue
            if (b.attackCooldown > 0f) continue
            val def = GameConfig.BUILDING_DEFS[BuildingType.TOWER] ?: continue
            val enemyFaction = if (b.faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
            val tIdx = findNearestVulnerableUnit(state, units, enemyFaction, b.centerX, b.centerY, def.attackRange)
            if (tIdx >= 0) {
                val target = units[tIdx]
                val dmg = def.attackDamage * (1f + (b.level - 1) * 0.3f)
                projectiles.add(
                    Projectile("p_${seq++}", b.faction, b.centerX, b.centerY - 0.5f, target.x, target.y, speed = 3.6f, targetId = target.id, damage = dmg, isTowerShot = true)
                )
                buildings[i] = b.copy(attackCooldown = def.attackCooldown)
                markCombat(b.faction)
                markCombat(target.faction)
            }
        }

        // 3. Advance projectiles & apply damage on impact
        val remainingProjectiles = mutableListOf<Projectile>()
        for (p in projectiles) {
            val np = p.progress + dt * p.speed
            if (np >= 1f) {
                val uIdx = units.indexOfFirst { it.id == p.targetId && it.hp > 0f }
                if (uIdx >= 0) {
                    val t = units[uIdx]
                    if (!peaceWarManager.isUnitProtected(state, t)) {
                        val armor = (GameConfig.UNIT_DEFS[t.type]?.armor ?: 0f) +
                            state.kingdom(t.faction).researchLevel(ResearchType.UNIT_ARMOR) * 2f
                        val applied = (p.damage - armor).coerceAtLeast(2f)
                        units[uIdx] = t.copy(hp = t.hp - applied)
                        markCombat(t.faction)
                        effects.add(VisualEffect("fx_${seq++}", FxKind.HIT, t.x, t.y, 0.25f, 0.25f))
                    }
                } else {
                    val bIdx = buildings.indexOfFirst { it.id == p.targetId && it.hp > 0f }
                    if (bIdx >= 0) {
                        val b = buildings[bIdx]
                        if (!peaceWarManager.isBuildingProtected(state, b)) {
                            buildings[bIdx] = b.copy(hp = b.hp - p.damage, lastCombatTime = state.elapsedTime)
                            markCombat(b.faction)
                            effects.add(VisualEffect("fx_${seq++}", FxKind.EXPLOSION, b.centerX, b.centerY, 0.35f, 0.35f))
                        }
                    }
                }
            } else {
                remainingProjectiles.add(p.copy(progress = np))
            }
        }

        // Remove dead units & destroyed buildings with explosion FX + kingdom destruction penalties
        val aliveUnits = units.filter { it.hp > 0f }
        val destroyedBuildings = buildings.filter { it.hp <= 0f }
        var playerRes = state.playerKingdom.resources
        var enemyRes = state.enemyKingdom.resources
        var playerDefeated = state.playerKingdom.defeated
        var enemyDefeated = state.enemyKingdom.defeated
        var playerSettlements = state.playerKingdom.settlements
        var enemySettlements = state.enemyKingdom.settlements
        var updatedParcels = state.landParcels
        var statusMsg = state.statusMessageAr

        destroyedBuildings.forEach { db ->
            effects.add(VisualEffect("fx_${seq++}", FxKind.EXPLOSION, db.centerX, db.centerY, 0.85f, 0.85f))
            if (db.type == BuildingType.STORAGE) {
                val keepRatio = (1f - GameConfig.STORAGE_DESTRUCTION_LOSS_RATIO).coerceIn(0f, 1f)
                if (db.faction == Faction.PLAYER) {
                    playerRes = playerRes.scale(keepRatio)
                    statusMsg = "دُمّر مخزن موارد! فقدت ${(GameConfig.STORAGE_DESTRUCTION_LOSS_RATIO * 100).toInt()}% من المخزون"
                } else {
                    enemyRes = enemyRes.scale(keepRatio)
                    statusMsg = "دُمّر مخزن العدو وفقد جزءاً من موارده!"
                }
            }
            if (db.type == BuildingType.HOUSE && db.faction == Faction.PLAYER) {
                statusMsg = "دُمّر منزل! انخفض الحد السكاني دون فقدان وحداتك الحالية"
            }
            if (db.type == BuildingType.SETTLEMENT_CENTER) {
                val enemyFaction = if (db.faction == Faction.PLAYER) Faction.ENEMY else Faction.PLAYER
                val srcSettlements = if (db.faction == Faction.PLAYER) playerSettlements else enemySettlements
                val lostSettlement = srcSettlements.find { it.centerBuildingId == db.id || it.containsPoint(db.centerX, db.centerY) }
                val hasConquerorUnits = lostSettlement != null && aliveUnits.any { u ->
                    u.faction == enemyFaction &&
                        u.type.isMilitary &&
                        u.activity != UnitActivity.LOADED_IN_ROC &&
                        hypot(u.x - lostSettlement.baseTerritory.centerX, u.y - lostSettlement.baseTerritory.centerY) <=
                        lostSettlement.baseTerritory.radius + 6f
                }

                if (lostSettlement != null && hasConquerorUnits && !state.kingdom(enemyFaction).defeated) {
                    // TRUE CONQUEST: Transfer settlement, parcel, intact buildings, captured center & loot spoils!
                    val capturedCenterId = "bld_${seq++}"
                    val capturedCenter = db.copy(
                        id = capturedCenterId,
                        faction = enemyFaction,
                        hp = db.maxHp * 0.40f,
                        buildProgress = 1f,
                        isComplete = true,
                        trainingQueue = emptyList(),
                        rallyPoint = null
                    )
                    // Transfer intact non-center buildings inside the conquered settlement
                    for (bIdx in buildings.indices) {
                        val b = buildings[bIdx]
                        if (b.hp > 0f && b.faction == db.faction && b.type != BuildingType.TOWN_CENTER &&
                            lostSettlement.containsPoint(b.centerX, b.centerY)
                        ) {
                            buildings[bIdx] = b.copy(faction = enemyFaction, trainingQueue = emptyList(), rallyPoint = null)
                        }
                    }
                    buildings.add(capturedCenter)

                    val conqueredName = lostSettlement.nameAr.replace(Regex("مستوطنة #\\d+"), "مستوطنة مفتوحة")
                    val conqueredSettlement = lostSettlement.copy(
                        faction = enemyFaction,
                        nameAr = conqueredName,
                        centerBuildingId = capturedCenterId
                    )
                    updatedParcels = updatedParcels.map { p ->
                        if (p.settlementId == lostSettlement.id) p.copy(ownerFaction = enemyFaction, settlementId = lostSettlement.id) else p
                    }
                    val spoils = com.example.game.model.ResourceAmounts(
                        food = GameConfig.SETTLEMENT_CONQUEST_LOOT_FOOD,
                        wood = GameConfig.SETTLEMENT_CONQUEST_LOOT_WOOD,
                        stone = GameConfig.SETTLEMENT_CONQUEST_LOOT_STONE,
                        gold = GameConfig.SETTLEMENT_CONQUEST_LOOT_GOLD
                    )
                    if (db.faction == Faction.PLAYER) {
                        playerSettlements = playerSettlements.filterNot { it.id == lostSettlement.id }
                        enemySettlements = enemySettlements + conqueredSettlement
                        enemyRes = com.example.game.model.ResourceAmounts(
                            food = enemyRes.food + spoils.food,
                            wood = enemyRes.wood + spoils.wood,
                            stone = enemyRes.stone + spoils.stone,
                            iron = enemyRes.iron,
                            gold = enemyRes.gold + spoils.gold,
                            copper = enemyRes.copper,
                            coal = enemyRes.coal
                        )
                        statusMsg = "سقطت مستوطنتك! استولى العدو على المنطقة وغنم مواردها!"
                    } else {
                        enemySettlements = enemySettlements.filterNot { it.id == lostSettlement.id }
                        playerSettlements = playerSettlements + conqueredSettlement
                        playerRes = com.example.game.model.ResourceAmounts(
                            food = playerRes.food + spoils.food,
                            wood = playerRes.wood + spoils.wood,
                            stone = playerRes.stone + spoils.stone,
                            iron = playerRes.iron,
                            gold = playerRes.gold + spoils.gold,
                            copper = playerRes.copper,
                            coal = playerRes.coal
                        )
                        statusMsg = "انتصار! استوليت على مستوطنة العدو وغنمت +${spoils.gold} ذهب و+${spoils.wood} خشب!"
                    }
                } else {
                    // No conqueror units nearby -> release settlement parcel back to neutral
                    if (db.faction == Faction.PLAYER) {
                        if (lostSettlement != null) {
                            updatedParcels = updatedParcels.map { p ->
                                if (p.settlementId == lostSettlement.id) p.copy(ownerFaction = null, settlementId = null) else p
                            }
                            playerSettlements = playerSettlements.filterNot { it.id == lostSettlement.id }
                        }
                        statusMsg = "سقط مركز استيطاني! تم تحرير المنطقة وأصبحت متاحة للاستحواذ"
                    } else {
                        if (lostSettlement != null) {
                            updatedParcels = updatedParcels.map { p ->
                                if (p.settlementId == lostSettlement.id) p.copy(ownerFaction = null, settlementId = null) else p
                            }
                            enemySettlements = enemySettlements.filterNot { it.id == lostSettlement.id }
                        }
                        statusMsg = "دُمّر مركز استيطاني للعدو! أصبحت أرض الموارد متاحة للاستحواذ"
                    }
                }
            }
            if (db.type == BuildingType.TOWN_CENTER) {
                if (db.faction == Faction.PLAYER) {
                    playerDefeated = true
                    statusMsg = "سقط المركز الرئيسي لمملكتك! تم تعطيل الحماية"
                } else {
                    enemyDefeated = true
                    statusMsg = "انتصار! تم تدمير المركز الرئيسي للعدو وتعطيل حمايته"
                }
            }
        }
        val aliveBuildings = buildings.filter { it.hp > 0f }
        fun calcCap(faction: Faction): Int {
            val bonus = aliveBuildings
                .filter { it.faction == faction && it.isComplete }
                .sumOf { b ->
                    val defBonus = GameConfig.BUILDING_DEFS[b.type]?.populationBonus ?: 0
                    if (b.type == BuildingType.HOUSE) defBonus + (b.level - 1) * 3 else defBonus
                }
            return (4 + bonus).coerceAtLeast(GameConfig.MAX_POPULATION_BASE - 4)
        }
        val playerPopCap = calcCap(Faction.PLAYER)
        val enemyPopCap = calcCap(Faction.ENEMY)
        val outcome = when {
            state.outcome != MatchOutcome.ONGOING -> state.outcome
            enemyDefeated -> MatchOutcome.VICTORY
            playerDefeated -> MatchOutcome.DEFEAT
            else -> MatchOutcome.ONGOING
        }

        val aliveIds = aliveUnits.map { it.id }.toSet()
        val activeEffects = effects.mapNotNull { fx ->
            val nl = fx.life - dt
            if (nl <= 0f) null else fx.copy(life = nl)
        }

        var next = state.copy(
            units = aliveUnits,
            buildings = aliveBuildings,
            landParcels = updatedParcels,
            projectiles = remainingProjectiles,
            effects = activeEffects.takeLast(60),
            nextEntitySeq = seq,
            playerKingdom = state.playerKingdom.copy(
                resources = playerRes,
                defeated = playerDefeated,
                populationCap = playerPopCap,
                settlements = playerSettlements
            ),
            enemyKingdom = state.enemyKingdom.copy(
                resources = enemyRes,
                defeated = enemyDefeated,
                populationCap = enemyPopCap,
                settlements = enemySettlements
            ),
            outcome = outcome,
            statusMessageAr = statusMsg,
            playerRoc = state.playerRoc.copy(loadedUnitIds = state.playerRoc.loadedUnitIds.filter { it in aliveIds }),
            enemyRoc = state.enemyRoc.copy(loadedUnitIds = state.enemyRoc.loadedUnitIds.filter { it in aliveIds })
        )

        if (combatOccurredPlayer) next = peaceWarManager.recordCombat(next, Faction.PLAYER)
        if (combatOccurredEnemy) next = peaceWarManager.recordCombat(next, Faction.ENEMY)
        return next
    }

    private fun findNearestVulnerableUnit(
        state: GameState,
        units: List<UnitEntity>,
        faction: Faction,
        x: Float,
        y: Float,
        maxRange: Float
    ): Int {
        var bestIdx = -1
        var bestD2 = maxRange * maxRange
        for (i in units.indices) {
            val u = units[i]
            if (u.faction != faction || u.hp <= 0f || u.activity == UnitActivity.LOADED_IN_ROC) continue
            if (peaceWarManager.isUnitProtected(state, u)) continue
            val dx = u.x - x
            val dy = u.y - y
            val d2 = dx * dx + dy * dy
            if (d2 < bestD2) {
                bestD2 = d2
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun findNearestVulnerableBuilding(
        state: GameState,
        buildings: List<Building>,
        faction: Faction,
        x: Float,
        y: Float,
        maxRange: Float
    ): Int = findPriorityBuilding(state, buildings, faction, x, y, maxRange) { true }

    private fun findPriorityBuilding(
        state: GameState,
        buildings: List<Building>,
        faction: Faction,
        x: Float,
        y: Float,
        maxRange: Float,
        predicate: (Building) -> Boolean
    ): Int {
        var bestIdx = -1
        var bestD2 = maxRange * maxRange
        for (i in buildings.indices) {
            val b = buildings[i]
            if (b.faction != faction || b.hp <= 0f || !predicate(b)) continue
            if (peaceWarManager.isBuildingProtected(state, b)) continue
            val dx = b.centerX - x
            val dy = b.centerY - y
            val d2 = dx * dx + dy * dy
            if (d2 < bestD2) {
                bestD2 = d2
                bestIdx = i
            }
        }
        return bestIdx
    }
}
