package app.shahrirosm.dashbox.core.media

import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.LyricLine
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LyricsSyncEngineTest {

    @Test
    fun `local stopwatch advances when AVRCP omits position and freezes on pause`() {
        var fakeClock = 1_000L
        val scope = TestScope(StandardTestDispatcher())
        val engine = LyricsSyncEngine(scope = scope, clockMs = { fakeClock })

        engine.setLyrics(
            listOf(
                LyricLine(0L, "Intro"),
                LyricLine(5_000L, "Verse 1"),
                LyricLine(10_000L, "Chorus")
            )
        )

        val track = TrackIdentity("The Chain", "Fleetwood Mac")
        engine.onPlaybackSnapshot(
            PlaybackSnapshot(
                source = AudioSource.BLUETOOTH_A2DP,
                track = track,
                isPlaying = true,
                reportedPositionMs = -1L,
                snapshotElapsedMs = fakeClock,
                captureTier = CaptureTier.MCU_BROADCAST
            )
        )

        fakeClock += 6_000L
        assertEquals(6_000L, engine.computeEffectivePositionMs())

        // Pause freezes at 6s
        engine.onPlaybackSnapshot(
            PlaybackSnapshot(
                source = AudioSource.BLUETOOTH_A2DP,
                track = track,
                isPlaying = false,
                reportedPositionMs = -1L,
                snapshotElapsedMs = fakeClock,
                captureTier = CaptureTier.MCU_BROADCAST
            )
        )
        fakeClock += 10_000L
        assertEquals(6_000L, engine.computeEffectivePositionMs())
        assertEquals(1, engine.state.value.activeLineIndex)
    }

    @Test
    fun `manual offset nudge and tap-to-seek update active line immediately`() {
        var fakeClock = 5_000L
        val scope = TestScope(StandardTestDispatcher())
        val engine = LyricsSyncEngine(scope = scope, clockMs = { fakeClock })

        engine.setLyrics(
            listOf(
                LyricLine(1_000L, "Line A"),
                LyricLine(5_000L, "Line B"),
                LyricLine(12_000L, "Line C")
            )
        )

        engine.onPlaybackSnapshot(
            PlaybackSnapshot(
                source = AudioSource.BLUETOOTH_A2DP,
                track = TrackIdentity("Song", "Artist"),
                isPlaying = false,
                reportedPositionMs = 4_800L,
                snapshotElapsedMs = fakeClock
            )
        )
        assertEquals(0, engine.state.value.activeLineIndex)

        // +0.5s nudge crosses 5.0s -> Line B
        engine.nudgeOffsetMs(500L)
        assertEquals(5_300L, engine.state.value.currentPositionMs)
        assertEquals(1, engine.state.value.activeLineIndex)

        // Tap Line C at 12.0s -> jumps immediately
        engine.seekToTimestampMs(12_000L)
        assertEquals(12_000L, engine.state.value.currentPositionMs)
        assertEquals(2, engine.state.value.activeLineIndex)
    }
}
