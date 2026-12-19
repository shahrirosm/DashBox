package app.shahrirosm.dashbox.core.media

import android.os.SystemClock
import app.shahrirosm.dashbox.core.model.LyricLine
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.SyncClockState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * High-efficiency lyric synchronization clock designed for Bluetooth A2DP head units:
 * - Interpolates smoothly when AVRCP reports position.
 * - Maintains a local monotonic stopwatch when AVRCP omits position (-1L).
 * - Supports manual -0.5s / +0.5s nudges and tap-any-line resync.
 * - Stops ticking completely when paused or idle (0% CPU).
 */
class LyricsSyncEngine(
    private val scope: CoroutineScope,
    private val clockMs: () -> Long = { SystemClock.elapsedRealtime() },
    private val tickIntervalMs: Long = 100L
) {
    private val _state = MutableStateFlow(SyncClockState())
    val state: StateFlow<SyncClockState> = _state.asStateFlow()

    private var currentLines: List<LyricLine> = emptyList()
    private var lastTrackKey: String? = null
    private var isPlaying: Boolean = false
    private var isEstimatedClock: Boolean = true

    // Monotonic anchor: playback position equals anchorPosMs + (now - anchorElapsedMs) while playing
    private var anchorPosMs: Long = 0L
    private var anchorElapsedMs: Long = clockMs()
    private var userOffsetMs: Long = 0L

    private var tickJob: Job? = null

    fun setLyrics(lines: List<LyricLine>) {
        currentLines = lines
        emitNow()
    }

    fun setOffsetMs(offsetMs: Long) {
        userOffsetMs = offsetMs.coerceIn(-30_000L, 30_000L)
        emitNow()
    }

    fun nudgeOffsetMs(deltaMs: Long): Long {
        userOffsetMs = (userOffsetMs + deltaMs).coerceIn(-30_000L, 30_000L)
        emitNow()
        return userOffsetMs
    }

    fun resetOffset(): Long {
        userOffsetMs = 0L
        emitNow()
        return userOffsetMs
    }

    /**
     * Snaps the local clock directly to [timestampMs] (e.g. user taps a lyric line mid-song).
     */
    fun seekToTimestampMs(timestampMs: Long) {
        val now = clockMs()
        anchorPosMs = (timestampMs - userOffsetMs).coerceAtLeast(0L)
        anchorElapsedMs = now
        emitNow()
    }

    fun onPlaybackSnapshot(snapshot: PlaybackSnapshot) {
        val now = clockMs()
        val track = snapshot.track
        val newTrackKey = track?.cacheKey
        val trackChanged = newTrackKey != lastTrackKey

        if (track == null) {
            lastTrackKey = null
            isPlaying = false
            anchorPosMs = 0L
            anchorElapsedMs = now
            stopTicking()
            emitNow()
            return
        }

        if (snapshot.reportedPositionMs >= 0L) {
            isEstimatedClock = false
            anchorPosMs = snapshot.reportedPositionMs
            anchorElapsedMs = if (snapshot.snapshotElapsedMs > 0L) snapshot.snapshotElapsedMs else now
        } else {
            isEstimatedClock = true
            if (trackChanged) {
                anchorPosMs = 0L
                anchorElapsedMs = now
            } else if (isPlaying && !snapshot.isPlaying) {
                // Transition Playing -> Paused: freeze accumulated position
                anchorPosMs = computeRawPositionMs(now)
                anchorElapsedMs = now
            } else if (!isPlaying && snapshot.isPlaying) {
                // Transition Paused -> Playing: resume from frozen anchor
                anchorElapsedMs = now
            }
        }

        lastTrackKey = newTrackKey
        isPlaying = snapshot.isPlaying

        if (isPlaying) {
            startTicking()
        } else {
            stopTicking()
        }
        emitNow()
    }

    fun computeEffectivePositionMs(nowElapsedMs: Long = clockMs()): Long {
        return (computeRawPositionMs(nowElapsedMs) + userOffsetMs).coerceAtLeast(0L)
    }

    private fun computeRawPositionMs(nowElapsedMs: Long): Long {
        return if (isPlaying) {
            (anchorPosMs + (nowElapsedMs - anchorElapsedMs).coerceAtLeast(0L)).coerceAtLeast(0L)
        } else {
            anchorPosMs.coerceAtLeast(0L)
        }
    }

    private fun startTicking() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive && isPlaying) {
                emitNow()
                delay(tickIntervalMs)
            }
        }
    }

    private fun stopTicking() {
        tickJob?.cancel()
        tickJob = null
    }

    private fun emitNow() {
        val effectivePos = computeEffectivePositionMs()
        val activeIdx = findActiveLineIndex(currentLines, effectivePos)
        _state.value = SyncClockState(
            currentPositionMs = effectivePos,
            activeLineIndex = activeIdx,
            userOffsetMs = userOffsetMs,
            isPlaying = isPlaying,
            isEstimatedClock = isEstimatedClock
        )
    }

    private fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timestampMs) return -1
        var low = 0
        var high = lines.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timestampMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}
