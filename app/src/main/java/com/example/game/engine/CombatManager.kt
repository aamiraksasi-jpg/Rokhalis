package com.example.game.engine

import com.example.game.config.GameConfig
import com.example.game.model.Building
import com.example.game.model.BuildingType
import com.example.game.model.Faction
import com.example.game.model.FxKind
import com.example.game.model.GameState
import com.example.game.model.Projectile
import com.example.game.model.ResearchType
import com.example.game.model.UnitActivity
import com.example.game.model.UnitEntity
import com.example.game.model.VisualEffect
import kotlin.math.hypot

class CombatManager(
    private val peaceWarManager: PeaceWarManager
) {

    /**
     * Strict combat rules:
     * 1) NEVER targets, attacks, or damages any Roc.
     * 2) NEVER damages buildings or units protected by PEACE territory.
     * 3) Demolition units deal heavy bonus damage against buildings & towers.
     * 4) Records combat timestamps so peace cannot be restored mid-fight.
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

            // Find preferred explicit target if still valid & vulnerable
            var targetUnitIdx = u.targetEntityId?.let { tid ->
                units.indexOfFirst { it.id == tid && it.faction == enemyFaction && it.hp > 0f && !peaceWarManager.isUnitProtected(state, it) }
            } ?: -1
            var targetBldIdx = if (targetUnitIdx < 0) {
                u.targetEntityId?.let { tid ->
                    buildings.indexOfFirst { it.id == tid && it.faction == enemyFaction && it.hp > 0f && !peaceWarManager.isBuildingProtected(state, it) }
                } ?: -1
            } else -1

            // Auto-acquire nearby enemy units/buildings when idle or attacking
            if (targetUnitIdx < 0 && targetBldIdx < 0) {
                val searchRadius = if (u.type == com.example.game.model.UnitType.DEMOLITION) 9f else 7.5f
                if (u.type == com.example.game.model.UnitType.DEMOLITION) {
                    targetBldIdx = findNearestVulnerableBuilding(state, buildings, enemyFaction, u.x, u.y, searchRadius)
                    if (targetBldIdx < 0) {
                        targetUnitIdx = findNearestVulnerableUnit(state, units, enemyFaction, u.x, u.y, searchRadius * 0.8f)
                    }
                } else {
                    targetUnitIdx = findNearestVulnerableUnit(state, units, enemyFaction, u.x, u.y, searchRadius)
                    if (targetUnitIdx < 0) {
                        targetBldIdx = findNearestVulnerableBuilding(state, buildings, enemyFaction, u.x, u.y, searchRadius)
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
                                Projectile(
                                    id = "p_${seq++}",
                                    faction = u.faction,
                                    fromX = u.x,
                                    fromY = u.y,
                                    toX = target.x,
                                    toY = target.y,
                                    speed = 2.8f,
                                    targetId = target.id,
                                    damage = dmg
                                )
                            )
                        } else {
                            val armor = (GameConfig.UNIT_DEFS[target.type]?.armor ?: 0f) +
                                state.kingdom(target.faction).researchLevel(ResearchType.UNIT_ARMOR) * 2f
                            val applied = (dmg - armor).coerceAtLeast(2f)
                            units[targetUnitIdx] = target.copy(hp = target.hp - applied)
                            effects.add(
                                VisualEffect(
                                    id = "fx_${seq++}",
                                    kind = FxKind.HIT,
                                    x = target.x,
                                    y = target.y,
                                    life = 0.25f,
                                    maxLife = 0.25f
                                )
                            )
                        }
                        markCombat(u.faction)
                        markCombat(target.faction)
                        units[i] = u.copy(attackCooldown = def.attackCooldown, facingRight = target.x >= u.x, activity = UnitActivity.ATTACKING)
                    } else {
                        units[i] = u.copy(attackCooldown = cooldown, facingRight = target.x >= u.x)
                    }
                } else {
                    units[i] = u.copy(
                        attackCooldown = cooldown,
                        targetEntityId = target.id,
                        targetX = target.x,
                        targetY = target.y,
                        activity = if (u.activity == UnitActivity.MOVING && u.targetEntityId == null) u.activity else UnitActivity.ATTACKING
                    )
                }
            } else if (targetBldIdx >= 0) {
                val target = buildings[targetBldIdx]
                val dist = hypot(target.centerX - u.x, target.centerY - u.y) - target.sizeTiles * 0.45f
                if (dist <= def.attackRange) {
                    if (cooldown <= 0f) {
                        val dmg = def.attackDamage * attackBonus * def.buildingBonusMultiplier
                        if (def.attackRange > 2.2f) {
                            projectiles.add(
                                Projectile(
                                    id = "p_${seq++}",
                                    faction = u.faction,
                                    fromX = u.x,
                                    fromY = u.y,
                                    toX = target.centerX,
                                    toY = target.centerY,
                                    speed = 2.6f,
                                    targetId = target.id,
                                    damage = dmg
                                )
                            )
                        } else {
                            buildings[targetBldIdx] = target.copy(hp = target.hp - dmg, lastCombatTime = state.elapsedTime)
                            effects.add(
                                VisualEffect(
                                    id = "fx_${seq++}",
                                    kind = if (def.buildingBonusMultiplier > 1.5f) FxKind.EXPLOSION else FxKind.HIT,
                                    x = target.centerX,
                                    y = target.centerY,
                                    life = if (def.buildingBonusMultiplier > 1.5f) 0.45f else 0.25f,
                                    maxLife = if (def.buildingBonusMultiplier > 1.5f) 0.45f else 0.25f
                                )
                            )
                        }
                        markCombat(u.faction)
                        markCombat(target.faction)
                        units[i] = u.copy(attackCooldown = def.attackCooldown, facingRight = target.centerX >= u.x, activity = UnitActivity.ATTACKING)
                    } else {
                        units[i] = u.copy(attackCooldown = cooldown, facingRight = target.centerX >= u.x)
                    }
                } else {
                    units[i] = u.copy(
                        attackCooldown = cooldown,
                        targetEntityId = target.id,
                        targetX = target.centerX,
                        targetY = target.centerY,
                        activity = if (u.activity == UnitActivity.MOVING && u.targetEntityId == null) u.activity else UnitActivity.ATTACKING
                    )
                }
            } else {
                val clearedActivity = if (u.activity == UnitActivity.ATTACKING && u.targetX == null) UnitActivity.IDLE else u.activity
                units[i] = u.copy(attackCooldown = cooldown, activity = clearedActivity)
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
                    Projectile(
                        id = "p_${seq++}",
                        faction = b.faction,
                        fromX = b.centerX,
                        fromY = b.centerY - 0.5f,
                        toX = target.x,
                        toY = target.y,
                        speed = 3.6f,
                        targetId = target.id,
                        damage = dmg,
                        isTowerShot = true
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

        // Remove dead units & destroyed buildings with explosion FX
        val aliveUnits = units.filter { it.hp > 0f }
        val destroyedBuildings = buildings.filter { it.hp <= 0f }
        destroyedBuildings.forEach { db ->
            effects.add(VisualEffect("fx_${seq++}", FxKind.EXPLOSION, db.centerX, db.centerY, 0.85f, 0.85f))
        }
        val aliveBuildings = buildings.filter { it.hp > 0f }

        // Clean loaded unit refs if any died externally (impossible inside Roc, safe guard)
        val aliveIds = aliveUnits.map { it.id }.toSet()

        // Update FX lifetimes
        val activeEffects = effects.mapNotNull { fx ->
            val nl = fx.life - dt
            if (nl <= 0f) null else fx.copy(life = nl)
        }

        var next = state.copy(
            units = aliveUnits,
            buildings = aliveBuildings,
            projectiles = remainingProjectiles,
            effects = activeEffects.takeLast(60),
            nextEntitySeq = seq,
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
    ): Int {
        var bestIdx = -1
        var bestD2 = maxRange * maxRange
        for (i in buildings.indices) {
            val b = buildings[i]
            if (b.faction != faction || b.hp <= 0f) continue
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
