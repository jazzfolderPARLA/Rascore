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
