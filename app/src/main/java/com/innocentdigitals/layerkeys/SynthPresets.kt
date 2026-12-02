package com.innocentdigitals.layerkeys

/** Factory starting points for the built-in synth. */
object SynthPresets {
    val all: List<Pair<String, SynthParams>> = listOf(
        "Init Saw" to SynthParams(),
        "Warm Pad" to SynthParams(
            wave1 = 2, wave2 = 2, detune2 = 10f, mix2 = 0.8f, sub = 0.1f,
            cutoff = 1400f, resonance = 0.15f, envAmount = 0.15f, keyTrack = 0.4f,
            fA = 0.6f, fD = 1.0f, fS = 0.5f, fR = 1.0f,
            aA = 0.7f, aD = 1.0f, aS = 0.85f, aR = 1.4f,
            lfoRate = 4.5f, lfoPitch = 6f
        ),
        "Saw Lead" to SynthParams(
            wave1 = 2, wave2 = 3, detune2 = 6f, mix2 = 0.5f, sub = 0.15f,
            cutoff = 3500f, resonance = 0.3f, envAmount = 0.35f,
            fA = 0.005f, fD = 0.3f, fS = 0.4f, fR = 0.3f,
            aA = 0.005f, aD = 0.2f, aS = 0.85f, aR = 0.25f,
            lfoRate = 5.5f, lfoPitch = 12f
        ),
        "Sub Bass" to SynthParams(
            wave1 = 2, oct1 = -1, wave2 = 0, oct2 = -1, detune2 = 0f, mix2 = 0.4f, sub = 0.6f,
            cutoff = 500f, resonance = 0.2f, envAmount = 0.5f, keyTrack = 0.2f,
            fA = 0.003f, fD = 0.2f, fS = 0.1f, fR = 0.15f,
            aA = 0.003f, aD = 0.2f, aS = 0.9f, aR = 0.12f
        ),
        "Pluck" to SynthParams(
            wave1 = 2, wave2 = 3, detune2 = 5f, mix2 = 0.5f, sub = 0f,
            cutoff = 700f, resonance = 0.25f, envAmount = 0.7f, keyTrack = 0.5f,
            fA = 0.002f, fD = 0.25f, fS = 0f, fR = 0.2f,
            aA = 0.002f, aD = 0.5f, aS = 0f, aR = 0.25f
        ),
        "Soft Organ" to SynthParams(
            wave1 = 0, wave2 = 0, oct2 = 1, detune2 = 0f, mix2 = 0.7f, sub = 0.5f,
            cutoff = 8000f, resonance = 0f, envAmount = 0f, keyTrack = 0f,
            aA = 0.005f, aD = 0.1f, aS = 1f, aR = 0.08f, ampVel = 0.2f,
            lfoRate = 6f, lfoPitch = 0f, lfoAmp = 0.15f
        ),
        "Strings" to SynthParams(
            wave1 = 2, wave2 = 2, detune2 = 14f, mix2 = 0.9f, sub = 0f,
            cutoff = 2600f, resonance = 0.1f, envAmount = 0.1f, keyTrack = 0.5f,
            fA = 0.3f, fD = 0.8f, fS = 0.6f, fR = 0.6f,
            aA = 0.35f, aD = 0.5f, aS = 1f, aR = 0.6f,
            lfoRate = 5f, lfoPitch = 8f
        ),
        "Square Keys" to SynthParams(
            wave1 = 3, wave2 = 1, oct2 = 1, detune2 = 3f, mix2 = 0.4f, sub = 0.2f, pulseWidth = 0.45f,
            cutoff = 2000f, resonance = 0.2f, envAmount = 0.4f,
            fA = 0.003f, fD = 0.4f, fS = 0.3f, fR = 0.3f,
            aA = 0.004f, aD = 0.3f, aS = 0.6f, aR = 0.25f
        )
    )
}
