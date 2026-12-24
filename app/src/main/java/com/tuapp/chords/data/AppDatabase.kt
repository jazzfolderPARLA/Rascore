package com.tuapp.chords.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

data class SetlistSongDetail(
    @Embedded val item: SetlistItemEntity,
    @Relation(parentColumn = "songId", entityColumn = "id")
    val song: SongEntity
)

@Dao
interface SongDao {
    @Query("SELECT * FROM songs ORDER BY customOrderIndex ASC, title COLLATE NOCASE ASC")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: SongEntity): Long

    @Update
    suspend fun updateSong(song: SongEntity)

    @Query("UPDATE songs SET customOrderIndex = :newIndex WHERE id = :songId")
    suspend fun updateSongOrder(songId: Long, newIndex: Int)

    @Query("SELECT COALESCE(MAX(customOrderIndex), -1) + 1 FROM songs")
    suspend fun getNextSongOrderIndex(): Int

    @Delete
    suspend fun deleteSong(song: SongEntity)
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM measure_annotations WHERE songId = :songId ORDER BY measureNumber ASC, slotIndex ASC")
    fun observeAnnotationsForSong(songId: Long): Flow<List<MeasureAnnotationEntity>>

    @Query("SELECT * FROM measure_annotations WHERE songId = :songId")
    suspend fun getAnnotationsForSongOnce(songId: Long): List<MeasureAnnotationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(annotation: MeasureAnnotationEntity)

    @Query("DELETE FROM measure_annotations WHERE songId = :songId")
    suspend fun deleteAllForSong(songId: Long)

    @Query("DELETE FROM measure_annotations WHERE songId = :songId AND measureNumber = :measure")
    suspend fun deleteAllInMeasure(songId: Long, measure: Int)

    @Query("DELETE FROM measure_annotations WHERE songId = :songId AND measureNumber = :measure AND slotIndex = :slot")
    suspend fun deleteSlot(songId: Long, measure: Int, slot: Int)

    @Query("DELETE FROM measure_annotations WHERE songId = :songId AND measureNumber = :measure AND slotIndex >= :maxSlots")
    suspend fun trimSlotsAbove(songId: Long, measure: Int, maxSlots: Int)

    @Transaction
    suspend fun upsertAnnotation(
        songId: Long, measureNumber: Int, slotIndex: Int,
        symbolType: MusicSymbolType, hasDot: Boolean, hasTie: Boolean
    ) {
        deleteSlot(songId, measureNumber, slotIndex)
        insert(MeasureAnnotationEntity(songId = songId, measureNumber = measureNumber, slotIndex = slotIndex, symbolType = symbolType, hasDot = hasDot, hasTieToNext = hasTie))
    }

    @Transaction
    suspend fun replaceMeasureAnnotations(songId: Long, measureNumber: Int, items: List<MeasureAnnotationEntity>) {
        deleteAllInMeasure(songId, measureNumber)
        items.forEach { insert(it.copy(id = 0, songId = songId, measureNumber = measureNumber)) }
    }

    @Transaction
    suspend fun replaceAllForSong(songId: Long, items: List<MeasureAnnotationEntity>) {
        deleteAllForSong(songId)
        items.forEach { insert(it.copy(id = 0, songId = songId)) }
    }
}

@Dao
interface MeasureGridDao {
    @Query("SELECT * FROM measure_grids WHERE songId = :songId")
    fun observeGridsForSong(songId: Long): Flow<List<MeasureGridEntity>>

    @Query("SELECT * FROM measure_grids WHERE songId = :songId")
    suspend fun getGridsForSongOnce(songId: Long): List<MeasureGridEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setMeasureGrid(grid: MeasureGridEntity)

    @Query("DELETE FROM measure_grids WHERE songId = :songId")
    suspend fun deleteAllForSong(songId: Long)

    @Transaction
    suspend fun replaceAllForSong(songId: Long, grids: List<MeasureGridEntity>) {
        deleteAllForSong(songId)
        grids.forEach { setMeasureGrid(it.copy(songId = songId)) }
    }
}

@Dao
interface SetlistDao {
    @Query("SELECT * FROM setlists ORDER BY customOrderIndex ASC, name COLLATE NOCASE ASC")
    fun observeAllSetlists(): Flow<List<SetlistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetlist(setlist: SetlistEntity): Long

    @Update
    suspend fun updateSetlist(setlist: SetlistEntity)

    @Query("UPDATE setlists SET customOrderIndex = :newIndex WHERE id = :setlistId")
    suspend fun updateSetlistOrder(setlistId: Long, newIndex: Int)

    @Query("SELECT COALESCE(MAX(customOrderIndex), -1) + 1 FROM setlists")
    suspend fun getNextSetlistOrderIndex(): Int

    @Delete
    suspend fun deleteSetlist(setlist: SetlistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetlistItem(item: SetlistItemEntity): Long

    @Transaction
    @Query("SELECT * FROM setlist_items WHERE setlistId = :setlistId ORDER BY customOrderIndex ASC")
    fun observeSetlistItems(setlistId: Long): Flow<List<SetlistSongDetail>>

    @Query("UPDATE setlist_items SET transposeSemitones = :semitones, targetFifths = :targetFifths WHERE id = :itemId")
    suspend fun updateItemTranspose(itemId: Long, semitones: Int, targetFifths: Int?)

    @Query("UPDATE setlist_items SET customOrderIndex = :newIndex WHERE id = :itemId")
    suspend fun updateItemOrder(itemId: Long, newIndex: Int)

    @Query("DELETE FROM setlist_items WHERE id = :itemId")
    suspend fun deleteSetlistItem(itemId: Long)

    @Query("SELECT COALESCE(MAX(customOrderIndex), -1) + 1 FROM setlist_items WHERE setlistId = :setlistId")
    suspend fun getNextOrderIndex(setlistId: Long): Int
}

@Database(
    entities = [SongEntity::class, MeasureAnnotationEntity::class, MeasureGridEntity::class, SetlistEntity::class, SetlistItemEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao
    abstract fun annotationDao(): AnnotationDao
    abstract fun measureGridDao(): MeasureGridDao
    abstract fun setlistDao(): SetlistDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `measure_grids` (
                        `songId` INTEGER NOT NULL,
                        `measureNumber` INTEGER NOT NULL,
                        `slotCount` INTEGER NOT NULL,
                        PRIMARY KEY(`songId`, `measureNumber`),
                        FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `songs` ADD COLUMN `customOrderIndex` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `setlists` ADD COLUMN `customOrderIndex` INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "chords_database.db")
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
