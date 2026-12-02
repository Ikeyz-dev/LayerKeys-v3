package com.innocentdigitals.layerkeys

import android.app.Application
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.Executors

enum class Screen { PERFORM, PATCHES, PLAYER, SETTINGS }

data class OutputDevice(val id: Int, val label: String)

class MainViewModel(app: Application) : AndroidViewModel(app), MidiHandler.Listener {

    private val ctx: Context = app.applicationContext
    private val settingsStore = SettingsStore(ctx)
    private val patchStore = PatchStore(ctx)
    private val setListStore = SetListStore(ctx)
    private val playerStore = PlayerStore(ctx)
    val sfManager = SoundFontManager(ctx)
    val audioLibrary = AudioLibrary(ctx)
    private val engineDispatcher = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val midi = MidiHandler.get(ctx)

    var settings by mutableStateOf(settingsStore.load())
        private set
    val patches = mutableStateListOf<Patch>()
    var activePatchId by mutableStateOf<String?>(null)
        private set
    var draft by mutableStateOf<Patch?>(null)
        private set
    var screen by mutableStateOf(Screen.PERFORM)
        private set
    val soundFonts = mutableStateListOf<String>()
    var message by mutableStateOf<String?>(null)
    var streamInfo by mutableStateOf("Starting audio...")
        private set
    var loading by mutableStateOf(false)
        private set
    val midiDevices = mutableStateListOf<MidiDeviceEntry>()
    var midiConnected by mutableStateOf<String?>(null)
        private set
    val outputDevices = mutableStateListOf<OutputDevice>()

    // setlists
    val setLists = mutableStateListOf<SetList>()
    var activeSetListId by mutableStateOf<String?>(null)
        private set
    var layoutEditId by mutableStateOf<String?>(null)
        private set

    // stem / loop player
    val audioFiles = mutableStateListOf<String>()
    var playerBusy by mutableStateOf(false)
        private set

    @Volatile private var patchRequest = 0

