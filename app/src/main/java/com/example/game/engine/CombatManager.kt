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
import com.example.game.model.WarAlertType
import com.example.game.model.effectiveKingdomId
import com.example.game.model.PLAYER_KINGDOM_ID
import kotlin.math.hypot

class CombatManager(
    private val peaceWarManager: PeaceWarManager,
    private val diplomacyManager: DiplomacyManager = DiplomacyManager(),
    private val warIntelligenceManager: WarIntelligenceManager = WarIntelligenceManager(diplomacyManager)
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
        val pendingAlerts = mutableListOf<PendingAlert>()
        val pendingLogs = mutableListOf<PendingLog>()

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
            val attackBonus = 1f + state.kingdom(u.faction).researchLevel(ResearchType.UNIT_ATTACK) * 0.2f
            val isHold = u.stance == UnitStance.HOLD_POSITION || u.activity == UnitActivity.HOLDING
            val isGuard = u.stance == UnitStance.GUARD || u.activity == UnitActivity.GUARDING

            // If unit was explicitly ordered to move without attack-move, don't override its walk
            if (u.activity == UnitActivity.MOVING && !u.isAttackMoving && u.targetEntityId == null) {
                units[i] = u.copy(attackCooldown = cooldown)
                continue
            }

            // Explicit target check (supports enemy-vs-enemy & respects diplomacy/alliances/neutrality!)
            var targetUnitIdx = u.targetEntityId?.let { tid ->
                units.indexOfFirst {
                    it.id == tid && diplomacyManager.areHostile(state, u.faction, u.ownerKingdomId, it.faction, it.ownerKingdomId) &&
                        it.hp > 0f && !peaceWarManager.isUnitProtectedByDiplomacy(state, u.faction, u.ownerKingdomId, it)
                }
            } ?: -1
            var targetBldIdx = if (targetUnitIdx < 0) {
                u.targetEntityId?.let { tid ->
                    buildings.indexOfFirst {
                        it.id == tid && diplomacyManager.areHostile(state, u.faction, u.ownerKingdomId, it.faction, it.ownerKingdomId) &&
                            it.hp > 0f && !peaceWarManager.isBuildingProtectedByDiplomacy(state, u.faction, u.ownerKingdomId, it)
                    }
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

            // Auto-acquire hostile targets respecting stance and attack priority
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
                        targetBldIdx = findPriorityBuilding(state, buildings, u.faction, u.ownerKingdomId, originX, originY, searchRadius) {
                            it.type == BuildingType.TOWER
                        }
                        if (targetBldIdx < 0) {
                            targetUnitIdx = findNearestVulnerableUnit(state, units, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
                        }
                        if (targetBldIdx < 0 && targetUnitIdx < 0) {
                            targetBldIdx = findNearestVulnerableBuilding(state, buildings, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
                        }
                    }
                    u.attackPriority == AttackPriority.ECONOMIC -> {
                        targetBldIdx = findPriorityBuilding(state, buildings, u.faction, u.ownerKingdomId, originX, originY, searchRadius) {
                            it.type == BuildingType.FARM || it.type == BuildingType.STORAGE || it.type == BuildingType.HOUSE
                        }
                        if (targetBldIdx < 0) {
                            targetUnitIdx = findNearestVulnerableUnit(state, units, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
                        }
                        if (targetBldIdx < 0 && targetUnitIdx < 0) {
                            targetBldIdx = findNearestVulnerableBuilding(state, buildings, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
                        }
                    }
                    u.type == UnitType.DEMOLITION -> {
                        targetBldIdx = findNearestVulnerableBuilding(state, buildings, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
                        if (targetBldIdx < 0) {
                            targetUnitIdx = findNearestVulnerableUnit(state, units, u.faction, u.ownerKingdomId, originX, originY, searchRadius * 0.8f)
                        }
                    }
                    else -> {
                        targetUnitIdx = findNearestVulnerableUnit(state, units, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
                        if (targetUnitIdx < 0) {
                            targetBldIdx = findNearestVulnerableBuilding(state, buildings, u.faction, u.ownerKingdomId, originX, originY, searchRadius)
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
                                Projectile("p_${seq++}", u.faction, u.x, u.y, target.x, target.y, speed = 2.8f, targetId = target.id, damage = dmg, ownerKingdomId = u.effectiveKingdomId)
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
                        if (target.faction == Faction.PLAYER) {
                            val hitStl = state.playerKingdom.settlements.find { it.containsPoint(target.x, target.y) }
                            val placeAr = hitStl?.nameAr ?: "المملكة الرئيسية"
                            pendingAlerts.add(
                                PendingAlert(
                                    WarAlertType.SETTLEMENT_UNDER_ATTACK,
                                    "${WarAlertType.SETTLEMENT_UNDER_ATTACK.titleAr}: قواتك في $placeAr تتعرض لهجوم ${diplomacyManager.kingdomNameAr(state, u.effectiveKingdomId)}",
                                    u.effectiveKingdomId,
                                    hitStl?.id,
                                    target.x,
                                    target.y
                                )
                            )
                        }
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
                                Projectile("p_${seq++}", u.faction, u.x, u.y, target.centerX, target.centerY, speed = 2.6f, targetId = target.id, damage = dmg, ownerKingdomId = u.effectiveKingdomId)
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
                        if (target.faction == Faction.PLAYER) {
                            val hitStl = state.playerKingdom.settlements.find { it.containsPoint(target.centerX, target.centerY) }
                            val placeAr = hitStl?.nameAr ?: "المملكة الرئيسية"
                            pendingAlerts.add(
                                PendingAlert(
                                    WarAlertType.SETTLEMENT_UNDER_ATTACK,
                                    "${WarAlertType.SETTLEMENT_UNDER_ATTACK.titleAr}: $placeAr تحت هجوم ${diplomacyManager.kingdomNameAr(state, u.effectiveKingdomId)}",
                                    u.effectiveKingdomId,
                                    hitStl?.id,
                                    target.centerX,
                                    target.centerY
                                )
                            )
                        }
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
            val tIdx = findNearestVulnerableUnit(state, units, b.faction, b.ownerKingdomId, b.centerX, b.centerY, def.attackRange)
            if (tIdx >= 0) {
                val target = units[tIdx]
                val dmg = def.attackDamage * (1f + (b.level - 1) * 0.3f)
                projectiles.add(
                    Projectile(
                        "p_${seq++}",
                        b.faction,
                        b.centerX,
                        b.centerY - 0.5f,
                        target.x,
                        target.y,
                        speed = 3.6f,
                        targetId = target.id,
                        damage = dmg,
                        isTowerShot = true,
                        ownerKingdomId = b.effectiveKingdomId
                    )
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
                    if (!peaceWarManager.isUnitProtectedByDiplomacy(state, p.faction, p.ownerKingdomId, t)) {
                        val armor = (GameConfig.UNIT_DEFS[t.type]?.armor ?: 0f) +
                            state.kingdom(t.faction).researchLevel(ResearchType.UNIT_ARMOR) * 2f
                        val applied = (p.damage - armor).coerceAtLeast(2f)
                        units[uIdx] = t.copy(hp = t.hp - applied)
                        markCombat(t.faction)
                        if (t.faction == Faction.PLAYER) {
                            val hitStl = state.playerKingdom.settlements.find { it.containsPoint(t.x, t.y) }
                            val placeAr = hitStl?.nameAr ?: "المملكة الرئيسية"
                            pendingAlerts.add(
                                PendingAlert(
                                    WarAlertType.SETTLEMENT_UNDER_ATTACK,
                                    "${WarAlertType.SETTLEMENT_UNDER_ATTACK.titleAr}: قواتك في $placeAr تتعرض لقصف ${diplomacyManager.kingdomNameAr(state, p.ownerKingdomId)}",
                                    p.ownerKingdomId.ifEmpty { null },
                                    hitStl?.id,
                                    t.x,
                                    t.y
                                )
                            )
                        }
                        effects.add(VisualEffect("fx_${seq++}", FxKind.HIT, t.x, t.y, 0.25f, 0.25f))
                    }
                } else {
                    val bIdx = buildings.indexOfFirst { it.id == p.targetId && it.hp > 0f }
                    if (bIdx >= 0) {
                        val b = buildings[bIdx]
                        if (!peaceWarManager.isBuildingProtectedByDiplomacy(state, p.faction, p.ownerKingdomId, b)) {
                            buildings[bIdx] = b.copy(hp = b.hp - p.damage, lastCombatTime = state.elapsedTime)
                            markCombat(b.faction)
                            if (b.faction == Faction.PLAYER) {
                                val hitStl = state.playerKingdom.settlements.find { it.containsPoint(b.centerX, b.centerY) }
                                val placeAr = hitStl?.nameAr ?: "المملكة الرئيسية"
                                pendingAlerts.add(
                                    PendingAlert(
                                        WarAlertType.SETTLEMENT_UNDER_ATTACK,
                                        "${WarAlertType.SETTLEMENT_UNDER_ATTACK.titleAr}: $placeAr تتعرض لقصف ${diplomacyManager.kingdomNameAr(state, p.ownerKingdomId)}",
                                        p.ownerKingdomId.ifEmpty { null },
                                        hitStl?.id,
                                        b.centerX,
                                        b.centerY
                                    )
                                )
                            }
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
        var updatedProfiles = state.enemyKingdomProfiles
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
            if (db.faction == Faction.PLAYER &&
                (db.type == BuildingType.WALL || db.type == BuildingType.GATE || db.type == BuildingType.TOWER)
            ) {
                val stl = playerSettlements.find { it.containsPoint(db.centerX, db.centerY) }
                val locLabel = stl?.nameAr ?: "المملكة الرئيسية"
                pendingAlerts.add(
                    PendingAlert(
                        WarAlertType.DEFENSES_BREACHED,
                        "${WarAlertType.DEFENSES_BREACHED.titleAr}: دُمّر ${db.type.labelAr} في $locLabel",
                        null,
                        stl?.id,
                        db.centerX,
                        db.centerY
                    )
                )
            }
            if (db.type == BuildingType.SETTLEMENT_CENTER) {
                val srcSettlements = if (db.faction == Faction.PLAYER) playerSettlements else enemySettlements
                val lostSettlement = srcSettlements.find { it.centerBuildingId == db.id || it.containsPoint(db.centerX, db.centerY) }
                val defenderKingdomId = lostSettlement?.effectiveKingdomId ?: db.effectiveKingdomId

                // Find hostile GROUND military units inside/adjacent to the settlement (Eagle/Roc CANNOT conquer!)
                val nearbyConquerors = if (lostSettlement != null) {
                    aliveUnits.filter { u ->
                        u.type.isMilitary &&
                            u.activity != UnitActivity.LOADED_IN_ROC &&
                            diplomacyManager.areHostile(state, u.faction, u.ownerKingdomId, db.faction, defenderKingdomId) &&
                            hypot(u.x - lostSettlement.baseTerritory.centerX, u.y - lostSettlement.baseTerritory.centerY) <=
                            lostSettlement.baseTerritory.radius + 5.5f
                    }
                } else emptyList()

                val winningGroup = nearbyConquerors
                    .groupBy { it.faction to it.effectiveKingdomId }
                    .maxByOrNull { it.value.size }
                    ?.key

                val conquerorFaction = winningGroup?.first
                val conquerorKingdomId = winningGroup?.second ?: ""

                if (lostSettlement != null && conquerorFaction != null && !state.kingdom(conquerorFaction).defeated) {
                    // TRUE CONQUEST: Transfer settlement, ALL surviving buildings/warehouses, & preserved resources!
                    val capturedCenterId = "bld_${seq++}"
                    val capturedCenter = db.copy(
                        id = capturedCenterId,
                        faction = conquerorFaction,
                        ownerKingdomId = conquerorKingdomId,
                        hp = db.maxHp * 0.45f,
                        buildProgress = 1f,
                        isComplete = true,
                        trainingQueue = emptyList(),
                        rallyPoint = null
                    )
                    // Preserve & transfer ALL surviving buildings inside the conquered settlement
                    for (bIdx in buildings.indices) {
                        val b = buildings[bIdx]
                        if (b.hp > 0f && b.type != BuildingType.TOWN_CENTER &&
                            effectiveKingdomId(b.faction, b.ownerKingdomId) == defenderKingdomId &&
                            lostSettlement.containsPoint(b.centerX, b.centerY)
                        ) {
                            buildings[bIdx] = b.copy(
                                faction = conquerorFaction,
                                ownerKingdomId = conquerorKingdomId,
                                trainingQueue = emptyList(),
                                rallyPoint = null
                            )
                        }
                    }
                    buildings.add(capturedCenter)

                    val conqueredSettlement = lostSettlement.copy(
                        faction = conquerorFaction,
                        ownerKingdomId = conquerorKingdomId,
                        centerBuildingId = capturedCenterId,
                        conqueredCount = lostSettlement.conqueredCount + 1
                    )
                    val spoils = com.example.game.model.ResourceAmounts(
                        food = GameConfig.SETTLEMENT_CONQUEST_LOOT_FOOD + lostSettlement.storedResources.food,
                        wood = GameConfig.SETTLEMENT_CONQUEST_LOOT_WOOD + lostSettlement.storedResources.wood,
                        stone = GameConfig.SETTLEMENT_CONQUEST_LOOT_STONE + lostSettlement.storedResources.stone,
                        iron = lostSettlement.storedResources.iron,
                        gold = GameConfig.SETTLEMENT_CONQUEST_LOOT_GOLD + lostSettlement.storedResources.gold,
                        copper = lostSettlement.storedResources.copper,
                        coal = lostSettlement.storedResources.coal
                    )

                    // Remove from previous owner
                    if (db.faction == Faction.PLAYER) {
                        playerSettlements = playerSettlements.filterNot { it.id == lostSettlement.id }
                    } else {
                        enemySettlements = enemySettlements.filterNot { it.id == lostSettlement.id }
                    }

                    // Add to new conqueror & award preserved settlement resources + spoils
                    if (conquerorFaction == Faction.PLAYER) {
                        playerSettlements = playerSettlements + conqueredSettlement
                        playerRes = playerRes.plus(spoils)
                        val isReclaim = lostSettlement.originalKingdomId == PLAYER_KINGDOM_ID
                        statusMsg = if (isReclaim) {
                            "استعدت مستوطنتك (${lostSettlement.nameAr}) مع جميع المباني والموارد!"
                        } else {
                            "انتصار! تم فتح ${lostSettlement.nameAr} والحفاظ على المباني والمخازن (+${spoils.gold} ذهب و+${spoils.wood} خشب)"
                        }
                    } else {
                        enemySettlements = enemySettlements + conqueredSettlement
                        enemyRes = enemyRes.plus(spoils)
                        val conquerorName = updatedProfiles.find { it.id == conquerorKingdomId }?.nameAr ?: "العدو"
                        updatedProfiles = updatedProfiles.map { p ->
                            if (p.id == conquerorKingdomId) p.copy(resources = p.resources.plus(spoils)) else p
                        }
                        statusMsg = if (db.faction == Faction.PLAYER) {
                            "سقطت مستوطنتك (${lostSettlement.nameAr}) بيد $conquerorName!"
                        } else if (lostSettlement.originalKingdomId == conquerorKingdomId) {
                            "استعادت $conquerorName مستوطنتها (${lostSettlement.nameAr})!"
                        } else {
                            "سيطرت $conquerorName على مستوطنة ${lostSettlement.nameAr}!"
                        }
                        if (db.faction == Faction.PLAYER) {
                            pendingAlerts.add(
                                PendingAlert(
                                    WarAlertType.SETTLEMENT_CONQUERED,
                                    "${WarAlertType.SETTLEMENT_CONQUERED.titleAr}: ${lostSettlement.nameAr} سقطت بيد $conquerorName",
                                    conquerorKingdomId,
                                    lostSettlement.id,
                                    lostSettlement.baseTerritory.centerX,
                                    lostSettlement.baseTerritory.centerY
                                )
                            )
                        } else {
                            pendingLogs.add(
                                PendingLog(statusMsg, lostSettlement.baseTerritory.centerX, lostSettlement.baseTerritory.centerY, false)
                            )
                        }
                    }
                    if (conquerorFaction == Faction.PLAYER) {
                        pendingLogs.add(
                            PendingLog(statusMsg, lostSettlement.baseTerritory.centerX, lostSettlement.baseTerritory.centerY, true)
                        )
                    }

                    // Trigger counterattack posture on the enemy kingdom that lost the settlement
                    if (db.faction == Faction.ENEMY) {
                        updatedProfiles = updatedProfiles.map { p ->
                            if (p.id == defenderKingdomId) {
                                p.copy(
                                    isCounterAttacking = true,
                                    nextAttackAt = minOf(p.nextAttackAt, state.elapsedTime + 22f),
                                    lastRaidedAt = state.elapsedTime
                                )
                            } else p
                        }
                    }
                } else {
                    // No surviving ground military conquerors nearby (e.g. Eagle alone cannot conquer!)
                    if (db.faction == Faction.PLAYER) {
                        if (lostSettlement != null) {
                            playerSettlements = playerSettlements.filterNot { it.id == lostSettlement.id }
                        }
                        statusMsg = "سقط مركز استيطاني! أصبحت الأرض محايدة لإعادة التأسيس"
                    } else {
                        if (lostSettlement != null) {
                            enemySettlements = enemySettlements.filterNot { it.id == lostSettlement.id }
                        }
                        statusMsg = "دُمّر مركز استيطاني للعدو! أصبحت الأرض محايدة (يلزم جيش بري للسيطرة)"
                    }
                }
            }
            if (db.type == BuildingType.TOWN_CENTER) {
                if (db.faction == Faction.PLAYER) {
                    playerDefeated = true
                    statusMsg = "سقط المركز الرئيسي لمملكتك! تم تعطيل الحماية"
                } else {
                    enemyDefeated = true
                    updatedProfiles = updatedProfiles.map { p ->
                        if (p.isMainEnemy) p.copy(defeated = true) else p
                    }
                    statusMsg = "انتصار! تم تدمير المركز الرئيسي للعدو وتعطيل حمايته"
                }
            }
        }

        // Update defeated status for secondary enemy kingdoms that lost all settlements
        updatedProfiles = updatedProfiles.map { p ->
            if (p.isMainEnemy) p
            else {
                val hasAnySettlement = enemySettlements.any { it.effectiveKingdomId == p.id }
                p.copy(defeated = !hasAnySettlement)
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
            enemyKingdomProfiles = updatedProfiles,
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
        pendingAlerts.forEach { a ->
            next = warIntelligenceManager.emitAlert(next, a.type, a.messageAr, a.kingdomId, a.settlementId, a.x, a.y)
        }
        pendingLogs.forEach { l ->
            next = warIntelligenceManager.appendBattleLog(next, l.messageAr, l.x, l.y, l.isCritical)
        }
        return next
    }

    private data class PendingAlert(
        val type: WarAlertType,
        val messageAr: String,
        val kingdomId: String?,
        val settlementId: String?,
        val x: Float,
        val y: Float
    )

    private data class PendingLog(
        val messageAr: String,
        val x: Float,
        val y: Float,
        val isCritical: Boolean
    )

    private fun findNearestVulnerableUnit(
        state: GameState,
        units: List<UnitEntity>,
        attackerFaction: Faction,
        attackerKingdomId: String,
        x: Float,
        y: Float,
        maxRange: Float
    ): Int {
        var bestIdx = -1
        var bestD2 = maxRange * maxRange
        for (i in units.indices) {
            val u = units[i]
            if (!diplomacyManager.areHostile(state, attackerFaction, attackerKingdomId, u.faction, u.ownerKingdomId) ||
                u.hp <= 0f || u.activity == UnitActivity.LOADED_IN_ROC
            ) continue
            if (peaceWarManager.isUnitProtectedByDiplomacy(state, attackerFaction, attackerKingdomId, u)) continue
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
        attackerFaction: Faction,
        attackerKingdomId: String,
        x: Float,
        y: Float,
        maxRange: Float
    ): Int = findPriorityBuilding(state, buildings, attackerFaction, attackerKingdomId, x, y, maxRange) { true }

    private fun findPriorityBuilding(
        state: GameState,
        buildings: List<Building>,
        attackerFaction: Faction,
        attackerKingdomId: String,
        x: Float,
        y: Float,
        maxRange: Float,
        predicate: (Building) -> Boolean
    ): Int {
        var bestIdx = -1
        var bestD2 = maxRange * maxRange
        for (i in buildings.indices) {
            val b = buildings[i]
            if (!diplomacyManager.areHostile(state, attackerFaction, attackerKingdomId, b.faction, b.ownerKingdomId) ||
                b.hp <= 0f || !predicate(b)
            ) continue
            if (peaceWarManager.isBuildingProtectedByDiplomacy(state, attackerFaction, attackerKingdomId, b)) continue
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
