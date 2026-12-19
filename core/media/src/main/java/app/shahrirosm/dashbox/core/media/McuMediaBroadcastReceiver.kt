package app.shahrirosm.dashbox.core.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.McuProfile
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.TrackIdentity

/**
 * Tier 2 Media Capture:
 * Dynamically listens for vendor MCU Bluetooth metadata broadcasts discovered via ADB
 * (e.g. com.android.music.metachanged, com.tw.bt.*, com.xyauto.*, com.goc.*).
 */
class McuMediaBroadcastReceiver(
    private val profileProvider: () -> McuProfile
) : BroadcastReceiver() {

    private var isRegistered = false

    fun register(context: Context, extraActions: List<String> = emptyList()) {
        val actions = (profileProvider().mediaBroadcastActions + extraActions).distinct()
        if (actions.isEmpty()) return
        unregister(context)

        val filter = IntentFilter().apply {
            actions.forEach { addAction(it) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(this, filter)
        }
        isRegistered = true
    }

    fun unregister(context: Context) {
        if (!isRegistered) return
        try {
            context.unregisterReceiver(this)
        } catch (_: IllegalArgumentException) {
        }
        isRegistered = false
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action ?: return
        val extras = intent.extras
        val keysSummary = extras?.keySet()?.joinToString(", ") { k ->
            @Suppress("DEPRECATION")
            "$k=${extras.get(k)}"
        } ?: "(no extras)"
        MediaCaptureBus.lastBroadcastDebug = "$action\n$keysSummary"

        if (extras == null) return
        val profile = profileProvider()

        val title = profile.titleExtraKeys.firstNotNullOfOrNull { key ->
            extras.getString(key)?.takeIf { it.isNotBlank() }
        } ?: extras.getString("id3_name")?.takeIf { it.isNotBlank() }
            ?: extras.getString("song_name")?.takeIf { it.isNotBlank() }
            ?: return

        val artist = profile.artistExtraKeys.firstNotNullOfOrNull { key ->
            extras.getString(key)?.takeIf { it.isNotBlank() }
        } ?: extras.getString("id3_artist")?.takeIf { it.isNotBlank() }
            ?: extras.getString("artist_name")?.takeIf { it.isNotBlank() }
            ?: ""

        val album = profile.albumExtraKeys.firstNotNullOfOrNull { key ->
            extras.getString(key)?.takeIf { it.isNotBlank() }
        }

        val durationMs = profile.durationExtraKeys.firstNotNullOfOrNull { key ->
            when (val raw = extras.get(key)) {
                is Long -> raw
                is Int -> raw.toLong()
                else -> null
            }
        }?.coerceAtLeast(0L) ?: 0L

        val isPlaying = profile.playingExtraKeys.firstNotNullOfOrNull { key ->
            when (val raw = extras.get(key)) {
                is Boolean -> raw
                is Int -> raw == 1 || raw == 3
                is String -> raw.equals("true", ignoreCase = true) || raw.equals("playing", ignoreCase = true)
                else -> null
            }
        } ?: true

        MediaCaptureBus.publishMcuBroadcast(
            PlaybackSnapshot(
                source = AudioSource.BLUETOOTH_A2DP,
                track = TrackIdentity(
                    title = title.trim(),
                    artist = artist.trim(),
                    album = album?.trim(),
                    durationMs = durationMs
                ),
                isPlaying = isPlaying,
                reportedPositionMs = -1L,
                snapshotElapsedMs = SystemClock.elapsedRealtime(),
                captureTier = CaptureTier.MCU_BROADCAST,
                sourcePackage = profile.stockBtPackage
            )
        )
    }
}
