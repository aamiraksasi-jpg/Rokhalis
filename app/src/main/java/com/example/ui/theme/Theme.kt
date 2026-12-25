package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val RoyalDarkScheme = darkColorScheme(
    primary = RoyalGold,
    onPrimary = ObsidianSolid,
    secondary = LapisPlayer,
    onSecondary = ParchmentText,
    tertiary = EmeraldPeace,
    background = ObsidianSolid,
    onBackground = ParchmentText,
    surface = SlateSurface,
    onSurface = ParchmentText,
    error = CrimsonEnemy,
    onError = ParchmentText,
    outline = BronzeEdge
)

@Composable
fun RocKingdomsTheme(
    content: @Composable () -> Unit
) {
    // Arabic RTL layout direction enforced by default for authentic menus & HUD
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = RoyalDarkScheme,
            typography = Typography,
            content = content
        )
    }
}
