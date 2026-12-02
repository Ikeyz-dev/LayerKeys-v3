package com.innocentdigitals.layerkeys

import android.content.Context

data class AppSettings(
    val perfMode: Int = 0,        // 0 low latency, 1 none, 2 power saving
    val sharing: Int = 0,         // 0 exclusive, 1 shared
    val api: Int = 0,             // 0 auto, 1 AAudio, 2 OpenSL ES
    val sampleRate: Int = 0,      // 0 = device native
    val bursts: Int = 2,          // buffer size in bursts (1 = lowest latency)
    val adaptive: Boolean = true, // auto-grow buffer on underruns
    val maxVoices: Int = 32,      // per layer
    val masterGain: Float = 0.8f,
    val keepAwake: Boolean = true,
    val preload: Boolean = false,
    val programChange: Boolean = true,
    val outputDeviceId: Int = 0,
    val midiDevice: String = "",
    val backgroundPlay: Boolean = true
)

class SettingsStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            perfMode = sp.getInt("perfMode", d.perfMode),
            sharing = sp.getInt("sharing", d.sharing),
            api = sp.getInt("api", d.api),
            sampleRate = sp.getInt("sampleRate", d.sampleRate),
            bursts = sp.getInt("bursts", d.bursts),
            adaptive = sp.getBoolean("adaptive", d.adaptive),
            maxVoices = sp.getInt("maxVoices", d.maxVoices),
            masterGain = sp.getFloat("masterGain", d.masterGain),
            keepAwake = sp.getBoolean("keepAwake", d.keepAwake),
            preload = sp.getBoolean("preload", d.preload),
            programChange = sp.getBoolean("programChange", d.programChange),
            outputDeviceId = sp.getInt("outputDeviceId", d.outputDeviceId),
            midiDevice = sp.getString("midiDevice", d.midiDevice) ?: "",
            backgroundPlay = sp.getBoolean("backgroundPlay", d.backgroundPlay)
        )
    }

    fun save(s: AppSettings) {
        sp.edit()
            .putInt("perfMode", s.perfMode)
            .putInt("sharing", s.sharing)
            .putInt("api", s.api)
            .putInt("sampleRate", s.sampleRate)
            .putInt("bursts", s.bursts)
            .putBoolean("adaptive", s.adaptive)
            .putInt("maxVoices", s.maxVoices)
            .putFloat("masterGain", s.masterGain)
            .putBoolean("keepAwake", s.keepAwake)
            .putBoolean("preload", s.preload)
            .putBoolean("programChange", s.programChange)
            .putInt("outputDeviceId", s.outputDeviceId)
            .putString("midiDevice", s.midiDevice)
            .putBoolean("backgroundPlay", s.backgroundPlay)
            .apply()
    }

    var lastSetListId: String?
        get() = sp.getString("lastSetListId", null)
        set(v) { sp.edit().putString("lastSetListId", v).apply() }

    var lastPatchId: String?
        get() = sp.getString("lastPatchId", null)
        set(v) { sp.edit().putString("lastPatchId", v).apply() }
}
