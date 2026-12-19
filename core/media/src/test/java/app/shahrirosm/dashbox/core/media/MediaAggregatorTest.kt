package app.shahrirosm.dashbox.core.media

import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.MediaMetadataProvider
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MediaAggregatorTest {

    private class FakeProvider(
        override val tier: CaptureTier,
        override val priority: Int
    ) : MediaMetadataProvider {
        val state = MutableStateFlow<PlaybackSnapshot?>(null)
        override val snapshot: StateFlow<PlaybackSnapshot?> = state
    }

    @Test
    fun `higher priority playing provider wins over lower priority provider`() = runTest(UnconfinedTestDispatcher()) {
        val session = FakeProvider(CaptureTier.MEDIA_SESSION, priority = 80)
        val a11y = FakeProvider(CaptureTier.ACCESSIBILITY, priority = 40)

        val aggregator = MediaAggregator(listOf(a11y, session), backgroundScope)

        a11y.state.value = PlaybackSnapshot(
            source = AudioSource.BLUETOOTH_A2DP,
            track = TrackIdentity("A11y Song", "Artist"),
            isPlaying = true,
            captureTier = CaptureTier.ACCESSIBILITY
        )
        assertEquals(CaptureTier.ACCESSIBILITY, aggregator.activePlayback.value.captureTier)

        session.state.value = PlaybackSnapshot(
            source = AudioSource.BLUETOOTH_A2DP,
            track = TrackIdentity("Session Song", "Artist"),
            isPlaying = true,
            captureTier = CaptureTier.MEDIA_SESSION
        )
        assertEquals(CaptureTier.MEDIA_SESSION, aggregator.activePlayback.value.captureTier)
        assertEquals("Session Song", aggregator.activePlayback.value.track?.title)
    }
}
