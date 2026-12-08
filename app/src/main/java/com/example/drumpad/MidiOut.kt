package com.example.drumpad

import android.content.Context
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiInputPort
import android.media.midi.MidiManager
import android.os.Handler
import android.os.Looper

/** Sends pad hits as MIDI notes (channel 10, General MIDI drums) to a connected USB MIDI host such as a PC. */
class MidiOut(ctx: Context) {
    private val mgr = ctx.getSystemService(Context.MIDI_SERVICE) as MidiManager
    private val h = Handler(Looper.getMainLooper())
    @Volatile private var port: MidiInputPort? = null

    // pad id -> General MIDI drum note
    private val notes = intArrayOf(49, 55, 57, 51, 48, 40, 46, 42, 38, 41, 36)

    fun connect() {
        try {
            mgr.devices.forEach { open(it) }
            mgr.registerDeviceCallback(object : MidiManager.DeviceCallback() {
                override fun onDeviceAdded(d: MidiDeviceInfo) = open(d)
                override fun onDeviceRemoved(d: MidiDeviceInfo) { port = null }
            }, h)
        } catch (_: Exception) {}
    }

    private fun open(info: MidiDeviceInfo) {
        if (info.inputPortCount == 0 || port != null) return
        mgr.openDevice(info, { dev -> if (port == null) port = dev?.openInputPort(0) }, h)
    }

    fun hit(padId: Int, velocity: Int = 110) {
        val p = port ?: return
        val n = notes.getOrNull(padId) ?: return
        try {
            p.send(byteArrayOf(0x99.toByte(), n.toByte(), velocity.toByte()), 0, 3) // Note On, ch 10
            h.postDelayed({
                try { p.send(byteArrayOf(0x89.toByte(), n.toByte(), 0), 0, 3) } catch (_: Exception) {}
            }, 100) // Note Off
        } catch (_: Exception) {}
    }

    fun close() {
        try { port?.close() } catch (_: Exception) {}
        port = null
    }
}
