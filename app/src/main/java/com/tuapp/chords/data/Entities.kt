package com.tuapp.chords.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "songs")
data class SongEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val composer: String = "",
    val originalFifths: Int = 0,
    val isMinor: Boolean = false,
    val localXmlPath: String,
    val customOrderIndex: Int = 0
)

@Entity(
    tableName = "measure_annotations",
    indices = [Index("songId")],
    foreignKeys = [ForeignKey(
        entity = SongEntity::class,
        parentColumns = ["id"],
        childColumns = ["songId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class MeasureAnnotationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val measureNumber: Int,
    val slotIndex: Int,
    val symbolType: MusicSymbolType,
    val hasDot: Boolean = false,
    val hasTieToNext: Boolean = false
)

@Entity(
    tableName = "measure_grids",
    primaryKeys = ["songId", "measureNumber"],
    foreignKeys = [ForeignKey(
        entity = SongEntity::class,
        parentColumns = ["id"],
        childColumns = ["songId"],
        onDelete = ForeignKey.CASCADE
    )]
)
data class MeasureGridEntity(
    val songId: Long,
    val measureNumber: Int,
    val slotCount: Int
)

enum class MusicSymbolType(val smuflChar: String, val label: String) {
    WHOLE_NOTE("\uE1D2", "Redonda"),
    HALF_NOTE("\uE1D3", "Blanca"),
    QUARTER_NOTE("\uE1D5", "Negra"),
    EIGHTH_NOTE("\uE1D7", "Corchea"),
    TWO_EIGHTH_NOTES("", "2 Corch."),
    SIXTEENTH_NOTE("\uE1D9", "Semicorch."),
    TWO_SIXTEENTH_NOTES("", "2 Semi."),
    WHOLE_REST("\uE4F4", "Sil. Red."),
    HALF_REST("\uE4F5", "Sil. Blan."),
    QUARTER_REST("\uE4E5", "Sil. Negra"),
    EIGHTH_REST("\uE4E6", "Sil. Corch."),
    SIXTEENTH_REST("\uE4E7", "Sil. Semi"),
    REST_AND_EIGHTH("", "Sil.+Corch."),
    REST_AND_SIXTEENTH("", "Sil.+Semi."),
    EIGHTH_TRIPLET("", "Tresillo")
}

@Entity(tableName = "setlists")
data class SetlistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortMode: SetlistSortMode = SetlistSortMode.CUSTOM,
    val customOrderIndex: Int = 0
)

enum class SetlistSortMode { ALPHABETICAL, ALPHABETICAL_DESC, CUSTOM }

@Entity(
    tableName = "setlist_items",
    indices = [Index("setlistId"), Index("songId")],
    foreignKeys = [
        ForeignKey(entity = SetlistEntity::class, parentColumns = ["id"], childColumns = ["setlistId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = SongEntity::class, parentColumns = ["id"], childColumns = ["songId"], onDelete = ForeignKey.CASCADE)
    ]
)
data class SetlistItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val setlistId: Long,
    val songId: Long,
    val customOrderIndex: Int,
    val transposeSemitones: Int = 0,
    val targetFifths: Int? = null
)
