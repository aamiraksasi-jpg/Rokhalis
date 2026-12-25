package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.game.data.SaveSlotEntity
import com.example.game.model.GameDifficulty
import com.example.ui.components.SaveLoadPanel
import com.example.ui.theme.BrightGold
import com.example.ui.theme.BronzeEdge
import com.example.ui.theme.EmeraldPeace
import com.example.ui.theme.MutedSand
import com.example.ui.theme.ObsidianPanel
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SlateSurface

@Composable
fun MainMenuScreen(
    selectedDifficulty: GameDifficulty,
    saveSlots: List<SaveSlotEntity>,
    onSelectDifficulty: (GameDifficulty) -> Unit,
    onNewGame: () -> Unit,
    onContinue: () -> Unit,
    onLoadSlot: (String) -> Unit,
    onDeleteSlot: (String) -> Unit
) {
    var showLoads by remember { mutableStateOf(false) }
    val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_menu_hero_1798195400977) else null

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianSolid)
    ) {
        val isPortrait = maxHeight >= maxWidth

        // Fullscreen painted kingdom valley backdrop with soaring golden Roc
        AsyncImage(
            model = R.drawable.img_menu_hero_1798195400977,
            contentDescription = "مشهد المملكة وطائر الرخ",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            alignment = if (isPortrait) Alignment.TopCenter else Alignment.Center,
            modifier = Modifier.fillMaxSize()
        )

        // Adaptive high-contrast gradient veil placed strictly behind the Arabic RTL text
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isPortrait) {
                        Brush.verticalGradient(
                            0.0f to Color(0x000A0E15),
                            0.38f to Color(0x220A0E15),
                            0.58f to Color(0xC80D121A),
                            1.0f to Color(0xF50B0F16)
                        )
                    } else {
                        // In RTL, content sits on the RIGHT side -> darken the right edge!
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0x220D121A),
                                Color(0x880D121A),
                                Color(0xEE0C1119)
                            )
                        )
                    }
                )
        )

        if (isPortrait) {
            // Fullscreen Portrait layout: soaring Roc showcases the top half, crisp controls sit comfortably below
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
            ) {
                if (showLoads) {
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        SaveLoadPanel(
                            slots = saveSlots,
                            inGame = false,
                            onSave = { _, _ -> },
                            onLoad = { id ->
                                showLoads = false
                                onLoadSlot(id)
                            },
                            onDelete = onDeleteSlot,
                            onClose = { showLoads = false }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = ObsidianPanel,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, BronzeEdge)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.FlightTakeoff, contentDescription = null, tint = BrightGold)
                                Text("استراتيجية فورية • دون إنترنت", style = MaterialTheme.typography.labelLarge, color = BrightGold)
                            }
                        }

                        Text(
                            text = "أجنحة الرخ",
                            style = MaterialTheme.typography.displayLarge,
                            color = BrightGold,
                            textAlign = TextAlign.Center
                        )

                        Text(
                            text = "ابنِ مملكتك، ازرع أرضك، احمِ حدودك بالسلام، وانقل جيوشك في السماء على أجنحة طائر الرخ الأسطوري.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ParchmentText,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            GameDifficulty.entries.forEach { diff ->
                                val active = diff == selectedDifficulty
                                Surface(
                                    onClick = { onSelectDifficulty(diff) },
                                    color = if (active) RoyalGold else SlateSurface.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, if (active) BrightGold else BronzeEdge),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("diff_${diff.name.lowercase()}")
                                ) {
                                    Text(
                                        diff.labelAr,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (active) ObsidianSolid else ParchmentText,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(vertical = 12.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        Button(
                            onClick = onNewGame,
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("new_game_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                            Text("لعبة جديدة", style = MaterialTheme.typography.titleMedium)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (saveSlots.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onContinue,
                                    border = BorderStroke(1.5.dp, EmeraldPeace),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("continue_button")
                                ) {
                                    Text("متابعة", color = EmeraldPeace, style = MaterialTheme.typography.titleMedium)
                                }
                            }
                            OutlinedButton(
                                onClick = { showLoads = true },
                                border = BorderStroke(1.2.dp, BronzeEdge),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("load_saves_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, tint = BrightGold, modifier = Modifier.padding(end = 6.dp))
                                Text("ملفات الحفظ", color = ParchmentText, style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        Text(
                            "الإصدار الأول (المرحلة 1) • يدعم العربية بالكامل",
                            style = MaterialTheme.typography.labelSmall,
                            color = MutedSand,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        } else {
            // Fullscreen Landscape layout (adaptive across 16:9 to 21:9, cutout-safe, scrollable on compact heights)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = ObsidianPanel,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BronzeEdge)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.FlightTakeoff, contentDescription = null, tint = BrightGold)
                            Text("استراتيجية فورية • دون إنترنت", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                        }
                    }

                    Text(
                        text = "أجنحة الرخ",
                        style = MaterialTheme.typography.displayLarge,
                        color = BrightGold
                    )
                    Text(
                        text = "ابنِ مملكتك، ازرع أرضك، احمِ حدودك بالسلام، وانقل جيوشك في السماء على أجنحة طائر الرخ الأسطوري.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ParchmentText
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GameDifficulty.entries.forEach { diff ->
                            val active = diff == selectedDifficulty
                            Surface(
                                onClick = { onSelectDifficulty(diff) },
                                color = if (active) RoyalGold else SlateSurface.copy(alpha = 0.88f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (active) BrightGold else BronzeEdge),
                                modifier = Modifier.testTag("diff_${diff.name.lowercase()}")
                            ) {
                                Text(
                                    diff.labelAr,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (active) ObsidianSolid else ParchmentText,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onNewGame,
                            colors = ButtonDefaults.buttonColors(containerColor = RoyalGold, contentColor = ObsidianSolid),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("new_game_button")
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                            Text("لعبة جديدة", style = MaterialTheme.typography.titleMedium)
                        }

                        if (saveSlots.isNotEmpty()) {
                            OutlinedButton(
                                onClick = onContinue,
                                border = BorderStroke(1.5.dp, EmeraldPeace),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("continue_button")
                            ) {
                                Text("متابعة", color = EmeraldPeace, style = MaterialTheme.typography.titleMedium)
                            }
                        }

                        OutlinedButton(
                            onClick = { showLoads = true },
                            border = BorderStroke(1.dp, BronzeEdge),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("load_saves_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, tint = BrightGold, modifier = Modifier.padding(end = 4.dp))
                            Text("الحفظ", color = ParchmentText)
                        }
                    }

                    Text(
                        "الإصدار الأول (المرحلة 1) • يدعم العربية بالكامل",
                        style = MaterialTheme.typography.labelSmall,
                        color = MutedSand
                    )
                }

                if (showLoads) {
                    SaveLoadPanel(
                        slots = saveSlots,
                        inGame = false,
                        onSave = { _, _ -> },
                        onLoad = { id ->
                            showLoads = false
                            onLoadSlot(id)
                        },
                        onDelete = onDeleteSlot,
                        onClose = { showLoads = false }
                    )
                }
            }
        }
    }
}
