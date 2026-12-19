package app.shahrirosm.dashbox.core.model

data class LyricLine(
    val timestampMs: Long,
    val text: String
)

data class LyricsDocument(
    val trackKey: String,
    val trackName: String,
    val artistName: String,
    val syncedLines: List<LyricLine>,
    val plainLyrics: String?,
    val isInstrumental: Boolean = false,
    val durationSec: Int = 0,
    val fromCache: Boolean = false
) {
    val hasSyncedLyrics: Boolean get() = syncedLines.isNotEmpty()
    val hasPlainLyrics: Boolean get() = !plainLyrics.isNullOrBlank()
}

sealed interface LyricsLoadState {
    data object Idle : LyricsLoadState
    data class Loading(val track: TrackIdentity) : LyricsLoadState
    data class Loaded(val document: LyricsDocument) : LyricsLoadState
    data class Instrumental(val track: TrackIdentity) : LyricsLoadState
    data class NotFound(val track: TrackIdentity) : LyricsLoadState
    data class Error(val track: TrackIdentity, val message: String) : LyricsLoadState
}

data class SyncClockState(
    val currentPositionMs: Long = 0L,
    val activeLineIndex: Int = -1,
    val userOffsetMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isEstimatedClock: Boolean = true
)
