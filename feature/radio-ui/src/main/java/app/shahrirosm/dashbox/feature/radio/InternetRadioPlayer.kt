package app.shahrirosm.dashbox.feature.radio

import android.content.Context
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.metadata.icy.IcyInfo
import app.shahrirosm.dashbox.core.media.MediaCaptureBus
import app.shahrirosm.dashbox.core.model.AudioSource
import app.shahrirosm.dashbox.core.model.CaptureTier
import app.shahrirosm.dashbox.core.model.InternetRadioState
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.RadioStation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient

/**
 * Lightweight lazy-initialized Media3 ExoPlayer stream player for Internet Radio.
 * - Uses 0 MB RAM until a station is actually played.
 * - Extracts live Shoutcast/Icecast ICY StreamTitle metadata and publishes it to
 *   [MediaCaptureBus.publishIcyStream] so Phase 1's LRCLIB lyrics engine syncs live radio songs.
 */
class InternetRadioPlayer(
    context: Context,
    private val httpClient: OkHttpClient
) {
    private val appContext = context.applicationContext
    private var exoPlayer: ExoPlayer? = null

    private val _state = MutableStateFlow(InternetRadioState())
    val state: StateFlow<InternetRadioState> = _state.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            val playing = exoPlayer?.isPlaying == true
            _state.value = _state.value.copy(
                isBuffering = buffering,
                isPlaying = playing,
                errorMessage = if (playbackState == Player.STATE_READY) null else _state.value.errorMessage
            )
            publishCurrentIcyToLyrics()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.value = _state.value.copy(isPlaying = isPlaying)
            publishCurrentIcyToLyrics()
        }

        @OptIn(UnstableApi::class)
        override fun onMetadata(metadata: Metadata) {
            for (i in 0 until metadata.length()) {
                val entry = metadata.get(i)
                if (entry is IcyInfo && !entry.title.isNullOrBlank()) {
                    onRawIcyTitleReceived(entry.title)
                    return
                }
            }
        }

        override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
            val title = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() } ?: return
            onRawIcyTitleReceived(title)
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(
                isBuffering = false,
                isPlaying = false,
                errorMessage = "Stream error: ${error.errorCodeName}"
            )
            MediaCaptureBus.publishIcyStream(null)
        }
    }

    @OptIn(UnstableApi::class)
    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        return ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also {
                it.addListener(playerListener)
                exoPlayer = it
            }
    }

    fun playStation(station: RadioStation) {
        val player = ensurePlayer()
        _state.value = InternetRadioState(
            currentStation = station,
            isBuffering = true,
            isPlaying = false,
            icyRawTitle = null,
            errorMessage = null
        )
        MediaCaptureBus.publishIcyStream(null)

        player.setMediaItem(MediaItem.fromUri(station.streamUrl))
        player.prepare()
        player.playWhenReady = true
    }

    fun togglePlayPause() {
        val player = exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            player.play()
        }
    }

    fun stop() {
        exoPlayer?.stop()
        _state.value = InternetRadioState()
        MediaCaptureBus.publishIcyStream(null)
    }

    fun release() {
        MediaCaptureBus.publishIcyStream(null)
        exoPlayer?.removeListener(playerListener)
        exoPlayer?.release()
        exoPlayer = null
    }

    private fun onRawIcyTitleReceived(rawTitle: String?) {
        val cleaned = rawTitle?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (cleaned == _state.value.icyRawTitle) return
        _state.value = _state.value.copy(icyRawTitle = cleaned)
        publishCurrentIcyToLyrics()
    }

    private fun publishCurrentIcyToLyrics() {
        val current = _state.value
        val station = current.currentStation
        val parsedTrack = IcyMetadataParser.parse(current.icyRawTitle, station?.name)
        if (station == null || parsedTrack == null) {
            if (!current.isPlaying) MediaCaptureBus.publishIcyStream(null)
            return
        }

        MediaCaptureBus.publishIcyStream(
            PlaybackSnapshot(
                source = AudioSource.INTERNET_RADIO,
                track = parsedTrack,
                isPlaying = current.isPlaying,
                reportedPositionMs = -1L,
                snapshotElapsedMs = SystemClock.elapsedRealtime(),
                captureTier = CaptureTier.ICY_STREAM,
                sourcePackage = "dashbox.internet_radio"
            )
        )
    }
}
