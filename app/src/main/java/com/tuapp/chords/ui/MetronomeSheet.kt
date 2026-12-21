package com.tuapp.chords.ui

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

@Composable
fun MetronomeIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width; val h = size.height
        val stroke = 1.8.dp.toPx()
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.5f, h * 0.12f)
            lineTo(w * 0.84f, h * 0.88f)
            lineTo(w * 0.16f, h * 0.88f)
            close()
        }
        drawPath(path, color = color, style = Stroke(width = stroke))
        drawLine(color, Offset(w * 0.5f, h * 0.78f), Offset(w * 0.74f, h * 0.28f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawCircle(color, radius = 2.dp.toPx(), center = Offset(w * 0.68f, h * 0.40f))
    }
}

@Composable
fun MetronomeAudioEffect(
    isPlaying: Boolean,
    bpmState: State<Int>,
    beatsState: State<Int>,
    onBeatTick: (Int) -> Unit
) {
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            onBeatTick(0)
            return@LaunchedEffect
        }
        withContext(Dispatchers.Default) {
            val sr = 44100
            val accentClick = buildClickPcm(sr, 1320.0, 0.90)
            val normalClick = buildClickPcm(sr, 880.0, 0.65)
            val chunkSamples = 882 // 20 ms
            val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                .coerceAtLeast(chunkSamples * 4)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sr)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            try {
                track.play()
                var samplesUntilNext = 0
                var beatIndex = 0
                var activeClick: ShortArray? = null
                var clickPos = 0

                while (isActive) {
                    val buf = ShortArray(chunkSamples)
                    var posInChunk = 0
                    while (posInChunk < chunkSamples) {
                        if (activeClick != null && clickPos < activeClick!!.size) {
                            val copyLen = minOf(chunkSamples - posInChunk, activeClick!!.size - clickPos)
                            for (k in 0 until copyLen) {
                                buf[posInChunk + k] = activeClick!![clickPos + k]
                            }
                            posInChunk += copyLen
                            clickPos += copyLen
                            if (clickPos >= activeClick!!.size) activeClick = null
                        } else if (samplesUntilNext <= 0) {
                            val beats = beatsState.value.coerceIn(1, 7)
                            val bpm = bpmState.value.coerceIn(30, 280)
                            val beatNum = (beatIndex % beats) + 1
                            withContext(Dispatchers.Main) { onBeatTick(beatNum) }
                            activeClick = if (beatNum == 1) accentClick else normalClick
                            clickPos = 0
                            beatIndex++
                            samplesUntilNext = (sr * 60.0 / bpm).toInt().coerceAtLeast(chunkSamples)
                        } else {
                            val silenceLen = minOf(chunkSamples - posInChunk, samplesUntilNext)
                            posInChunk += silenceLen
                            samplesUntilNext -= silenceLen
                        }
                    }
                    track.write(buf, 0, buf.size)
                }
            } finally {
                runCatching { track.pause(); track.flush(); track.release() }
            }
        }
    }
}

private fun buildClickPcm(sampleRate: Int, freqHz: Double, amp: Double): ShortArray {
    val len = (sampleRate * 0.018).toInt()
    return ShortArray(len) { i ->
        val t = i.toDouble() / sampleRate
        val env = exp(-t * 220.0)
        (sin(2.0 * PI * freqHz * t) * env * amp * Short.MAX_VALUE).toInt().toShort()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetronomeSheet(
    isPlaying: Boolean,
    bpm: Int,
    beatsPerCycle: Int,
    currentBeat: Int,
    onTogglePlay: () -> Unit,
    onChangeBpm: (Int) -> Unit,
    onChangeBeats: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val orange = Color(0xFFE66000)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Metrónomo", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                for (b in 1..beatsPerCycle.coerceIn(1, 7)) {
                    val active = isPlaying && currentBeat == b
                    Box(
                        modifier = Modifier
                            .size(if (b == 1) 24.dp else 18.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    active && b == 1 -> orange
                                    active -> orange.copy(alpha = 0.78f)
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                            )
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalIconButton(onClick = { onChangeBpm((bpm - 5).coerceIn(30, 280)) }) {
                    Text("-5", fontWeight = FontWeight.Bold)
                }
                FilledTonalIconButton(onClick = { onChangeBpm((bpm - 1).coerceIn(30, 280)) }) {
                    Icon(Icons.Default.Remove, contentDescription = "-1")
                }
                Text("$bpm BPM", fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp))
                FilledTonalIconButton(onClick = { onChangeBpm((bpm + 1).coerceIn(30, 280)) }) {
                    Icon(Icons.Default.Add, contentDescription = "+1")
                }
                FilledTonalIconButton(onClick = { onChangeBpm((bpm + 5).coerceIn(30, 280)) }) {
                    Text("+5", fontWeight = FontWeight.Bold)
                }
            }

            Slider(
                value = bpm.toFloat(),
                onValueChange = { onChangeBpm(it.toInt().coerceIn(30, 280)) },
                valueRange = 30f..280f,
                colors = SliderDefaults.colors(thumbColor = orange, activeTrackColor = orange)
            )

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Beat (tiempos por compás)", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..7).forEach { b ->
                        val selected = beatsPerCycle == b
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) orange else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { onChangeBeats(b) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "$b",
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onTogglePlay,
                colors = ButtonDefaults.buttonColors(containerColor = orange, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().height(50.dp)
            ) {
                Icon(if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (isPlaying) "Stop" else "Play", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
