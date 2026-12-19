package app.shahrirosm.dashbox.core.media

import android.media.session.MediaController
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.McuProfile
import app.shahrirosm.dashbox.core.model.MediaCommand
import app.shahrirosm.dashbox.core.model.MediaMetadataProvider
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.lang.ref.WeakReference

/**
 * Process-local bridge connecting Android-instantiated services
 * (NotificationListenerService, AccessibilityService, BroadcastReceiver)
 * to the reactive MediaAggregator without static Context leaks.
 */
object MediaCaptureBus {

    private val _mediaSessionSnapshot = MutableStateFlow<PlaybackSnapshot?>(null)
    private val _mcuBroadcastSnapshot = MutableStateFlow<PlaybackSnapshot?>(null)
    private val _accessibilitySnapshot = MutableStateFlow<PlaybackSnapshot?>(null)
    private val _icyStreamSnapshot = MutableStateFlow<PlaybackSnapshot?>(null)

    @Volatile
    private var activeMediaControllerRef: WeakReference<MediaController>? = null

    @Volatile
    var activeMcuProfile: McuProfile? = null

    @Volatile
    var lastBroadcastDebug: String = "No MCU broadcasts received yet"

    @Volatile
    var activeSessionPackagesDebug: String = "None (check Notification Access)"

    val icyStreamProvider: MediaMetadataProvider = object : MediaMetadataProvider {
        override val tier: CaptureTier = CaptureTier.ICY_STREAM
        override val priority: Int = 90
        override val snapshot: StateFlow<PlaybackSnapshot?> = _icyStreamSnapshot.asStateFlow()
    }

    val mediaSessionProvider: MediaMetadataProvider = object : MediaMetadataProvider {
        override val tier: CaptureTier = CaptureTier.MEDIA_SESSION
        override val priority: Int = 80
        override val snapshot: StateFlow<PlaybackSnapshot?> = _mediaSessionSnapshot.asStateFlow()
    }

    val mcuBroadcastProvider: MediaMetadataProvider = object : MediaMetadataProvider {
        override val tier: CaptureTier = CaptureTier.MCU_BROADCAST
        override val priority: Int = 60
        override val snapshot: StateFlow<PlaybackSnapshot?> = _mcuBroadcastSnapshot.asStateFlow()
    }

    val accessibilityProvider: MediaMetadataProvider = object : MediaMetadataProvider {
        override val tier: CaptureTier = CaptureTier.ACCESSIBILITY
        override val priority: Int = 40
        override val snapshot: StateFlow<PlaybackSnapshot?> = _accessibilitySnapshot.asStateFlow()
    }

    fun publishMediaSession(snapshot: PlaybackSnapshot?, controller: MediaController? = null) {
        _mediaSessionSnapshot.value = snapshot
        if (controller != null) {
            activeMediaControllerRef = WeakReference(controller)
        } else if (snapshot == null) {
            activeMediaControllerRef = null
        }
    }

    fun publishMcuBroadcast(snapshot: PlaybackSnapshot?) {
        _mcuBroadcastSnapshot.value = snapshot
    }

    fun publishAccessibility(snapshot: PlaybackSnapshot?) {
        _accessibilitySnapshot.value = snapshot
    }

    fun publishIcyStream(snapshot: PlaybackSnapshot?) {
        _icyStreamSnapshot.value = snapshot
    }

    fun dispatchMediaSessionCommand(command: MediaCommand): Boolean {
        val controller = activeMediaControllerRef?.get() ?: return false
        val controls = controller.transportControls
        return when (command) {
            MediaCommand.PLAY_PAUSE -> {
                val state = controller.playbackState?.state
                if (state == android.media.session.PlaybackState.STATE_PLAYING) {
                    controls.pause()
                } else {
                    controls.play()
                }
                true
            }
            MediaCommand.NEXT -> {
                controls.skipToNext()
                true
            }
            MediaCommand.PREVIOUS -> {
                controls.skipToPrevious()
                true
            }
        }
    }
}
