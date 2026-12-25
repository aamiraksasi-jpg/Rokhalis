package com.example.game.data

import android.content.Context
import androidx.room.Room
import com.example.game.model.GameState
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class SaveManager(context: Context) {

    private val database: RocGameDatabase = Room.databaseBuilder(
        context.applicationContext,
        RocGameDatabase::class.java,
        "roc_kingdoms_saves.db"
    )
        .addMigrations(RocGameDatabase.MIGRATION_1_2)
        .build()

    private val dao: SaveSlotDao = database.saveSlotDao()

    private val moshi: Moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val stateAdapter = moshi.adapter(GameState::class.java)

    val allSlots: Flow<List<SaveSlotEntity>> = dao.observeAllSlots()

    suspend fun saveGame(slotId: String, titleAr: String, state: GameState): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val json = stateAdapter.toJson(state)
                val entity = SaveSlotEntity(
                    slotId = slotId,
                    titleAr = titleAr,
                    updatedAtMs = System.currentTimeMillis(),
                    elapsedSeconds = state.elapsedTime.toInt(),
                    difficultyName = state.difficulty.labelAr,
                    peaceStateName = state.playerKingdom.peaceWarState.labelAr,
                    playerUnitsCount = state.units.count { it.faction == com.example.game.model.Faction.PLAYER },
                    payloadJson = json,
                    territoryCount = state.playerKingdom.allTerritories().size
                )
                dao.upsertSlot(entity)
            }
        }

    suspend fun loadGame(slotId: String): Result<GameState?> = withContext(Dispatchers.IO) {
        runCatching {
            val slot = dao.getSlot(slotId) ?: return@runCatching null
            stateAdapter.fromJson(slot.payloadJson)
        }
    }

    suspend fun deleteSlot(slotId: String) = withContext(Dispatchers.IO) {
        dao.deleteSlot(slotId)
    }
}
