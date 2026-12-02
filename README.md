# LayerKeys

Native Android SoundFont player: layered patches, a read-only performance page for instant patch switching,
USB MIDI keyboard input (M-Audio Keystation 49), audio output device selection, and low-latency engine options.

Engine: TinySoundFont (SF2 synth, bundled as `tsf.h`) + Oboe (AAudio/OpenSL ES). UI: Jetpack Compose.

## Build with GitHub Actions
1. Create a GitHub repo and push the contents of this folder (the `.github` folder must be at the repo root).
2. Open the repo's **Actions** tab, the workflow **Build Android APK** runs on every push to main/master
   (or tap **Run workflow**).
3. When it finishes, open the run and download the artifact **LayerKeys-release-apk** (optimised) or
   **LayerKeys-debug-apk**. Unzip, install the .apk.

No Gradle wrapper is needed; the workflow installs Gradle 8.7, the NDK and CMake itself.

## What's new in v3
- **Built-in synth layer**: Patches > edit a patch > **+ Synth layer**. It sits next to SoundFont layers, so you can stack a synth pad under a piano.
  - 2 oscillators (sine / triangle / saw / square) with octave, detune and pulse width, plus a sub oscillator and noise
  - Resonant filter (low-pass / high-pass / band-pass) with its own ADSR, key tracking and velocity
  - Amp ADSR, LFO (pitch, filter, tremolo), pitch bend, sustain pedal, and mod wheel for vibrato
  - 8 factory presets to start from (Warm Pad, Saw Lead, Sub Bass, Pluck, Soft Organ, Strings, Square Keys, Init Saw)
- **Effects**: chorus, ping-pong delay and reverb. Each layer (SoundFont or synth) has send levels; the effect settings live on the patch ("Patch effects" card).
  Reverb and delay tails keep ringing when you switch patches.
- Synth voices per layer follow the "Max voices per layer" setting (16 gives 4 voices, 32 gives 8, 64 or more gives 16).

## What's new in v2
- **Smooth patch switching**: the previous patch's held notes ring out through their release instead of cutting off.
- **Setlists**: separate Perform layouts for different events. Patches > Setlists > Edit layout.
  Tap a tile to pick it up, tap another tile to move it there. Set colour, wide tiles and column count per setlist.
  Setlists switch from the buttons at the top of the Perform page. MIDI Program Change picks the Nth tile of the active setlist.
- **Player tab**: load stems/loops (WAV, MP3, M4A, OGG, FLAC), play/pause/seek, per-track volume, mute and loop.
  All tracks share one clock so they stay in sync, and they are mixed in the same low-latency engine as the keys.
  The Perform page also has a mini Play/Stop for the stems.
- **Background play**: a foreground service keeps the keyboard, MIDI and stems alive when you switch apps or close the window.
  Use the notification's Quit button (or Settings > Quit) to stop everything.

## Using it
1. **Patches tab > Import .sf2**: pick your SoundFont files (SF2 only, not SF3/SFZ).
2. **New patch > + Add layer**: choose a SoundFont and a preset. Add up to 3-4 layers. Per layer: volume, pan,
   transpose, key range and velocity range (for splits). Use the test keys to audition, then **Save patch**.
3. **Settings > MIDI input**: plug the Keystation 49 in via USB OTG and select it. It reconnects automatically.
   Program Change messages switch patches (program 0 = first patch).
4. **Settings > Audio output**: pick speaker, wired headset or a USB audio interface.
5. **Perform tab**: big buttons, no editing, tap to switch patches.

## Latency options (Settings)
- Audio API: Auto / AAudio / OpenSL ES
- Performance mode: Low latency / Standard / Power save
- Exclusive or shared stream
- Sample rate: device native (best) / 44.1 / 48 kHz
- Buffer size in bursts (1 = lowest latency) + Adaptive buffer that grows itself when it detects crackle
- Max voices per layer (16 to 128), master volume
- Live readout of API, buffer size in ms and underrun count

## Notes
- SoundFonts load fully into RAM (about 2x the file size). Use "Free SoundFont memory" if needed.
  "Preload" is off by default so a huge library cannot crash the app on start.
- If the audio output you picked is unplugged, the engine falls back to the system default.
- Background play needs the notification permission on Android 13+ (the app asks once).
  For best results set the app to Unrestricted in battery settings (Settings tab has a shortcut).
- Stems are decoded into RAM (about 10 MB per minute per track).
- Bluetooth speakers add 100+ ms latency; wired or USB audio is recommended for playing live.
