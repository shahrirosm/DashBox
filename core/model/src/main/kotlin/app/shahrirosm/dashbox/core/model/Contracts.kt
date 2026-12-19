package app.shahrirosm.dashbox.core.model

import kotlinx.coroutines.flow.StateFlow

/**
 * Pluggable metadata provider.
 * Higher [priority] wins when multiple providers emit active playback.
 * Phase 1: MediaSession/Notification, MCU Broadcast, Accessibility, Mock Simulator.
 * Phase 2: Media3 ExoPlayer ICY stream provider plugs right in.
 */
interface MediaMetadataProvider {
    val tier: CaptureTier
    val priority: Int
    val snapshot: StateFlow<PlaybackSnapshot?>
}

interface BluetoothBridge {
    val connectionState: StateFlow<BtConnectionState>
    fun refreshState()
    fun sendMediaCommand(command: MediaCommand): Boolean
    fun setBluetoothEnabled(enable: Boolean): Boolean
    fun startDiscovery(): Boolean
    fun stopDiscovery()
    fun pairDevice(address: String): Boolean
    fun unpairDevice(address: String): Boolean
    fun connectDevice(address: String): Boolean
    fun disconnectDevice(address: String): Boolean
    fun openAndroidBluetoothSettings(): Boolean
    fun openStockBtApp(): Boolean
}

/**
 * Phase 2 extension contract (zero core rewrites needed when adding FM Radio).
 */
interface FmRadioBridge {
    val isSupported: Boolean
    fun tuneKhz(freqKhz: Int): Boolean
    fun seekUp(): Boolean
    fun seekDown(): Boolean
    fun openStockFmApp(): Boolean
}
