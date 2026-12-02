package com.innocentdigitals.layerkeys

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Stem / loop player: all tracks share one transport so they stay perfectly in sync with each other. */
@Composable
fun PlayerScreen(vm: MainViewModel) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.importAudio(uris)
    }
    LaunchedEffect(Unit) {
        while (true) {
            vm.pollPlayer()
            delay(200)
        }
    }
    val duration = PlayerSession.duration

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Player", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
            Text(
                "Play stems or loops along with your keyboard. All tracks start together and share one clock.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (vm.playerBusy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
        }

        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Button(onClick = { vm.playerToggle() }, enabled = PlayerSession.tracks.isNotEmpty()) {
                    Text(if (PlayerSession.playing) "Pause" else "Play")
                }
                OutlinedButton(onClick = { vm.playerStopAll() }, modifier = Modifier.padding(start = 8.dp)) { Text("Stop") }
                Text(
                    "  ${fmtTime(PlayerSession.position)} / ${fmtTime(duration)}",
                    modifier = Modifier.weight(1f), fontSize = 14.sp
                )
            }
            Slider(
                value = PlayerSession.position.coerceIn(0f, if (duration > 0f) duration else 1f),
                onValueChange = { vm.playerSeek(it) },
                valueRange = 0f..(if (duration > 0f) duration else 1f),
                enabled = duration > 0f
            )
            Text("Player volume ${(PlayerSession.master * 100).roundToInt()}%", fontSize = 12.sp)
            Slider(value = PlayerSession.master, onValueChange = { vm.setPlayerMaster(it) }, valueRange = 0f..1.5f)
        }

        item { Text("Tracks in player (${PlayerSession.tracks.size})", fontWeight = FontWeight.Bold) }
        if (PlayerSession.tracks.isEmpty()) {
            item { Text("Nothing loaded. Import audio below, then tap Add to player.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        items(PlayerSession.tracks, key = { it.id }) { t ->
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t.file, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(fmtTime(t.durationSec), fontSize = 12.sp)
                    TextButton(onClick = { vm.removeTrack(t.id) }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("Remove") }
                }
                Slider(value = t.volume, onValueChange = { vm.updateTrack(t.copy(volume = it)) }, valueRange = 0f..1.5f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (t.muted) {
                        Button(onClick = { vm.updateTrack(t.copy(muted = false)) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Muted") }
                    } else {
                        OutlinedButton(onClick = { vm.updateTrack(t.copy(muted = true)) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Mute") }
                    }
                    Text("  Loop", modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = t.loop, onCheckedChange = { vm.updateTrack(t.copy(loop = it)) })
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Audio library (${vm.audioFiles.size})", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("audio/*", "application/ogg")) }) { Text("Import audio") }
            }
            Text(
                "WAV, MP3, M4A, OGG and FLAC work. Files are decoded into RAM (about 10 MB per minute per track), so keep stems under a few minutes.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(vm.audioFiles, key = { "af_" + it }) { f ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("$f (${vm.audioLibrary.sizeMb(f)} MB)", modifier = Modifier.weight(1f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { vm.addTrack(f) }) { Text("Add to player") }
                TextButton(onClick = { vm.deleteAudio(f) }) { Text("Delete") }
            }
        }
        item { Text("", modifier = Modifier.padding(16.dp)) }
    }
}
