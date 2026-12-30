package com.tuapp.chords.ui

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.tuapp.chords.data.*
import com.tuapp.chords.parser.MusicXmlParser
import com.tuapp.chords.parser.MusicXmlWriter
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
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(settings.pedalEnabled) {
        if (settings.pedalEnabled) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (!settings.pedalEnabled) return@onKeyEvent false
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (event.nativeKeyEvent.repeatCount > 0) return@onKeyEvent false

                val keyCode = event.nativeKeyEvent.keyCode
                val isPrev = if (settings.pedalPrevKeyCode != 0) {
                    keyCode == settings.pedalPrevKeyCode
                } else {
                    keyCode == AndroidKeyEvent.KEYCODE_PAGE_UP ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP ||
                        keyCode == AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS
                }
                val isNext = if (settings.pedalNextKeyCode != 0) {
                    keyCode == settings.pedalNextKeyCode
                } else {
                    keyCode == AndroidKeyEvent.KEYCODE_PAGE_DOWN ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_RIGHT ||
                        keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN ||
                        keyCode == AndroidKeyEvent.KEYCODE_MEDIA_NEXT
                }

                when {
                    isPrev && pagerState.currentPage > 0 -> {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        true
                    }
                    isNext && pagerState.currentPage < songsInSetlist.lastIndex -> {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        true
                    }
                    isPrev || isNext -> true
                    else -> false
                }
            }
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
            val entry = songsInSetlist[page]
            val songEntity = entry.song
            val setlistItem = entry.item

            val parsedSong by produceState<ParsedSong?>(initialValue = null, key1 = songEntity.id) {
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
                    song = currentParsed, annotations = annotations, measureGrids = measureGrids, settings = settings,
                    initialTransposeSemitones = setlistItem.transposeSemitones, initialTargetFifths = setlistItem.targetFifths,
                    setlistPositionLabel = null, onBack = onBack,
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
                    onSaveFullSong = { updatedSong ->
                        scope.launch(Dispatchers.IO) {
                            MusicXmlWriter.writeSongToFile(updatedSong, songEntity.localXmlPath)
                            database.songDao().updateSong(songEntity.copy(title = updatedSong.title, composer = updatedSong.composer, originalFifths = updatedSong.originalFifths, isMinor = updatedSong.isMinor))
                        }
                    },
                    onSaveFullSongWithExtras = { updatedSong, updatedAnns, updatedGrids ->
                        scope.launch(Dispatchers.IO) {
                            MusicXmlWriter.writeSongToFile(updatedSong, songEntity.localXmlPath)
                            database.songDao().updateSong(songEntity.copy(title = updatedSong.title, composer = updatedSong.composer, originalFifths = updatedSong.originalFifths, isMinor = updatedSong.isMinor))
                            database.annotationDao().replaceAllForSong(songEntity.id, updatedAnns)
                            database.measureGridDao().replaceAllForSong(songEntity.id, updatedGrids)
                        }
                    },
                    onExportPdf = { shift, fifths -> onExportSongPdf(songEntity, shift, fifths) },
                    onExportXml = { shift, fifths -> onExportSongXml(songEntity, shift, fifths) }
                )
            }
        }
    }
}
