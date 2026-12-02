package com.innocentdigitals.layerkeys

import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper

data class MidiDeviceEntry(val info: MidiDeviceInfo, val name: String, val kind: String)

/**
 * Process-wide MIDI input. It outlives the Activity so the keyboard keeps working in the background;
 * the UI attaches/detaches a listener.
 */
class MidiHandler private constructor(ctx: Context) {

    interface Listener {
        fun onProgramChange(program: Int)
        fun onDevicesChanged()
        fun onConnection(name: String?, error: String?)
    }

    companion object {
        @Volatile private var instance: MidiHandler? = null
        fun get(ctx: Context): MidiHandler =
            instance ?: synchronized(this) { instance ?: MidiHandler(ctx.applicationContext).also { instance = it } }
    }

    @Volatile var listener: Listener? = null
    @Volatile var connectedName: String? = null
        private set

    private val mm = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val handler = Handler(Looper.getMainLooper())
    private var device: MidiDevice? = null
    private val ports = ArrayList<MidiOutputPort>()
    private val receivers = ArrayList<MidiReceiver>()
    private var currentInfoId = -1
    private var started = false

    private val deviceCallback = object : MidiManager.DeviceCallback() {
        override fun onDeviceAdded(info: MidiDeviceInfo) {
            listener?.onDevicesChanged()
        }

        override fun onDeviceRemoved(info: MidiDeviceInfo) {
            if (info.id == currentInfoId) {
                disconnect()
                listener?.onConnection(null, null)
            }
            listener?.onDevicesChanged()
        }
    }

    fun start() {
        if (started) return
        started = true
        mm.registerDeviceCallback(deviceCallback, handler)
    }

    fun stop() {
        if (started) {
            try { mm.unregisterDeviceCallback(deviceCallback) } catch (e: Exception) { }
            started = false
        }
        disconnect()
    }

    @Suppress("DEPRECATION")
    fun listDevices(): List<MidiDeviceEntry> {
        val out = ArrayList<MidiDeviceEntry>()
        for (info in mm.devices) {
            if (info.outputPortCount <= 0) continue
            val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "MIDI device ${info.id}"
            val kind = when (info.type) {
                MidiDeviceInfo.TYPE_USB -> "USB"
                MidiDeviceInfo.TYPE_BLUETOOTH -> "Bluetooth"
                else -> "Virtual"
            }
            out.add(MidiDeviceEntry(info, name, kind))
        }
        return out
    }

    fun disconnect() {
        for (i in ports.indices) {
            try { ports[i].disconnect(receivers[i]) } catch (e: Exception) { }
            try { ports[i].close() } catch (e: Exception) { }
        }
        ports.clear()
        receivers.clear()
        try { device?.close() } catch (e: Exception) { }
        device = null
        currentInfoId = -1
        connectedName = null
    }

    fun connect(entry: MidiDeviceEntry) {
        disconnect()
        mm.openDevice(entry.info, { dev ->
            if (dev == null) {
                listener?.onConnection(null, "Could not open ${entry.name}")
            } else {
                var opened = 0
                for (i in 0 until entry.info.outputPortCount) {
                    val port = dev.openOutputPort(i)
                    if (port != null) {
                        val rx = PortReceiver()
                        port.connect(rx)
                        ports.add(port)
                        receivers.add(rx)
                        opened++
                    }
                }
                if (opened == 0) {
                    dev.close()
                    listener?.onConnection(null, "${entry.name} has no readable MIDI output port")
                } else {
                    device = dev
                    currentInfoId = entry.info.id
                    connectedName = entry.name
                    listener?.onConnection(entry.name, null)
                }
            }
        }, handler)
    }

    private inner class PortReceiver : MidiReceiver() {
        private var status = 0
        private var d1 = 0
        private var count = 0

        override fun onSend(msg: ByteArray, offset: Int, length: Int, timestamp: Long) {
            for (i in offset until offset + length) {
                val b = msg[i].toInt() and 0xFF
                if (b >= 0xF8) continue
                if (b >= 0x80) {
                    status = if (b >= 0xF0) 0 else b
                    count = 0
                } else if (status != 0) {
                    val type = status and 0xF0
                    val needsOne = type == 0xC0 || type == 0xD0
                    if (count == 0) {
                        d1 = b
                        if (needsOne) dispatch(type, d1, 0) else count = 1
                    } else {
                        dispatch(type, d1, b)
                        count = 0
                    }
                }
            }
        }

        private fun dispatch(type: Int, a: Int, b: Int) {
            when (type) {
                0x90 -> if (b > 0) AudioEngine.noteOn(a, b) else AudioEngine.noteOff(a)
                0x80 -> AudioEngine.noteOff(a)
                0xB0 -> AudioEngine.controlChange(a, b)
                0xE0 -> AudioEngine.pitchBend(a or (b shl 7))
                0xC0 -> listener?.onProgramChange(a)
            }
        }
    }
}
