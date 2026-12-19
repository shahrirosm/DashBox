package app.shahrirosm.dashbox.core.media

import android.os.SystemClock
import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.MediaCommand
import app.shahrirosm.dashbox.core.model.MediaMetadataProvider
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Built-in Phase 1 debug simulator so DashBox can be tested on any laptop/emulator
 * before connecting to the Allwinner T3 P1 head unit.
 *
 * Uses real songs that resolve cleanly on LRCLIB and supports simulating
 * AVRCP-without-duration/position (the most common T3 P1 quirk).
 */
class MockMediaProvider(
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() }
) : MediaMetadataProvider {

    override val tier: CaptureTier = CaptureTier.MOCK
    override val priority: Int = 100 // Overrides real tiers only when enabled

    private val _enabled = MutableStateFlow(false)
    val enabled: StateFlow<Boolean> = _enabled.asStateFlow()

    private val _simulateMissingAvrcpPosition = MutableStateFlow(true)
    val simulateMissingAvrcpPosition: StateFlow<Boolean> = _simulateMissingAvrcpPosition.asStateFlow()

    private val _snapshot = MutableStateFlow<PlaybackSnapshot?>(null)
    override val snapshot: StateFlow<PlaybackSnapshot?> = _snapshot.asStateFlow()

    private var trackIndex = 0
    private var isPlaying = true
    private var playStartClockMs = clockMs()
    private var accumulatedPosMs = 0L

    val demoTracks: List<TrackIdentity> = listOf(
        TrackIdentity(
            title = "Blinding Lights",
            artist = "The Weeknd",
            album = "After Hours",
            durationMs = 200_000L
        ),
        TrackIdentity(
            title = "The Chain",
            artist = "Fleetwood Mac",
            album = "Rumours",
            durationMs = 269_000L
        ),
        TrackIdentity(
            title = "Take On Me",
            artist = "a-ha",
            album = "Hunting High and Low",
            durationMs = 225_000L
        ),
        TrackIdentity(
            title = "Bohemian Rhapsody",
            artist = "Queen",
            album = "A Night at the Opera",
            durationMs = 354_000L
        )
    )

    init {
        if (_enabled.value) emitCurrent()
    }

    fun setEnabled(enable: Boolean) {
        _enabled.value = enable
        if (enable) {
            playStartClockMs = clockMs()
            emitCurrent()
        } else {
            _snapshot.value = null
        }
    }

    fun setSimulateMissingAvrcpPosition(missing: Boolean) {
        _simulateMissingAvrcpPosition.value = missing
        if (_enabled.value) emitCurrent()
    }

    fun selectTrack(index: Int) {
        if (index !in demoTracks.indices) return
        trackIndex = index
        accumulatedPosMs = 0L
        isPlaying = true
        playStartClockMs = clockMs()
        if (_enabled.value) emitCurrent()
    }

    fun handleCommand(command: MediaCommand): Boolean {
        if (!_enabled.value) return false
        val now = clockMs()
        when (command) {
            MediaCommand.PLAY_PAUSE -> {
                if (isPlaying) {
                    accumulatedPosMs += (now - playStartClockMs).coerceAtLeast(0L)
                    isPlaying = false
                } else {
                    playStartClockMs = now
                    isPlaying = true
                }
            }
            MediaCommand.NEXT -> {
                trackIndex = (trackIndex + 1) % demoTracks.size
                accumulatedPosMs = 0L
                isPlaying = true
                playStartClockMs = now
            }
            MediaCommand.PREVIOUS -> {
                trackIndex = if (trackIndex == 0) demoTracks.lastIndex else trackIndex - 1
                accumulatedPosMs = 0L
                isPlaying = true
                playStartClockMs = now
            }
        }
        emitCurrent()
        return true
    }

    private fun emitCurrent() {
        val rawTrack = demoTracks[trackIndex]
        val hideAvrcpTiming = _simulateMissingAvrcpPosition.value
        val track = if (hideAvrcpTiming) rawTrack.copy(durationMs = 0L) else rawTrack
        val now = clockMs()
        val currentPos = if (isPlaying) {
            accumulatedPosMs + (now - playStartClockMs).coerceAtLeast(0L)
        } else {
            accumulatedPosMs
        }

        _snapshot.value = PlaybackSnapshot(
            source = AudioSource.MOCK,
            track = track,
            isPlaying = isPlaying,
            reportedPositionMs = if (hideAvrcpTiming) -1L else currentPos,
            snapshotElapsedMs = now,
            captureTier = CaptureTier.MOCK,
            sourcePackage = "dashbox.mock"
        )
    }
}
