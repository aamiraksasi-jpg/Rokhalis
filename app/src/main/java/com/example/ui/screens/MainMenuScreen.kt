package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.example.ui.theme.ObsidianPanel
import com.example.ui.theme.ObsidianSolid
import com.example.ui.theme.ParchmentText
import com.example.ui.theme.RoyalGold
import com.example.ui.theme.SlateSurface

private data class ArtShowcaseItem(
    val titleAr: String,
    val subtitleAr: String,
    val resId: Int,
    val aspect: Float
)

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
    var showGallery by remember { mutableStateOf(false) }
    val previewHero = if (LocalInspectionMode.current) painterResource(R.drawable.rokhalis_hero_banner_1798409352145) else null
    val previewRoc = if (LocalInspectionMode.current) painterResource(R.drawable.mythical_roc_unit_1798409352214) else null

    val galleryItems = remember {
        listOf(
            ArtShowcaseItem(
                titleAr = "الممالك الثلاث وطائر الرخ",
                subtitleAr = "البانر الرئيسي السينمائي وقت الغروب",
                resId = R.drawable.rokhalis_hero_banner_1798409352145,
                aspect = 16f / 9f
            ),
            ArtShowcaseItem(
                titleAr = "مشهد البيئة الاستراتيجية",
                subtitleAr = "مستوطنة بمنظور مائل بلا شبكة، مزارع وأسوار ونهر وغابات",
                resId = R.drawable.rokhalis_rts_scene_1798409351905,
                aspect = 16f / 9f
            ),
            ArtShowcaseItem(
                titleAr = "طائر الرخ الأسطوري",
                subtitleAr = "بطاقة وحدة الاستكشاف والنقل الجوي",
                resId = R.drawable.mythical_roc_unit_1798409352214,
                aspect = 1f
            ),
            ArtShowcaseItem(
                titleAr = "تصميم المباني والموارد",
                subtitleAr = "ثكنة، برج مراقبة، سوق، ومنجم ذهب بنفس الإضاءة والظلال",
                resId = R.drawable.rts_buildings_sheet_1798409352672,
                aspect = 4f / 3f
            )
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianSolid)
    ) {
        val isPortrait = maxHeight >= maxWidth

        // Fullscreen cinematic golden-hour hero banner showing the 3 kingdoms and soaring Roc
        AsyncImage(
            model = R.drawable.rokhalis_hero_banner_1798409352145,
            contentDescription = "بانر Rokhalis السينمائي للممالك الثلاث وطائر الرخ",
            placeholder = previewHero,
            error = previewHero,
            contentScale = ContentScale.Crop,
            alignment = if (isPortrait) Alignment.TopCenter else Alignment.Center,
            modifier = Modifier.fillMaxSize()
        )

        // Adaptive cinematic gradient veil behind the Arabic RTL menu controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isPortrait) {
                        Brush.verticalGradient(
                            0.0f to Color(0x000A0E15),
                            0.36f to Color(0x280A0E15),
                            0.58f to Color(0xC20D121A),
                            1.0f to Color(0xF20B0F16)
                        )
                    } else {
                        Brush.horizontalGradient(
                            colors = listOf(
                                Color(0x140D121A),
                                Color(0x7A0D121A),
                                Color(0xEA0C1119)
                            )
                        )
                    }
                )
        )

        if (isPortrait) {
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
                } else if (showGallery) {
                    Box(modifier = Modifier.align(Alignment.Center)) {
                        ArtGalleryCard(
                            items = galleryItems,
                            onClose = { showGallery = false },
                            modifier = Modifier.widthIn(max = 360.dp)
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
                        // Circular Roc emblem portrait + badge
                        AsyncImage(
                            model = R.drawable.mythical_roc_unit_1798409352214,
                            contentDescription = "شعار طائر الرخ الأسطوري",
                            placeholder = previewRoc,
                            error = previewRoc,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(76.dp)
                                .clip(CircleShape)
                                .background(ObsidianPanel)
                        )

                        Surface(
                            color = ObsidianPanel.copy(alpha = 0.80f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, BronzeEdge)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.FlightTakeoff, contentDescription = null, tint = BrightGold, modifier = Modifier.size(16.dp))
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
                            text = "ابنِ مملكتك، توسّع بالمستوطنات، واكتشف الممالك الثلاث على أجنحة طائر الرخ الأسطوري.",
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
                                    color = if (active) RoyalGold else SlateSurface.copy(alpha = 0.86f),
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

                        Spacer(Modifier.height(2.dp))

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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (saveSlots.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onContinue,
                                    border = BorderStroke(1.4.dp, EmeraldPeace),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("continue_button")
                                ) {
                                    Text("متابعة", color = EmeraldPeace, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            OutlinedButton(
                                onClick = { showLoads = true },
                                border = BorderStroke(1.2.dp, BronzeEdge),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("load_saves_button")
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, tint = BrightGold, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("الحفظ", color = ParchmentText, style = MaterialTheme.typography.labelLarge)
                            }
                            OutlinedButton(
                                onClick = { showGallery = true },
                                border = BorderStroke(1.2.dp, BrightGold.copy(alpha = 0.7f)),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("art_gallery_button")
                            ) {
                                Icon(Icons.Default.Collections, contentDescription = null, tint = BrightGold, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("المعرض", color = BrightGold, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        } else {
            // Modern cinematic Landscape layout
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = ObsidianPanel,
                            shape = CircleShape,
                            border = BorderStroke(1.8.dp, BrightGold)
                        ) {
                            AsyncImage(
                                model = R.drawable.mythical_roc_unit_1798409352214,
                                contentDescription = "شعار طائر الرخ الأسطوري",
                                placeholder = previewRoc,
                                error = previewRoc,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(64.dp).clip(CircleShape)
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Surface(
                                color = ObsidianPanel.copy(alpha = 0.78f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(0.9.dp, BronzeEdge)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(Icons.Default.FlightTakeoff, contentDescription = null, tint = BrightGold, modifier = Modifier.size(14.dp))
                                    Text("استراتيجية فورية • دون إنترنت", style = MaterialTheme.typography.labelSmall, color = BrightGold)
                                }
                            }
                            Text(
                                text = "أجنحة الرخ",
                                style = MaterialTheme.typography.displayLarge,
                                color = BrightGold
                            )
                        }
                    }

                    Text(
                        text = "ابنِ مملكتك، توسّع بالمستوطنات، واكتشف الممالك الثلاث على أجنحة طائر الرخ الأسطوري.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ParchmentText
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GameDifficulty.entries.forEach { diff ->
                            val active = diff == selectedDifficulty
                            Surface(
                                onClick = { onSelectDifficulty(diff) },
                                color = if (active) RoyalGold else SlateSurface.copy(alpha = 0.85f),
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

                    Spacer(Modifier.height(2.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                                border = BorderStroke(1.4.dp, EmeraldPeace),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("continue_button")
                            ) {
                                Text("متابعة", color = EmeraldPeace, style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        OutlinedButton(
                            onClick = { showLoads = true; showGallery = false },
                            border = BorderStroke(1.dp, BronzeEdge),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("load_saves_button")
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, tint = BrightGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("الحفظ", color = ParchmentText)
                        }

                        OutlinedButton(
                            onClick = { showGallery = !showGallery; showLoads = false },
                            border = BorderStroke(1.dp, BrightGold.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("art_gallery_button")
                        ) {
                            Icon(Icons.Default.Collections, contentDescription = null, tint = BrightGold, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("المعرض", color = BrightGold)
                        }
                    }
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
                } else if (showGallery) {
                    ArtGalleryCard(
                        items = galleryItems,
                        onClose = { showGallery = false },
                        modifier = Modifier.widthIn(max = 360.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ArtGalleryCard(
    items: List<ArtShowcaseItem>,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedIdx by remember { mutableIntStateOf(0) }
    val item = items[selectedIdx.coerceIn(0, items.lastIndex)]
    val preview = if (LocalInspectionMode.current) painterResource(item.resId) else null

    Surface(
        color = Color(0xDA0E1318),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.2.dp, BrightGold.copy(alpha = 0.75f)),
        modifier = modifier.padding(6.dp).testTag("art_gallery_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("الأعمال البصرية لـ Rokhalis", style = MaterialTheme.typography.titleMedium, color = BrightGold)
                IconButton(onClick = onClose, modifier = Modifier.testTag("art_gallery_close_btn")) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = ParchmentText)
                }
            }

            AsyncImage(
                model = item.resId,
                contentDescription = item.titleAr,
                placeholder = preview,
                error = preview,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
            )

            Text(item.titleAr, style = MaterialTheme.typography.labelLarge, color = BrightGold, fontWeight = FontWeight.Bold)
            Text(item.subtitleAr, style = MaterialTheme.typography.labelSmall, color = ParchmentText)

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items.forEachIndexed { idx, art ->
                    val active = idx == selectedIdx
                    Surface(
                        onClick = { selectedIdx = idx },
                        color = if (active) RoyalGold else SlateSurface.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, if (active) BrightGold else BronzeEdge.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("gallery_tab_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            AsyncImage(
                                model = art.resId,
                                contentDescription = art.titleAr,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(6.dp))
                            )
                        }
                    }
                }
            }
        }
    }
}
