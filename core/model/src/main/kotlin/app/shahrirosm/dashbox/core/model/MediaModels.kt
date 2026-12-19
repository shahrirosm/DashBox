package app.shahrirosm.dashbox.core.model

enum class AudioSource {
    BLUETOOTH_A2DP,
    INTERNET_RADIO,
    FM_RADIO,
    LOCAL,
    MOCK,
    UNKNOWN
}

enum class CaptureTier(val label: String) {
    MOCK("MOCK"),
    MEDIA_SESSION("SESSION"),
    NOTIFICATION("NOTIF"),
    MCU_BROADCAST("MCU"),
    ACCESSIBILITY("A11Y"),
    ICY_STREAM("ICY"),
    NONE("IDLE")
}

enum class MediaCommand {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS
}

data class TrackIdentity(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L
) {
    val isValid: Boolean
        get() = title.isNotBlank()

    val cacheKey: String
        get() = "${artist.trim().lowercase()}|${title.trim().lowercase()}"
}

data class PlaybackSnapshot(
    val source: AudioSource,
    val track: TrackIdentity?,
    val isPlaying: Boolean,
    val reportedPositionMs: Long = -1L, // -1L when AVRCP / ICY does not report playback position
    val snapshotElapsedMs: Long = 0L,   // SystemClock.elapsedRealtime() at capture time
    val captureTier: CaptureTier = CaptureTier.NONE,
    val sourcePackage: String? = null
) {
    companion object {
        val EMPTY = PlaybackSnapshot(
            source = AudioSource.UNKNOWN,
            track = null,
            isPlaying = false,
            reportedPositionMs = -1L,
            snapshotElapsedMs = 0L,
            captureTier = CaptureTier.NONE
        )
    }
}
