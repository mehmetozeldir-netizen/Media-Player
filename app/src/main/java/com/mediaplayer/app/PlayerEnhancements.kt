package com.mediaplayer.app

import android.media.audiofx.Equalizer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun MediaPlayerEqualizerDialog(audioSessionId: Int, onDismiss: () -> Unit) {
    val equalizer = remember(audioSessionId) {
        runCatching { if (audioSessionId > 0) Equalizer(0, audioSessionId) else null }.getOrNull()
    }
    val levels = remember(equalizer) {
        mutableStateListOf<Float>().apply {
            repeat((equalizer?.numberOfBands?.toInt() ?: 0).coerceAtMost(5)) { index ->
                val value = runCatching { equalizer?.getBandLevel(index.toShort())?.toFloat() }.getOrNull() ?: 0f
                add(value)
            }
        }
    }
    DisposableEffect(equalizer) {
        onDispose { runCatching { equalizer?.release() } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("5 Bantlı Ekolayzır") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (equalizer == null) {
                    Text("Ekolayzır bu oynatma oturumu için kullanılamıyor.")
                } else {
                    val range = equalizer.bandLevelRange
                    val labels = listOf("Bas", "Alt-orta", "Orta", "Üst-orta", "Tiz").take(levels.size)
                    labels.forEachIndexed { index, label ->
                        Text("${label}: ${levels[index].toInt()} mB")
                        Slider(
                            value = levels[index],
                            onValueChange = { value ->
                                levels[index] = value
                                runCatching {
                                    equalizer.setBandLevel(index.toShort(), value.toInt().toShort())
                                }
                            },
                            valueRange = range[0].toFloat()..range[1].toFloat()
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tamam") } }
    )
}

@Composable
fun MediaPlayerSleepTimerDialog(onDismiss: () -> Unit, onStart: (Long) -> Unit) {
    val choices = listOf(5, 10, 15, 30, 45, 60)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Uyku zamanlayıcısı") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.chunked(3).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { minutes ->
                            Button(modifier = Modifier.weight(1f), onClick = { onStart(minutes * 60_000L) }) {
                                Text("${minutes} dk")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}

@Composable
fun MediaPlayerSleepTimer(durationMillis: Long, onFinished: () -> Unit) {
    LaunchedEffect(durationMillis) {
        if (durationMillis > 0L) {
            delay(durationMillis)
            onFinished()
        }
    }
}

@Composable
fun MediaPlayerSpeedDialog(onDismiss: () -> Unit, onSelect: (Float) -> Unit) {
    val speeds = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Oynatma hızı") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                speeds.chunked(3).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { speed ->
                            Button(modifier = Modifier.weight(1f), onClick = { onSelect(speed) }) {
                                Text(speed.toString() + "x")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Kapat") } }
    )
}
