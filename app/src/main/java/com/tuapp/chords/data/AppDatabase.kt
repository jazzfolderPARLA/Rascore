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
    @Query("SELECT * FROM songs ORDER BY title COLLATE NOCASE ASC")
    fun observeAllSongs(): Flow<List<SongEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSong(song: SongEntity): Long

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

    @Query("DELETE FROM measure_annotations WHERE songId = :songId AND measureNumber = :measure AND slotIndex = :slot")
    suspend fun deleteSlot(songId: Long, measure: Int, slot: Int)

    @Query("DELETE FROM measure_annotations WHERE songId = :songId AND measureNumber = :measure AND slotIndex >= :maxSlots")
    suspend fun trimSlotsAbove(songId: Long, measure: Int, maxSlots: Int)

    @Transaction
    suspend fun upsertAnnotation(
        songId: Long,
        measureNumber: Int,
        slotIndex: Int,
        symbolType: MusicSymbolType,
        hasDot: Boolean,
        hasTie: Boolean
    ) {
        deleteSlot(songId, measureNumber, slotIndex)
        insert(
            MeasureAnnotationEntity(
                songId = songId,
                measureNumber = measureNumber,
                slotIndex = slotIndex,
                symbolType = symbolType,
                hasDot = hasDot,
                hasTieToNext = hasTie
            )
        )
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
}

@Dao
interface SetlistDao {
    @Query("SELECT * FROM setlists ORDER BY name COLLATE NOCASE ASC")
    fun observeAllSetlists(): Flow<List<SetlistEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSetlist(setlist: SetlistEntity): Long

    @Update
    suspend fun updateSetlist(setlist: SetlistEntity)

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
    entities = [
        SongEntity::class,
        MeasureAnnotationEntity::class,
        MeasureGridEntity::class,
        SetlistEntity::class,
        SetlistItemEntity::class
    ],
    version = 2,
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

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "chords_database.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
