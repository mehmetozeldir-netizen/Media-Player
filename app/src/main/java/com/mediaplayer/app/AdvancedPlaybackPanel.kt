package com.mediaplayer.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import android.media.audiofx.Equalizer
import kotlinx.coroutines.delay

/**
 * Optional playback tools kept separate from the existing media-library and
 * permission implementation. The equalizer is best-effort because some
 * devices/codecs do not expose an audio session that supports audio effects.
 */
@Composable
internal fun AdvancedPlaybackPanel(player: ExoPlayer) {
    var playbackSpeed by remember { mutableStateOf(1f) }
    var sleepMinutes by remember { mutableIntStateOf(0) }
    var sleepGeneration by remember { mutableIntStateOf(0) }
    var equalizerAvailable by remember { mutableStateOf(false) }
    var bandValues by remember { mutableStateOf(List(5) { 0f }) }

    val equalizer = remember(player) {
        runCatching {
            Equalizer(0, player.audioSessionId).apply { enabled = true }
        }.getOrNull()
    }

    DisposableEffect(equalizer) {
        equalizerAvailable = equalizer != null
        onDispose { runCatching { equalizer?.release() } }
    }

    LaunchedEffect(sleepMinutes, sleepGeneration) {
        if (sleepMinutes > 0) {
            delay(sleepMinutes * 60_000L)
            player.pause()
            sleepMinutes = 0
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Oynatma hızı", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { speed ->
                FilterChip(
                    selected = playbackSpeed == speed,
                    onClick = {
                        playbackSpeed = speed
                        player.setPlaybackSpeed(speed)
                    },
                    label = { Text("${speed}x") }
                )
            }
        }

        Text("Uyku zamanlayıcısı", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(15, 30, 45, 60).forEach { minutes ->
                FilterChip(
                    selected = sleepMinutes == minutes,
                    onClick = {
                        sleepMinutes = minutes
                        sleepGeneration++
                    },
                    label = { Text("$minutes dk") }
                )
            }
            FilterChip(
                selected = sleepMinutes == 0,
                onClick = {
                    sleepMinutes = 0
                    sleepGeneration++
                },
                label = { Text("Kapalı") }
            )
        }
        if (sleepMinutes > 0) {
            Text("Zamanlayıcı etkin: $sleepMinutes dakika sonra duraklatılacak.")
        }

        Text("5 bantlı ekolayzır", style = MaterialTheme.typography.titleSmall)
        if (equalizerAvailable && equalizer != null) {
            val bandCount = runCatching { equalizer.numberOfBands.toInt() }.getOrDefault(0)
            if (bandCount >= 5) {
                (0 until 5).forEach { index ->
                    val band = index.toShort()
                    val range = equalizer.bandLevelRange
                    val minLevel = range[0].toInt()
                    val maxLevel = range[1].toInt()
                    val centerHz = runCatching { equalizer.getCenterFreq(band) / 1000 }.getOrDefault(0)
                    Column {
                        Text("$centerHz Hz")
                        Slider(
                            value = bandValues[index],
                            onValueChange = { value ->
                                bandValues = bandValues.toMutableList().also { it[index] = value }
                                val level = (minLevel + ((value + 1f) / 2f) * (maxLevel - minLevel))
                                    .toInt().coerceIn(minLevel, maxLevel)
                                runCatching { equalizer.setBandLevel(band, level.toShort()) }
                            },
                            valueRange = -1f..1f
                        )
                    }
                }
                Button(
                    onClick = {
                        bandValues = List(5) { 0f }
                        (0 until 5).forEach { index ->
                            runCatching { equalizer.setBandLevel(index.toShort(), 0.toShort()) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Ekolayzırı sıfırla") }
            } else {
                Text("Bu cihaz beş bantlı ekolayzırı desteklemiyor.")
            }
        } else {
            Text("Ekolayzır bu cihazda kullanılamıyor; oynatma etkilenmedi.")
        }
    }
}
