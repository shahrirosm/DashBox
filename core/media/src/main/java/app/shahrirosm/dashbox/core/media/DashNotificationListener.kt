package app.shahrirosm.dashbox.core.media

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity

/**
 * Tier 1 Media Capture:
 * 1. Observes active Android MediaSessions via MediaSessionManager.
 * 2. Falls back to MediaStyle notification extras if a player doesn't publish a session.
 *
 * Phase 3 extension point: Waze / Google Maps navigation notifications can be parsed
 * right inside [onNotificationPosted] without adding a second NotificationListenerService.
 */
class DashNotificationListener : NotificationListenerService() {

    private var sessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachBestController(controllers.orEmpty())
        }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            emitFromController(activeController)
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            emitFromController(activeController)
        }

        override fun onSessionDestroyed() {
            detachActiveController()
            refreshActiveSessions()
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        sessionManager = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        val component = ComponentName(this, DashNotificationListener::class.java)
        try {
            sessionManager?.addOnActiveSessionsChangedListener(sessionsChangedListener, component)
            refreshActiveSessions()
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; ignore safely
        }
    }

    override fun onListenerDisconnected() {
        detachActiveController()
        try {
            sessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        MediaCaptureBus.publishMediaSession(null, null)
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        // Only use notification fallback if no active MediaController is already streaming metadata
        if (activeController != null) return

        val extras = notification.extras ?: return
        val isMediaStyle = extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            notification.category == Notification.CATEGORY_TRANSPORT
        if (!isMediaStyle) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val artist = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank()) return

        val snapshot = PlaybackSnapshot(
            source = guessAudioSource(sbn.packageName),
            track = TrackIdentity(
                title = title,
                artist = artist,
                album = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim(),
                durationMs = 0L
            ),
            isPlaying = true,
            reportedPositionMs = -1L,
            snapshotElapsedMs = SystemClock.elapsedRealtime(),
            captureTier = CaptureTier.NOTIFICATION,
            sourcePackage = sbn.packageName
        )
        MediaCaptureBus.publishMediaSession(snapshot, null)
    }

    private fun refreshActiveSessions() {
        val component = ComponentName(this, DashNotificationListener::class.java)
        val controllers = try {
            sessionManager?.getActiveSessions(component).orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        attachBestController(controllers)
    }

    private fun attachBestController(controllers: List<MediaController>) {
        MediaCaptureBus.activeSessionPackagesDebug = if (controllers.isEmpty()) {
            "Connected, 0 active MediaSessions"
        } else {
            controllers.joinToString(", ") { "${it.packageName} (state=${it.playbackState?.state})" }
        }
        val preferred = controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING
        } ?: controllers.firstOrNull {
            it.metadata != null
        }

        if (preferred?.sessionToken == activeController?.sessionToken) {
            emitFromController(activeController)
            return
        }

        detachActiveController()
        activeController = preferred
        preferred?.registerCallback(controllerCallback)
        emitFromController(preferred)
    }

    private fun detachActiveController() {
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
        }
        activeController = null
    }

    private fun emitFromController(controller: MediaController?) {
        if (controller == null) {
            MediaCaptureBus.publishMediaSession(null, null)
            return
        }
        val metadata = controller.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
            ?: ""
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM)
        val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.coerceAtLeast(0L) ?: 0L

        val playbackState = controller.playbackState
        val isPlaying = playbackState?.state == PlaybackState.STATE_PLAYING
        val reportedPos = playbackState?.position?.takeIf { it >= 0L } ?: -1L
        val elapsedAtSnapshot = playbackState?.lastPositionUpdateTime?.takeIf { it > 0L }
            ?: SystemClock.elapsedRealtime()

        val track = if (title.isNotBlank()) {
            TrackIdentity(title = title.trim(), artist = artist.trim(), album = album?.trim(), durationMs = duration)
        } else {
            null
        }

        MediaCaptureBus.publishMediaSession(
            snapshot = PlaybackSnapshot(
                source = guessAudioSource(controller.packageName),
                track = track,
                isPlaying = isPlaying,
                reportedPositionMs = reportedPos,
                snapshotElapsedMs = elapsedAtSnapshot,
                captureTier = CaptureTier.MEDIA_SESSION,
                sourcePackage = controller.packageName
            ),
            controller = controller
        )
    }

    private fun guessAudioSource(packageName: String?): AudioSource {
        val pkg = packageName?.lowercase().orEmpty()
        return when {
            pkg.contains("bt") || pkg.contains("blue") || pkg.contains("goc") || pkg.contains("avrcp") ->
                AudioSource.BLUETOOTH_A2DP
            else -> AudioSource.LOCAL
        }
    }
}
