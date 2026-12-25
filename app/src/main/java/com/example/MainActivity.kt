package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.AppScreen
import com.example.ui.GameViewModel
import com.example.ui.screens.GameScreen
import com.example.ui.screens.MainMenuScreen
import com.example.ui.theme.RocKingdomsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Clean edge-to-edge fullscreen without triggering Android's blocking immersive modal
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        setContent {
            RocKingdomsTheme {
                val vm: GameViewModel = viewModel()
                val uiState by vm.uiState.collectAsStateWithLifecycle()
                val saveSlots by vm.saveSlots.collectAsStateWithLifecycle()

                when (uiState.screen) {
                    AppScreen.MENU -> MainMenuScreen(
                        selectedDifficulty = uiState.selectedDifficulty,
                        saveSlots = saveSlots,
                        onSelectDifficulty = { vm.setDifficulty(it) },
                        onNewGame = { vm.startNewGame() },
                        onContinue = { vm.continueLatestSave() },
                        onLoadSlot = { vm.loadSlot(it) },
                        onDeleteSlot = { vm.deleteSlot(it) }
                    )
                    AppScreen.GAME -> GameScreen(
                        uiState = uiState,
                        worldManager = vm.worldManager,
                        saveSlots = saveSlots,
                        viewModel = vm
                    )
                }
            }
        }
    }
}
