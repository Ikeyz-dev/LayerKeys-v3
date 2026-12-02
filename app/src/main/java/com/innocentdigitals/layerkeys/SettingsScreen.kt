package com.innocentdigitals.layerkeys

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun SectionTitle(t: String) {
    Text(t, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@Composable
fun ChoiceRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, label ->
            if (i == selected) {
                Button(onClick = { onSelect(i) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(label, fontSize = 13.sp, maxLines = 1)
                }
            } else {
                OutlinedButton(onClick = { onSelect(i) }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(label, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
fun LabeledSwitch(label: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 15.sp)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun SettingsScreen(vm: MainViewModel) {
    val s = vm.settings
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        while (true) {
            vm.refreshInfo()
            delay(1000)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold)

        SectionTitle("Live audio status")
        Text(vm.streamInfo, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { vm.startEngine() }) { Text("Restart audio engine (resets buffer)") }

        SectionTitle("Latency & engine")
        Text("Audio API", fontSize = 14.sp)
        ChoiceRow(listOf("Auto", "AAudio", "OpenSL ES"), s.api) { vm.updateSettings(s.copy(api = it)) }
        Spacer(Modifier.height(8.dp))
        Text("Performance mode", fontSize = 14.sp)
        ChoiceRow(listOf("Low latency", "Standard", "Power save"), s.perfMode) { vm.updateSettings(s.copy(perfMode = it)) }
        Spacer(Modifier.height(8.dp))
        Text("Stream sharing", fontSize = 14.sp)
        ChoiceRow(listOf("Exclusive", "Shared"), s.sharing) { vm.updateSettings(s.copy(sharing = it)) }
        Spacer(Modifier.height(8.dp))
        Text("Sample rate", fontSize = 14.sp)
        val rates = listOf(0, 44100, 48000)
        ChoiceRow(listOf("Device native", "44.1 kHz", "48 kHz"), rates.indexOf(s.sampleRate).coerceAtLeast(0)) {
            vm.updateSettings(s.copy(sampleRate = rates[it]))
        }
        Spacer(Modifier.height(8.dp))
        Text("Buffer size: ${s.bursts} burst" + if (s.bursts == 1) " (lowest latency)" else "s", fontSize = 14.sp)
        Slider(
            value = s.bursts.toFloat(),
            onValueChange = { vm.updateSettings(s.copy(bursts = it.roundToInt().coerceIn(1, 8))) },
            valueRange = 1f..8f,
            steps = 6
        )
        LabeledSwitch("Adaptive buffer", "Automatically grows the buffer when crackling (underruns) is detected", s.adaptive) {
            vm.updateSettings(s.copy(adaptive = it))
        }
        Spacer(Modifier.height(8.dp))
        Text("Max voices per layer (lower = less CPU)", fontSize = 14.sp)
        val voices = listOf(16, 32, 64, 128)
        ChoiceRow(voices.map { it.toString() }, voices.indexOf(s.maxVoices).coerceAtLeast(0)) {
            vm.updateSettings(s.copy(maxVoices = voices[it]))
        }
        Spacer(Modifier.height(8.dp))
        Text("Master volume: ${(s.masterGain * 100).roundToInt()}%", fontSize = 14.sp)
        Slider(value = s.masterGain, onValueChange = { vm.updateSettings(s.copy(masterGain = it)) }, valueRange = 0f..1.5f)
        Text(
            "Tips: a wired headset or USB audio interface gives the lowest latency. Bluetooth adds 100+ ms. " +
                "If you hear crackle, raise the buffer by one burst or lower the voice count.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        SectionTitle("Audio output")
        for (d in vm.outputDevices) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = s.outputDeviceId == d.id, onClick = { vm.updateSettings(s.copy(outputDeviceId = d.id)) })
                Text(d.label, fontSize = 14.sp)
            }
        }

        SectionTitle("MIDI input")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (vm.midiConnected != null) "Connected: ${vm.midiConnected}" else "Not connected",
                modifier = Modifier.weight(1f), fontSize = 14.sp
            )
            TextButton(onClick = { vm.refreshMidi() }) { Text("Refresh") }
            TextButton(onClick = { vm.disconnectMidi() }) { Text("Disconnect") }
        }
        if (vm.midiDevices.isEmpty()) {
            Text(
                "No MIDI devices found. Plug the Keystation 49 in with a USB OTG cable (a powered hub helps), then tap Refresh.",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        for (d in vm.midiDevices) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = vm.midiConnected == d.name, onClick = { vm.connectMidi(d) })
                Text("${d.name} (${d.kind})", fontSize = 14.sp)
            }
        }
        LabeledSwitch("MIDI program change switches patch", "Program 0 = first patch, 1 = second, and so on", s.programChange) {
            vm.updateSettings(s.copy(programChange = it))
        }

        SectionTitle("Background play")
        LabeledSwitch(
            "Keep playing in the background",
            "Keyboard, MIDI and stems keep working when you switch apps or close the window. Shows a notification with a Quit button.",
            s.backgroundPlay
        ) { vm.updateSettings(s.copy(backgroundPlay = it)) }
        OutlinedButton(onClick = {
            try { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (e: Exception) { }
        }) { Text("Battery optimisation settings") }
        Text(
            "For rock-solid background play, set LayerKeys to Unrestricted / Don't optimise in battery settings.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = {
            vm.quitApp()
            (context as? Activity)?.finishAndRemoveTask()
            android.os.Process.killProcess(android.os.Process.myPid())
        }) { Text("Quit LayerKeys completely") }

        SectionTitle("Memory & display")
        LabeledSwitch("Preload SoundFonts on start", "Faster first switch per patch, but uses more RAM. Off is safer on big files.", s.preload) {
            vm.updateSettings(s.copy(preload = it))
        }
        LabeledSwitch("Keep screen on", "Useful on stage", s.keepAwake) { vm.updateSettings(s.copy(keepAwake = it)) }
        OutlinedButton(onClick = { vm.freeMemory() }) { Text("Free SoundFont memory") }
        Spacer(Modifier.height(24.dp))
    }
}