    init {
        patches.addAll(patchStore.load())
        loadSetLists()
        activePatchId = settingsStore.lastPatchId?.takeIf { id -> patches.any { it.id == id } }
            ?: activeSetList()?.tiles?.firstOrNull()?.patchId
            ?: patches.firstOrNull()?.id
        refreshSoundFonts()
        refreshAudioFiles()
        refreshOutputs()
        audioManager.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) { refreshOutputs() }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) { refreshOutputs() }
        }, mainHandler)

        // The engine may already be running (process kept alive in the background): do not interrupt it.
        val wasRunning = AudioEngine.isRunning()
        if (wasRunning) {
            refreshInfo()
        } else {
            startEngine()
            applyPatch(activePatch(), smooth = false)
        }
        AudioEngine.playerMaster(PlayerSession.master)

        midi.listener = this
        midi.start()
        midiConnected = midi.connectedName
        refreshMidi()
        autoConnectMidi()

        if (settings.backgroundPlay) PlaybackService.start(ctx)
        if (settings.preload) preload()
        restorePlayer()
    }

    // ---------------- navigation ----------------
    fun navigate(target: Screen) {
        if (target == screen) return
        val leavingEditor = screen == Screen.PATCHES && draft != null
        screen = target
        if (leavingEditor) applyPatch(activePatch(), smooth = false)
        if (target == Screen.PATCHES && draft != null) applyPatch(draft, smooth = false)
    }

    // ---------------- engine ----------------
    fun startEngine() {
        val s = settings
        viewModelScope.launch(engineDispatcher) {
            AudioEngine.setMasterGain(s.masterGain)
            val ok = AudioEngine.start(s)
            val info = AudioEngine.info()
            withContext(Dispatchers.Main) {
                streamInfo = info
                if (!ok) message = "Audio failed to start. Try another output device or Shared mode in Settings."
                else applyPatch(if (draft != null && screen == Screen.PATCHES) draft else activePatch(), smooth = false)
            }
        }
    }

    fun refreshInfo() {
        viewModelScope.launch(engineDispatcher) {
            val info = AudioEngine.info()
            withContext(Dispatchers.Main) { streamInfo = info }
        }
    }

    fun updateSettings(n: AppSettings) {
        val old = settings
        settings = n
        settingsStore.save(n)
        if (n.masterGain != old.masterGain) AudioEngine.setMasterGain(n.masterGain)
        val restart = old.perfMode != n.perfMode || old.sharing != n.sharing || old.api != n.api ||
            old.sampleRate != n.sampleRate || old.bursts != n.bursts || old.adaptive != n.adaptive ||
            old.outputDeviceId != n.outputDeviceId
        if (restart) startEngine()
        if (old.maxVoices != n.maxVoices) applyPatch(if (draft != null && screen == Screen.PATCHES) draft else activePatch(), smooth = false)
        if (old.backgroundPlay != n.backgroundPlay) {
            if (n.backgroundPlay) PlaybackService.start(ctx) else PlaybackService.stop(ctx)
        }
    }

    fun panic() = AudioEngine.allNotesOff()

    fun freeMemory() {
        viewModelScope.launch(engineDispatcher) {
            AudioEngine.clearCache()
            withContext(Dispatchers.Main) { toast("Unused SoundFonts unloaded") }
        }
    }

    private fun preload() {
        val names = patches.flatMap { p -> p.layers.filter { it.type == 0 }.map { it.sf } }.toSet().filter { sfManager.exists(it) }
        if (names.isEmpty()) return
        viewModelScope.launch(engineDispatcher) {
            withContext(Dispatchers.Main) { loading = true }
            for (n in names) AudioEngine.loadSoundFont(sfManager.path(n))
            withContext(Dispatchers.Main) { loading = false }
        }
    }

    // ---------------- patches ----------------
    fun activePatch(): Patch? = patches.firstOrNull { it.id == activePatchId }

    private fun applyPatch(p: Patch?, smooth: Boolean) {
        val req = ++patchRequest
        val maxV = settings.maxVoices
        viewModelScope.launch(engineDispatcher) {
            if (req != patchRequest) return@launch
            val needsLoad = p?.layers?.any { it.enabled && it.type == 0 && sfManager.exists(it.sf) && !AudioEngine.isCached(sfManager.path(it.sf)) } ?: false
            if (needsLoad) withContext(Dispatchers.Main) { loading = true }
            AudioEngine.setPatch(p, { sfManager.path(it) }, { sfManager.exists(it) }, maxV, smooth)
            if (needsLoad) withContext(Dispatchers.Main) { loading = false }
        }
    }

    /** Performance switch: the previous patch's notes ring out instead of cutting off. */
    fun selectPatch(id: String) {
        val p = patches.firstOrNull { it.id == id } ?: return
        activePatchId = id
        settingsStore.lastPatchId = id
        applyPatch(p, smooth = true)
    }

    private fun selectPatchByIndex(i: Int) {
        val tiles = activeSetList()?.tiles ?: return
        if (i in tiles.indices && draft == null) selectPatch(tiles[i].patchId)
    }

    private fun persist() {
        val snapshot = patches.toList()
        viewModelScope.launch(Dispatchers.IO) { patchStore.save(snapshot) }
    }

    fun newPatch() {
        val p = Patch(name = "Patch ${patches.size + 1}")
        draft = p
        applyPatch(p, smooth = false)
    }

    fun editPatch(id: String) {
        val p = patches.firstOrNull { it.id == id } ?: return
        draft = p
        applyPatch(p, smooth = false)
    }

    fun updateDraft(p: Patch, preview: Boolean = true) {
        draft = p
        if (preview) applyPatch(p, smooth = false)
    }

    fun saveDraft() {
        val d = draft ?: return
        val i = patches.indexOfFirst { it.id == d.id }
        if (i >= 0) {
            patches[i] = d
        } else {
            patches.add(d)
            addTileToActive(d.id)
        }
        persist()
        draft = null
        if (activePatchId == null) {
            activePatchId = d.id
            settingsStore.lastPatchId = d.id
        }
        applyPatch(activePatch(), smooth = false)
    }

    fun cancelDraft() {
        draft = null
        applyPatch(activePatch(), smooth = false)
    }

    fun deletePatch(id: String) {
        patches.removeAll { it.id == id }
        for (i in setLists.indices) {
            val sl = setLists[i]
            if (sl.tiles.any { it.patchId == id }) setLists[i] = sl.copy(tiles = sl.tiles.filter { it.patchId != id })
        }
        persistSetLists()
        if (activePatchId == id) {
            activePatchId = activeSetList()?.tiles?.firstOrNull()?.patchId ?: patches.firstOrNull()?.id
            settingsStore.lastPatchId = activePatchId
            applyPatch(activePatch(), smooth = false)
        }
        persist()
    }

    fun duplicatePatch(id: String) {
        val p = patches.firstOrNull { it.id == id } ?: return
        val i = patches.indexOf(p)
        val copy = p.copy(id = UUID.randomUUID().toString(), name = p.name + " copy")
        patches.add(i + 1, copy)
        addTileToActive(copy.id)
        persist()
    }

    fun movePatch(id: String, delta: Int) {
        val i = patches.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in patches.indices) return
        val p = patches.removeAt(i)
        patches.add(j, p)
        persist()
    }

    suspend fun loadPresetNames(sf: String): List<String> {
        withContext(Dispatchers.Main) { loading = true }
        val names = withContext(engineDispatcher) { AudioEngine.presetNames(sfManager.path(sf)) }
        withContext(Dispatchers.Main) { loading = false }
        return names
    }

    // ---------------- setlists ----------------
    private fun loadSetLists() {
        val loaded = setListStore.load()
        val ids = patches.map { it.id }.toSet()
        setLists.addAll(loaded.map { sl -> sl.copy(tiles = sl.tiles.filter { it.patchId in ids }) })
        if (setLists.isEmpty()) {
            setLists.add(SetList(name = "Main", tiles = patches.map { Tile(it.id) }))
            persistSetLists()
        }
        activeSetListId = settingsStore.lastSetListId?.takeIf { id -> setLists.any { it.id == id } } ?: setLists.first().id
    }

    private fun persistSetLists() {
        val snapshot = setLists.toList()
        viewModelScope.launch(Dispatchers.IO) { setListStore.save(snapshot) }
    }

    fun activeSetList(): SetList? = setLists.firstOrNull { it.id == activeSetListId }

    fun selectSetList(id: String) {
        if (setLists.none { it.id == id }) return
        activeSetListId = id
        settingsStore.lastSetListId = id
        if (settings.preload) {
            val sl = activeSetList() ?: return
            val sfs = sl.tiles.mapNotNull { t -> patches.firstOrNull { it.id == t.patchId } }
                .flatMap { p -> p.layers.filter { it.type == 0 }.map { it.sf } }.toSet().filter { sfManager.exists(it) }
            viewModelScope.launch(engineDispatcher) {
                for (n in sfs) AudioEngine.loadSoundFont(sfManager.path(n))
            }
        }
    }

    fun updateSetList(sl: SetList) {
        val i = setLists.indexOfFirst { it.id == sl.id }
        if (i >= 0) setLists[i] = sl
        persistSetLists()
    }

    fun newSetList() {
        val sl = SetList(name = "Setlist ${setLists.size + 1}")
        setLists.add(sl)
        selectSetList(sl.id)
        layoutEditId = sl.id
        persistSetLists()
    }

    fun duplicateSetList(id: String) {
        val sl = setLists.firstOrNull { it.id == id } ?: return
        val copy = sl.copy(id = UUID.randomUUID().toString(), name = sl.name + " copy")
        setLists.add(setLists.indexOf(sl) + 1, copy)
        persistSetLists()
    }

    fun deleteSetList(id: String) {
        if (setLists.size <= 1) {
            toast("Keep at least one setlist")
            return
        }
        setLists.removeAll { it.id == id }
        if (layoutEditId == id) layoutEditId = null
        if (activeSetListId == id) selectSetList(setLists.first().id)
        persistSetLists()
    }

    fun openLayout(id: String) { layoutEditId = id }
    fun closeLayout() { layoutEditId = null }

    fun addTileToActive(patchId: String) {
        val sl = activeSetList() ?: return
        if (sl.tiles.any { it.patchId == patchId }) return
        updateSetList(sl.copy(tiles = sl.tiles + Tile(patchId)))
    }

    // ---------------- soundfonts ----------------
    fun refreshSoundFonts() {
        soundFonts.clear()
        soundFonts.addAll(sfManager.list())
    }

    fun importSoundFonts(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { loading = true }
            var ok = 0
            var bad = 0
            for (u in uris) {
                try {
                    if (sfManager.import(u) != null) ok++ else bad++
                } catch (e: Exception) {
                    bad++
                }
            }
            withContext(Dispatchers.Main) {
                loading = false
                refreshSoundFonts()
                toast("Imported $ok SoundFont(s)" + if (bad > 0) ", $bad skipped (not a valid .sf2)" else "")
            }
        }
    }

    fun deleteSoundFont(name: String) {
        sfManager.delete(name)
        refreshSoundFonts()
        viewModelScope.launch(engineDispatcher) { AudioEngine.clearCache() }
        applyPatch(if (draft != null && screen == Screen.PATCHES) draft else activePatch(), smooth = false)
    }

    fun exportPatches(uri: Uri) {
        val json = PatchJson.toJson(patches.toList(), setLists.toList())
        viewModelScope.launch(Dispatchers.IO) {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                withContext(Dispatchers.Main) { toast("Patches and setlists exported") }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { toast("Export failed: ${e.message}") }
            }
        }
    }

    fun importPatches(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val text = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
                val parsed = PatchJson.fromJson(text)
                val importedLists = PatchJson.setListsFromText(text)
                val idMap = parsed.associate { it.id to UUID.randomUUID().toString() }
                val newPatches = parsed.map { it.copy(id = idMap.getValue(it.id)) }
                val newLists = importedLists.map { sl ->
                    sl.copy(
                        id = UUID.randomUUID().toString(),
                        tiles = sl.tiles.mapNotNull { t -> idMap[t.patchId]?.let { t.copy(patchId = it) } }
                    )
                }
                withContext(Dispatchers.Main) {
                    patches.addAll(newPatches)
                    if (newLists.isEmpty()) {
                        newPatches.forEach { addTileToActive(it.id) }
                    } else {
                        setLists.addAll(newLists)
                        persistSetLists()
                    }
                    if (activePatchId == null) activePatchId = patches.firstOrNull()?.id
                    persist()
                    toast("Imported ${newPatches.size} patch(es)" + if (newLists.isNotEmpty()) " and ${newLists.size} setlist(s)" else "")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { toast("Import failed: not a LayerKeys patch file") }
            }
        }
    }

    // ---------------- stem / loop player ----------------
    fun refreshAudioFiles() {
        audioFiles.clear()
        audioFiles.addAll(audioLibrary.list())
    }

    fun importAudio(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            withContext(Dispatchers.Main) { playerBusy = true }
            var ok = 0
            for (u in uris) {
                try { if (audioLibrary.import(u) != null) ok++ } catch (e: Exception) { }
            }
            withContext(Dispatchers.Main) {
                playerBusy = false
                refreshAudioFiles()
                toast("Imported $ok audio file(s)")
            }
        }
    }

    fun deleteAudio(name: String) {
        PlayerSession.tracks.filter { it.file == name }.forEach { removeTrack(it.id) }
        audioLibrary.delete(name)
        refreshAudioFiles()
    }

    private suspend fun loadTrack(file: String, volume: Float, muted: Boolean, loop: Boolean) {
        withContext(Dispatchers.Main) { playerBusy = true }
        try {
            val d = withContext(Dispatchers.IO) { AudioDecoder.decode(audioLibrary.file(file)) }
            val id = withContext(Dispatchers.IO) { AudioEngine.playerLoad(d.samples, d.frames, d.sampleRate) }
            if (id < 0) throw IllegalStateException("engine rejected the audio")
            AudioEngine.playerSet(id, volume, muted, loop)
            val dur = d.frames.toFloat() / d.sampleRate
            withContext(Dispatchers.Main) {
                PlayerSession.tracks.add(PlayerTrack(id, file, dur, volume, muted, loop))
                saveTracks()
            }
        } catch (e: Throwable) {
            withContext(Dispatchers.Main) { message = "Could not load $file: ${e.message ?: e.javaClass.simpleName}" }
        } finally {
            withContext(Dispatchers.Main) { playerBusy = false }
        }
    }

    fun addTrack(file: String) {
        if (PlayerSession.tracks.any { it.file == file }) {
            toast("$file is already in the player")
            return
        }
        viewModelScope.launch { loadTrack(file, 1f, false, true) }
    }

    private fun restorePlayer() {
        if (PlayerSession.restored) return
        PlayerSession.restored = true
        PlayerSession.master = playerStore.master()
        AudioEngine.playerMaster(PlayerSession.master)
        val saved = playerStore.load().filter { audioLibrary.exists(it.file) }
        if (saved.isEmpty()) return
        viewModelScope.launch {
            for (t in saved) loadTrack(t.file, t.volume, t.muted, t.loop)
        }
    }

    private fun saveTracks() = playerStore.save(PlayerSession.tracks.toList(), PlayerSession.master)

    fun removeTrack(id: Int) {
        AudioEngine.playerRemove(id)
        PlayerSession.tracks.removeAll { it.id == id }
        if (PlayerSession.tracks.isEmpty()) {
            AudioEngine.playerStop()
            PlayerSession.playing = false
            PlayerSession.position = 0f
        }
        saveTracks()
    }

    fun updateTrack(t: PlayerTrack) {
        val i = PlayerSession.tracks.indexOfFirst { it.id == t.id }
        if (i < 0) return
        PlayerSession.tracks[i] = t
        AudioEngine.playerSet(t.id, t.volume, t.muted, t.loop)
        saveTracks()
    }

    fun setPlayerMaster(g: Float) {
        PlayerSession.master = g
        AudioEngine.playerMaster(g)
        saveTracks()
    }

    fun playerToggle() {
        if (PlayerSession.tracks.isEmpty()) return
        val p = !PlayerSession.playing
        AudioEngine.playerPlay(p)
        PlayerSession.playing = p
    }

    fun playerStopAll() {
        AudioEngine.playerStop()
        PlayerSession.playing = false
        PlayerSession.position = 0f
    }

    fun playerSeek(sec: Float) {
        AudioEngine.playerSeek(sec)
        PlayerSession.position = sec
    }

    fun pollPlayer() {
        PlayerSession.playing = AudioEngine.playerPlaying()
        PlayerSession.position = AudioEngine.playerPosition()
    }

    // ---------------- MIDI ----------------
    fun refreshMidi() {
        midiDevices.clear()
        midiDevices.addAll(midi.listDevices())
    }

    fun connectMidi(entry: MidiDeviceEntry) = midi.connect(entry)

    fun disconnectMidi() {
        midi.disconnect()
        midiConnected = null
    }

    private fun autoConnectMidi() {
        if (midi.connectedName != null) return
        val saved = settings.midiDevice
        val match = if (saved.isNotEmpty()) midiDevices.firstOrNull { it.name == saved }
        else midiDevices.singleOrNull { it.kind == "USB" }
        if (match != null) midi.connect(match)
    }

    override fun onProgramChange(program: Int) {
        if (!settings.programChange) return
        mainHandler.post { selectPatchByIndex(program) }
    }

    override fun onDevicesChanged() {
        mainHandler.post {
            refreshMidi()
            autoConnectMidi()
        }
    }

    override fun onConnection(name: String?, error: String?) {
        mainHandler.post {
            midiConnected = name
            if (name != null && settings.midiDevice != name) updateSettings(settings.copy(midiDevice = name))
            if (error != null) message = error
        }
    }

    // ---------------- audio outputs ----------------
    fun refreshOutputs() {
        val list = ArrayList<OutputDevice>()
        list.add(OutputDevice(0, "System default"))
        for (d in audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            val label = when (d.type) {
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker"
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headphones"
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB audio"
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (high latency)"
                AudioDeviceInfo.TYPE_HDMI -> "HDMI"
                AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line out"
                else -> null
            }
            if (label != null) list.add(OutputDevice(d.id, "$label: ${d.productName}"))
        }
        outputDevices.clear()
        outputDevices.addAll(list)
    }

    private fun toast(t: String) {
        mainHandler.post { Toast.makeText(ctx, t, Toast.LENGTH_SHORT).show() }
    }

    fun quitApp() {
        AudioEngine.playerStop()
        AudioEngine.stop()
        midi.stop()
        PlaybackService.stop(ctx)
    }

    override fun onCleared() {
        midi.listener = null
        if (!settings.backgroundPlay) {
            AudioEngine.playerStop()
            AudioEngine.stop()
            midi.stop()
            PlaybackService.stop(ctx)
        }
        // With background play on, the foreground service keeps the engine, MIDI and stems alive.
        super.onCleared()
    }
}
