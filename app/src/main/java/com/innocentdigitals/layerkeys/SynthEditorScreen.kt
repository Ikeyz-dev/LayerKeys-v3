package com.innocentdigitals.layerkeys

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

@Composable
fun ParamSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    fmt: (Float) -> String,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit
) {
    Text("$label: ${fmt(value)}", fontSize = 12.sp)
    Slider(
        value = value.coerceIn(range.start, range.endInclusive),
        onValueChange = onChange,
        onValueChangeFinished = onCommit,
        valueRange = range
    )
}

/** Slider with an exponential response (good for cutoff and envelope times). */
@Composable
fun LogSlider(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    fmt: (Float) -> String,
    onChange: (Float) -> Unit,
    onCommit: () -> Unit
) {
    val span = ln(max / min)
    val t = (ln(value.coerceIn(min, max) / min) / span).coerceIn(0f, 1f)
    Text("$label: ${fmt(value)}", fontSize = 12.sp)
    Slider(
        value = t,
        onValueChange = { onChange(min * exp(it * span)) },
        onValueChangeFinished = onCommit,
        valueRange = 0f..1f
    )
}

private fun secFmt(v: Float): String = if (v < 1f) "${(v * 1000).roundToInt()} ms" else "%.2f s".format(v)
private fun pct(v: Float): String = "${(v * 100).roundToInt()}%"

@Composable
private fun Section(title: String) {
    Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 14.dp, bottom = 2.dp))
}

private val WAVES = listOf("Sine", "Tri", "Saw", "Square")

