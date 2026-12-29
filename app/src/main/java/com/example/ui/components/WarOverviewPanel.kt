package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.game.config.GameConfig
import com.example.game.model.DiplomaticStance
import com.example.game.model.Faction
import com.example.game.model.GameState
import com.example.game.model.PLAYER_KINGDOM_ID
import com.example.game.model.WarAlert
import com.example.game.model.WarAlertType
import com.example.ui.theme.AmberReturning
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeBevel
import com.example.ui.theme.CarvedStoneDark
import com.example.ui.theme.CarvedStoneMid
import com.example.ui.theme.CrimsonEnemy
import com.example.ui.theme.CrimsonGlow
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.LapisGlow
import com.example.ui.theme.MutedSand
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.WalnutWoodDark

@Composable
fun ActiveAlertBanner(
    alert: WarAlert,
    onLocate: () -> Unit,
    onOpenOverview: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (alert.type.severity) {
        3 -> CrimsonEnemy
        2 -> AmberReturning
        else -> LapisGlow
    }
    val textCol = if (alert.type.severity == 2) ObsidianSolid else ParchmentText
    Surface(
        onClick = onLocate,
        color = accent.copy(alpha = 0.94f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.3.dp, BrightGold),
        modifier = modifier.testTag("active_war_alert_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                if (alert.type == WarAlertType.ENEMY_RETREATING) Icons.Default.Shield else Icons.Default.Warning,
                contentDescription = alert.type.titleAr,
                tint = textCol,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = alert.messageAr,
                style = MaterialTheme.typography.labelSmall,
                color = textCol,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f, fill = false)
            )
            Surface(
                onClick = onOpenOverview,
                color = CarvedStoneDark.copy(alpha = 0.8f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.testTag("alert_open_war_panel_btn")
            ) {
                Text(
                    "التفاصيل",
                    style = MaterialTheme.typography.labelSmall,
                    color = BrightGold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

@Composable
fun WarOverviewPanel(
    gameState: GameState,
    onDeclareWar: (String) -> Unit,
    onNegotiatePeace: (String) -> Unit,
    onCeasefire: (String) -> Unit,
    onFormAlliance: (String, String) -> Unit,
    onFocusPoint: (Float, Float) -> Unit,
    onFocusAlert: (String) -> Unit,
    onClose: () -> Unit
) {
    val playerMil = gameState.units.filter { it.faction == Faction.PLAYER && it.type.isMilitary && it.hp > 0f }
    val playerReserve = playerMil.count { gameState.playerKingdom.containsPoint(it.x, it.y) }
    val playerPower = playerMil.sumOf {
        when (it.type) {
            com.example.game.model.UnitType.DEMOLITION -> 4
            com.example.game.model.UnitType.ARCHER -> 2
            com.example.game.model.UnitType.INFANTRY -> 2
            com.example.game.model.UnitType.WORKER -> 0
        }
    }

    Surface(
        color = Color(0xC6101412),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, BronzeBevel.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .testTag("war_overview_panel")
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = BrightGold)
                    Text("غرفة الحرب والاستخبارات", style = MaterialTheme.typography.titleMedium, color = BrightGold, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onClose, modifier = Modifier.testTag("war_overview_close_btn")) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }

            // Player military summary
            Surface(
                color = WalnutWoodDark.copy(alpha = 0.92f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.2.dp, LapisGlow),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "حالة المملكة: ${gameState.playerKingdom.peaceWarState.labelAr}",
                            style = MaterialTheme.typography.labelLarge,
                            color = when (gameState.playerKingdom.peaceWarState) {
                                com.example.game.model.PeaceWarState.PEACE -> EmeraldPeace
                                com.example.game.model.PeaceWarState.WAR -> CrimsonGlow
                                com.example.game.model.PeaceWarState.RETURNING_TO_PEACE -> AmberReturning
                            },
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            "القوة العسكرية: $playerPower • الجنود: ${playerMil.size} • الاحتياطي بالداخل: $playerReserve",
                            style = MaterialTheme.typography.labelSmall,
                            color = ParchmentText
                        )
                    }
                    Text(
                        "المستوطنات المهددة: ${gameState.threatenedSettlementIds.size}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (gameState.threatenedSettlementIds.isNotEmpty()) CrimsonGlow else EmeraldPeace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Diplomacy & Fog-gated Enemy Intelligence cards
            Text("العلاقات الدبلوماسية والمعلومات المرصودة", style = MaterialTheme.typography.labelLarge, color = BrightGold)
            val hostileEnemyIds = gameState.enemyKingdomProfiles
                .filter { p ->
                    !p.defeated && gameState.diplomaticRelations.any {
                        it.matches(PLAYER_KINGDOM_ID, p.id) && it.stance == DiplomaticStance.WAR
                    }
                }
                .map { it.id }

            gameState.enemyKingdomProfiles.forEach { profile ->
                val rel = gameState.diplomaticRelations.firstOrNull { it.matches(PLAYER_KINGDOM_ID, profile.id) }
                val stance = rel?.stance ?: DiplomaticStance.WAR
                val kCol = Color(profile.colorHex)
                val kGlow = Color(profile.glowColorHex)
                val stanceColor = when (stance) {
                    DiplomaticStance.WAR -> CrimsonGlow
                    DiplomaticStance.NEUTRAL -> MutedSand
                    DiplomaticStance.CEASEFIRE -> AmberReturning
                    DiplomaticStance.ALLY -> EmeraldPeace
                }
                val intel = gameState.detectedIntel.find {
                    it.kingdomId == profile.id && (gameState.elapsedTime - it.lastSeenAt) <= GameConfig.INTEL_STALE_SEC
                }
                val sharedEnemyCandidate = hostileEnemyIds.firstOrNull { it != profile.id }

                Surface(
                    color = SlateSurface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.3.dp, kCol),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(color = kCol, shape = RoundedCornerShape(4.dp), modifier = Modifier.size(14.dp)) {}
                                Text(
                                    "${profile.nameAr} • ${profile.personality.labelAr}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = kGlow,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Surface(
                                color = stanceColor.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, stanceColor)
                            ) {
                                Text(
                                    if (profile.defeated) "مهزومة" else stance.labelAr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (profile.defeated) CrimsonEnemy else stanceColor,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }

                        // Strictly Fog-of-War gated intel display!
                        if (intel != null) {
                            Text(
                                "رصد استخباراتي: ${intel.observedPhase.labelAr} • قوات مرئية: ${intel.observedForceCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ParchmentText
                            )
                        } else {
                            Text(
                                "معلومات غير متاحة — استكشف بالصقر أو الكشاف لكشف نوايا المملكة",
                                style = MaterialTheme.typography.labelSmall,
                                color = MutedSand
                            )
                        }

                        if (!profile.defeated) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (stance != DiplomaticStance.WAR) {
                                    Button(
                                        onClick = { onDeclareWar(profile.id) },
                                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonEnemy, contentColor = ParchmentText),
                                        modifier = Modifier.height(48.dp).testTag("declare_war_${profile.id}_btn")
                                    ) { Text("إعلان حرب", style = MaterialTheme.typography.labelSmall) }
                                } else {
                                    Button(
                                        onClick = { onCeasefire(profile.id) },
                                        colors = ButtonDefaults.buttonColors(containerColor = AmberReturning, contentColor = ObsidianSolid),
                                        modifier = Modifier.height(48.dp).testTag("ceasefire_${profile.id}_btn")
                                    ) { Text("هدنة", style = MaterialTheme.typography.labelSmall) }
                                    OutlinedButton(
                                        onClick = { onNegotiatePeace(profile.id) },
                                        border = BorderStroke(1.dp, EmeraldPeace),
                                        modifier = Modifier.height(48.dp).testTag("peace_${profile.id}_btn")
                                    ) { Text("سلام", color = EmeraldPeace, style = MaterialTheme.typography.labelSmall) }
                                }
                                if (stance == DiplomaticStance.NEUTRAL && sharedEnemyCandidate != null) {
                                    Button(
                                        onClick = { onFormAlliance(profile.id, sharedEnemyCandidate) },
                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPeace, contentColor = ObsidianSolid),
                                        modifier = Modifier.height(48.dp).testTag("ally_${profile.id}_btn")
                                    ) { Text("تحالف مؤقت", style = MaterialTheme.typography.labelSmall) }
                                }
                                if (intel != null) {
                                    OutlinedButton(
                                        onClick = { onFocusPoint(intel.lastSeenX, intel.lastSeenY) },
                                        border = BorderStroke(1.dp, BrightGold),
                                        modifier = Modifier.height(48.dp)
                                    ) {
                                        Icon(Icons.Default.LocationOn, contentDescription = null, tint = BrightGold, modifier = Modifier.size(14.dp))
                                        Text("تتبع", color = BrightGold, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Threatened settlements section
            if (gameState.threatenedSettlementIds.isNotEmpty()) {
                Text("المستوطنات المهددة", style = MaterialTheme.typography.labelLarge, color = CrimsonGlow)
                gameState.playerKingdom.settlements
                    .filter { it.id in gameState.threatenedSettlementIds }
                    .forEach { stl ->
                        Surface(
                            onClick = { onFocusPoint(stl.baseTerritory.centerX, stl.baseTerritory.centerY) },
                            color = CrimsonEnemy.copy(alpha = 0.25f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, CrimsonGlow),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("⚠ ${stl.nameAr} معرضة للخطر", style = MaterialTheme.typography.labelMedium, color = ParchmentText, fontWeight = FontWeight.Bold)
                                Text("انتقال", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                            }
                        }
                    }
            }

            // Early warnings & recent battle log
            Text("الإنذارات وسجل المعارك (${gameState.battleLog.size})", style = MaterialTheme.typography.labelLarge, color = BrightGold)
            if (gameState.warAlerts.isEmpty() && gameState.battleLog.isEmpty()) {
                Text("لا توجد إنذارات أو معارك مسجلة حالياً.", style = MaterialTheme.typography.labelSmall, color = MutedSand)
            } else {
                gameState.warAlerts.take(5).forEach { alert ->
                    Surface(
                        onClick = { onFocusAlert(alert.id) },
                        color = CarvedStoneMid,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, if (alert.type.severity >= 3) CrimsonEnemy else AmberReturning),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(alert.messageAr, style = MaterialTheme.typography.labelSmall, color = ParchmentText, modifier = Modifier.weight(1f))
                            Text("موقع", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                        }
                    }
                }
                gameState.battleLog.take(6).forEach { log ->
                    Surface(
                        onClick = { onFocusPoint(log.worldX, log.worldY) },
                        color = WalnutWoodDark.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            log.messageAr,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (log.isCritical) CrimsonGlow else MutedSand,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}
