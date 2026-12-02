package com.innocentdigitals.layerkeys

object AudioEngine {
    init {
        System.loadLibrary("layerkeys")
    }

    private external fun nStart(deviceId: Int, perf: Int, sharing: Int, api: Int, sampleRate: Int, bursts: Int, adaptive: Boolean): Boolean
    private external fun nStop()
    private external fun nIsRunning(): Boolean
    private external fun nInfo(): String
    private external fun nLoadSoundFont(path: String): Int
    private external fun nIsCached(path: String): Boolean
    private external fun nPresetNames(path: String): Array<String>
    private external fun nSetPatch(
        paths: Array<String>, presets: IntArray, vols: FloatArray, pans: FloatArray, transp: IntArray,
        keyLo: IntArray, keyHi: IntArray, velLo: IntArray, velHi: IntArray,
        types: IntArray, extra: FloatArray, fx: FloatArray, maxVoices: Int, smooth: Boolean
    ): Boolean
    private external fun nClearCache()

    private external fun nPlayerLoad(samples: ShortArray, frames: Int, rate: Int): Int
    private external fun nPlayerRemove(id: Int)
    private external fun nPlayerClear()
    private external fun nPlayerSet(id: Int, vol: Float, mute: Boolean, loop: Boolean)
    private external fun nPlayerPlay(play: Boolean)
    private external fun nPlayerStop()
    private external fun nPlayerSeek(sec: Float)
    private external fun nPlayerPosition(): Float
    private external fun nPlayerPlaying(): Boolean
    private external fun nPlayerMaster(gain: Float)

    external fun noteOn(key: Int, vel: Int)
    external fun noteOff(key: Int)
    external fun pitchBend(value14: Int)
    external fun controlChange(cc: Int, value: Int)
    external fun allNotesOff()
    external fun setMasterGain(gain: Float)

    fun start(s: AppSettings): Boolean =
        nStart(s.outputDeviceId, s.perfMode, s.sharing, s.api, s.sampleRate, s.bursts, s.adaptive)

    fun stop() = nStop()
    fun isRunning(): Boolean = nIsRunning()
    fun info(): String = nInfo()
    fun loadSoundFont(path: String): Int = nLoadSoundFont(path)
    fun isCached(path: String): Boolean = nIsCached(path)
    fun presetNames(path: String): List<String> = nPresetNames(path).toList()
    fun clearCache() = nClearCache()

    /** smooth = true lets the previous patch ring out through its release instead of cutting off. */
    fun setPatch(patch: Patch?, pathOf: (String) -> String, exists: (String) -> Boolean, maxVoices: Int, smooth: Boolean) {
        val layers = patch?.layers?.filter { it.enabled && (it.type == 1 || exists(it.sf)) } ?: emptyList()
        val extra = FloatArray(layers.size * 40)
        for (i in layers.indices) {
            val l = layers[i]
            if (l.type == 1) l.synth.fill(extra, i * 40)
            extra[i * 40 + 29] = l.sendChorus
            extra[i * 40 + 30] = l.sendDelay
            extra[i * 40 + 31] = l.sendReverb
        }
        nSetPatch(
            Array(layers.size) { if (layers[it].type == 1) "" else pathOf(layers[it].sf) },
            IntArray(layers.size) { layers[it].preset },
            FloatArray(layers.size) { layers[it].volume },
            FloatArray(layers.size) { layers[it].pan },
            IntArray(layers.size) { layers[it].transpose },
            IntArray(layers.size) { layers[it].keyLow },
            IntArray(layers.size) { layers[it].keyHigh },
            IntArray(layers.size) { layers[it].velLow },
            IntArray(layers.size) { layers[it].velHigh },
            IntArray(layers.size) { layers[it].type },
            extra,
            (patch?.fx ?: FxParams()).toArray(),
            maxVoices,
            smooth
        )
    }

    // ---- stem / loop player ----
    fun playerLoad(samples: ShortArray, frames: Int, rate: Int): Int = nPlayerLoad(samples, frames, rate)
    fun playerRemove(id: Int) = nPlayerRemove(id)
    fun playerClear() = nPlayerClear()
    fun playerSet(id: Int, vol: Float, mute: Boolean, loop: Boolean) = nPlayerSet(id, vol, mute, loop)
    fun playerPlay(play: Boolean) = nPlayerPlay(play)
    fun playerStop() = nPlayerStop()
    fun playerSeek(sec: Float) = nPlayerSeek(sec)
    fun playerPosition(): Float = nPlayerPosition()
    fun playerPlaying(): Boolean = nPlayerPlaying()
    fun playerMaster(gain: Float) = nPlayerMaster(gain)
}
