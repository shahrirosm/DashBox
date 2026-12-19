package app.shahrirosm.dashbox.core.model

enum class BtMode {
    STANDARD_ANDROID,
    MCU_FALLBACK,
    MOCK
}

data class BtDeviceInfo(
    val name: String,
    val address: String,
    val isConnected: Boolean = false
)

data class BtConnectionState(
    val mode: BtMode = BtMode.MCU_FALLBACK,
    val isConnected: Boolean = false,
    val isAdapterAvailable: Boolean = false,
    val isAdapterEnabled: Boolean = false,
    val isScanning: Boolean = false,
    val deviceName: String? = null,
    val deviceAddress: String? = null,
    val stockBtPackage: String? = null,
    val pairedDevices: List<BtDeviceInfo> = emptyList(),
    val discoveredDevices: List<BtDeviceInfo> = emptyList(),
    val statusDetail: String = "Checking Bluetooth..."
)

/**
 * Configurable MCU profile for aftermarket Allwinner T3 P1 head units.
 * Once Task 0 ADB diagnostics are run, exact broadcast actions and UI resource IDs
 * can be dropped in here without touching core logic.
 */
data class McuProfile(
    val id: String,
    val displayName: String,
    val stockBtPackage: String?,
    val stockFmPackage: String?,
    val mediaBroadcastActions: List<String> = emptyList(),
    val titleExtraKeys: List<String> = listOf("track", "title", "song", "music_title", "name"),
    val artistExtraKeys: List<String> = listOf("artist", "singer", "music_artist"),
    val albumExtraKeys: List<String> = listOf("album", "music_album"),
    val playingExtraKeys: List<String> = listOf("playing", "isPlaying", "play_state", "state"),
    val durationExtraKeys: List<String> = listOf("duration", "total_time"),
    val accessibilityTitleViewIds: List<String> = emptyList(),
    val accessibilityArtistViewIds: List<String> = emptyList(),
    val commandNextAction: String? = null,
    val commandPrevAction: String? = null,
    val commandPlayPauseAction: String? = null
)
