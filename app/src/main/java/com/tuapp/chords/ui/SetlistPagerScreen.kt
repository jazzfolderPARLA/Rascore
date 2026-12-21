package com.tuapp.chords.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.ParsedSong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun SetlistPagerScreen(
    songsInSetlist: List<SetlistSongDetail>,
    initialSongIndex: Int,
    database: AppDatabase,
    settings: AppSettings,
    onBack: () -> Unit,
    onExportSongPdf: (SongEntity, Int, Int) -> Unit = { _, _, _ -> },
    onExportSongXml: (SongEntity, Int, Int) -> Unit = { _, _, _ -> }
) {
    val pagerState = rememberPagerState(
        initialPage = initialSongIndex.coerceIn(0, (songsInSetlist.size - 1).coerceAtLeast(0)),
        pageCount = { songsInSetlist.size }
    )
    val scope = rememberCoroutineScope()

    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
        val entry = songsInSetlist[page]
        val songEntity = entry.song
        val setlistItem = entry.item
        var reloadTick by remember(songEntity.id) { mutableIntStateOf(0) }

        val parsedSong by produceState<ParsedSong?>(initialValue = null, key1 = songEntity.id, key2 = reloadTick) {
            value = withContext(Dispatchers.IO) {
                val file = File(songEntity.localXmlPath)
                if (file.exists()) MusicXmlParser.parseFromBytes(file.readBytes(), file.name).first else null
            }
        }
        val annotations by database.annotationDao().observeAnnotationsForSong(songEntity.id).collectAsState(initial = emptyList())
        val measureGrids by database.measureGridDao().observeGridsForSong(songEntity.id).collectAsState(initial = emptyList())

        val currentParsed = parsedSong
        if (currentParsed == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            ChordSheetScreen(
                song = currentParsed,
                annotations = annotations,
                measureGrids = measureGrids,
                settings = settings,
                initialTransposeSemitones = setlistItem.transposeSemitones,
                initialTargetFifths = setlistItem.targetFifths,
                setlistPositionLabel = null,
                onBack = onBack,
                onSaveTranspose = { semitones, fifths ->
                    scope.launch(Dispatchers.IO) { database.setlistDao().updateItemTranspose(setlistItem.id, semitones, fifths) }
                },
                onSaveAnnotation = { measureNum, slotIdx, symbol, hasDot, hasTie ->
                    scope.launch(Dispatchers.IO) { database.annotationDao().upsertAnnotation(songEntity.id, measureNum, slotIdx, symbol, hasDot, hasTie) }
                },
                onDeleteAnnotation = { measureNum, slotIdx ->
                    scope.launch(Dispatchers.IO) { database.annotationDao().deleteSlot(songEntity.id, measureNum, slotIdx) }
                },
                onSaveMeasureAnnotations = { measureNum, slotCount, items ->
                    scope.launch(Dispatchers.IO) {
                        database.measureGridDao().setMeasureGrid(MeasureGridEntity(songEntity.id, measureNum, slotCount))
                        database.annotationDao().replaceMeasureAnnotations(songEntity.id, measureNum, items)
                    }
                },
                onChangeMeasureSlots = { measureNum, slotCount ->
                    scope.launch(Dispatchers.IO) {
                        database.measureGridDao().setMeasureGrid(MeasureGridEntity(songEntity.id, measureNum, slotCount))
                        database.annotationDao().trimSlotsAbove(songEntity.id, measureNum, slotCount)
                    }
                },
                onSaveMetadata = { title, composer, style, bpm, beatUnit, beatDot ->
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            MusicXmlExporter.updateSongMetadataInXml(songEntity.localXmlPath, title, composer, style, bpm, beatUnit, beatDot)
                            database.songDao().updateSong(songEntity.copy(title = title, composer = composer))
                        }
                        reloadTick++
                    }
                },
                onExportPdf = { shift, fifths -> onExportSongPdf(songEntity, shift, fifths) },
                onExportXml = { shift, fifths -> onExportSongXml(songEntity, shift, fifths) }
            )
        }
    }
}
