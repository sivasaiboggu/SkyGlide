package dev.glidecue

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler

// A headset can cause several output and input events during one handoff.
// Compare source identities only. Android retains control of audio routing.
internal class InputRoutes(private val manager: AudioManager, private val handler: Handler,
                           private val changed: () -> Unit) : AudioDeviceCallback() {
    private fun sources() = manager.getDevices(AudioManager.GET_DEVICES_INPUTS).map { it.id }.toSet()
    private var ids = sources()
    private var closed = false

    fun start() = manager.registerAudioDeviceCallback(this, handler)
    fun close() {
        closed = true
        runCatching { manager.unregisterAudioDeviceCallback(this) }
    }
    private fun refresh() {
        if (closed) return
        val current = runCatching { sources() }.getOrNull() ?: return
        if (ids == current) return
        ids = current
        changed()
    }
    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
    override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
}