/** Full-screen editor for the built-in synth layer. */
@Composable
fun SynthEditor(layer: Layer, onChange: (Layer) -> Unit, onCommit: () -> Unit, onClose: () -> Unit) {
    val sp = layer.synth
    fun upd(n: SynthParams) = onChange(layer.copy(synth = n))

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Synth: ${layer.presetName}", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = onClose) { Text("Done") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            item {
                Text("Start from a preset", fontSize = 12.sp)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((name, params) in SynthPresets.all) {
                        OutlinedButton(
                            onClick = { onChange(layer.copy(synth = params, presetName = name)); onCommit() },
                            contentPadding = PaddingValues(horizontal = 12.dp)
                        ) { Text(name, maxLines = 1) }
                    }
                }

                Section("Oscillator 1")
                ChoiceRow(WAVES, sp.wave1) { upd(sp.copy(wave1 = it)); onCommit() }
                Text("Octave", fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                ChoiceRow(listOf("-2", "-1", "0", "+1", "+2"), sp.oct1 + 2) { upd(sp.copy(oct1 = it - 2)); onCommit() }
                if (sp.wave1 == 3 || sp.wave2 == 3) {
                    ParamSlider("Pulse width", sp.pulseWidth, 0.1f..0.9f, ::pct, { upd(sp.copy(pulseWidth = it)) }, onCommit)
                }

                Section("Oscillator 2")
                ChoiceRow(WAVES, sp.wave2) { upd(sp.copy(wave2 = it)); onCommit() }
                Text("Octave", fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                ChoiceRow(listOf("-2", "-1", "0", "+1", "+2"), sp.oct2 + 2) { upd(sp.copy(oct2 = it - 2)); onCommit() }
                ParamSlider("Osc 2 level", sp.mix2, 0f..1f, ::pct, { upd(sp.copy(mix2 = it)) }, onCommit)
                ParamSlider("Osc 2 detune", sp.detune2, -50f..50f, { "${it.roundToInt()} cents" }, { upd(sp.copy(detune2 = it)) }, onCommit)
                ParamSlider("Sub oscillator", sp.sub, 0f..1f, ::pct, { upd(sp.copy(sub = it)) }, onCommit)
                ParamSlider("Noise", sp.noise, 0f..1f, ::pct, { upd(sp.copy(noise = it)) }, onCommit)

                Section("Filter")
                ChoiceRow(listOf("Low-pass", "High-pass", "Band-pass"), sp.filterType) { upd(sp.copy(filterType = it)); onCommit() }
                LogSlider("Cutoff", sp.cutoff, 20f, 20000f, { "${it.roundToInt()} Hz" }, { upd(sp.copy(cutoff = it)) }, onCommit)
                ParamSlider("Resonance", sp.resonance, 0f..1f, ::pct, { upd(sp.copy(resonance = it)) }, onCommit)
                ParamSlider("Envelope amount", sp.envAmount, -1f..1f, ::pct, { upd(sp.copy(envAmount = it)) }, onCommit)
                ParamSlider("Key tracking", sp.keyTrack, 0f..1f, ::pct, { upd(sp.copy(keyTrack = it)) }, onCommit)
                ParamSlider("Velocity to cutoff", sp.filterVel, 0f..1f, ::pct, { upd(sp.copy(filterVel = it)) }, onCommit)

                Section("Filter envelope")
                LogSlider("Attack", sp.fA, 0.001f, 8f, ::secFmt, { upd(sp.copy(fA = it)) }, onCommit)
                LogSlider("Decay", sp.fD, 0.001f, 8f, ::secFmt, { upd(sp.copy(fD = it)) }, onCommit)
                ParamSlider("Sustain", sp.fS, 0f..1f, ::pct, { upd(sp.copy(fS = it)) }, onCommit)
                LogSlider("Release", sp.fR, 0.001f, 8f, ::secFmt, { upd(sp.copy(fR = it)) }, onCommit)

                Section("Amp envelope")
                LogSlider("Attack", sp.aA, 0.001f, 8f, ::secFmt, { upd(sp.copy(aA = it)) }, onCommit)
                LogSlider("Decay", sp.aD, 0.001f, 8f, ::secFmt, { upd(sp.copy(aD = it)) }, onCommit)
                ParamSlider("Sustain", sp.aS, 0f..1f, ::pct, { upd(sp.copy(aS = it)) }, onCommit)
                LogSlider("Release", sp.aR, 0.001f, 8f, ::secFmt, { upd(sp.copy(aR = it)) }, onCommit)
                ParamSlider("Velocity to volume", sp.ampVel, 0f..1f, ::pct, { upd(sp.copy(ampVel = it)) }, onCommit)

                Section("LFO (mod wheel adds vibrato)")
                ChoiceRow(WAVES, sp.lfoWave) { upd(sp.copy(lfoWave = it)); onCommit() }
                ParamSlider("Rate", sp.lfoRate, 0.1f..20f, { "%.1f Hz".format(it) }, { upd(sp.copy(lfoRate = it)) }, onCommit)
                ParamSlider("Pitch depth", sp.lfoPitch, 0f..100f, { "${it.roundToInt()} cents" }, { upd(sp.copy(lfoPitch = it)) }, onCommit)
                ParamSlider("Filter depth", sp.lfoFilter, 0f..3f, { "%.1f oct".format(it) }, { upd(sp.copy(lfoFilter = it)) }, onCommit)
                ParamSlider("Tremolo depth", sp.lfoAmp, 0f..1f, ::pct, { upd(sp.copy(lfoAmp = it)) }, onCommit)

                Text(
                    "Effects (chorus, delay, reverb) are set with the send sliders on the layer card.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        }
        TestKeyboard()
    }
}

/** Patch-level effect settings. Each layer decides how much it sends into these. */
@Composable
fun PatchFxCard(fx: FxParams, onChange: (FxParams) -> Unit, onCommit: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Patch effects", fontWeight = FontWeight.Bold)
                Text("Chorus, delay and reverb shared by all layers. Set each layer's send level on its card.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = { open = !open }) { Text(if (open) "Hide" else "Edit") }
        }
        if (open) {
            ParamSlider("Chorus rate", fx.chorusRate, 0.1f..4f, { "%.1f Hz".format(it) }, { onChange(fx.copy(chorusRate = it)) }, onCommit)
            ParamSlider("Chorus depth", fx.chorusDepth, 0f..8f, { "%.1f ms".format(it) }, { onChange(fx.copy(chorusDepth = it)) }, onCommit)
            ParamSlider("Delay time", fx.delayTime, 60f..1000f, { "${it.roundToInt()} ms" }, { onChange(fx.copy(delayTime = it)) }, onCommit)
            ParamSlider("Delay feedback", fx.delayFeedback, 0f..0.9f, ::pct, { onChange(fx.copy(delayFeedback = it)) }, onCommit)
            ParamSlider("Delay darkness", fx.delayDamp, 0f..1f, ::pct, { onChange(fx.copy(delayDamp = it)) }, onCommit)
            ParamSlider("Reverb size", fx.reverbSize, 0f..1f, ::pct, { onChange(fx.copy(reverbSize = it)) }, onCommit)
            ParamSlider("Reverb darkness", fx.reverbDamp, 0f..1f, ::pct, { onChange(fx.copy(reverbDamp = it)) }, onCommit)
            ParamSlider("Effects return level", fx.returnLevel, 0f..1.5f, ::pct, { onChange(fx.copy(returnLevel = it)) }, onCommit)
        }
    }
}
