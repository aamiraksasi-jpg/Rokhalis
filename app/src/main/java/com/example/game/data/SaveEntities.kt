package com.example.game.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "save_slots")
data class SaveSlotEntity(
    @PrimaryKey val slotId: String,
    val titleAr: String,
    val updatedAtMs: Long,
    val elapsedSeconds: Int,
    val difficultyName: String,
    val peaceStateName: String,
    val playerUnitsCount: Int,
    val payloadJson: String,
    val territoryCount: Int = 1
)

@Dao
interface SaveSlotDao {
    @Query("SELECT * FROM save_slots ORDER BY updatedAtMs DESC")
    fun observeAllSlots(): Flow<List<SaveSlotEntity>>

    @Query("SELECT * FROM save_slots WHERE slotId = :slotId LIMIT 1")
    suspend fun getSlot(slotId: String): SaveSlotEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSlot(slot: SaveSlotEntity)

    @Query("DELETE FROM save_slots WHERE slotId = :slotId")
    suspend fun deleteSlot(slotId: String)
}

@Database(entities = [SaveSlotEntity::class], version = 2, exportSchema = false)
abstract class RocGameDatabase : RoomDatabase() {
    abstract fun saveSlotDao(): SaveSlotDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE save_slots ADD COLUMN territoryCount INTEGER NOT NULL DEFAULT 1")
            }
        }
    }
}
