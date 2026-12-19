package app.shahrirosm.dashbox.core.media

import app.shahrirosm.dashbox.core.model.MediaMetadataProvider
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * Merges all registered [MediaMetadataProvider] tiers by priority into one clean [PlaybackSnapshot].
 * Phase 2 Internet Radio ICY stream provider plugs in here with zero UI changes.
 */
class MediaAggregator(
    providers: List<MediaMetadataProvider>,
    scope: CoroutineScope
) {
    private val sortedProviders = providers.sortedByDescending { it.priority }

    val activePlayback: StateFlow<PlaybackSnapshot> = combine(
        sortedProviders.map { it.snapshot }
    ) { snapshots ->
        // First priority: highest-priority provider currently playing a valid track
        snapshots.firstOrNull { it != null && it.isPlaying && it.track?.isValid == true }
            // Second priority: highest-priority provider with a valid paused track
            ?: snapshots.firstOrNull { it != null && it.track?.isValid == true }
            ?: PlaybackSnapshot.EMPTY
    }.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = PlaybackSnapshot.EMPTY
    )
}
