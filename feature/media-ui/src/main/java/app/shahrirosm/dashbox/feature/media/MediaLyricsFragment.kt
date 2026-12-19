package app.shahrirosm.dashbox.feature.media

import android.content.Context
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import app.shahrirosm.dashbox.core.model.LyricsLoadState
import app.shahrirosm.dashbox.core.model.MediaCommand
import app.shahrirosm.dashbox.core.model.PlaybackSnapshot
import app.shahrirosm.dashbox.core.model.SyncClockState
import app.shahrirosm.dashbox.core.model.TrackIdentity
import app.shahrirosm.dashbox.feature.media.databinding.FragmentMediaLyricsBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

class MediaLyricsFragment : Fragment() {

    private var _binding: FragmentMediaLyricsBinding? = null
    private val binding get() = _binding!!

    private lateinit var deps: MediaUiDependencies
    private lateinit var lyricsAdapter: LyricsAdapter
    private lateinit var layoutManager: LinearLayoutManager

    private var lastLoadedTrackKey: String? = null
    private var currentTrack: TrackIdentity? = null
    private var lyricsFetchJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentMediaLyricsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        deps = (requireActivity().application as MediaUiDependenciesProvider).mediaUiDependencies

        setupRecyclerView()
        setupControls()
        observeStreams()
    }

    override fun onDestroyView() {
        lyricsFetchJob?.cancel()
        _binding = null
        super.onDestroyView()
    }

    private fun setupRecyclerView() {
        lyricsAdapter = LyricsAdapter { line ->
            deps.lyricsSyncEngine.seekToTimestampMs(line.timestampMs)
        }
        layoutManager = LinearLayoutManager(requireContext())
        binding.rvSyncedLyrics.apply {
            adapter = lyricsAdapter
            layoutManager = this@MediaLyricsFragment.layoutManager
            itemAnimator = null
            setHasFixedSize(false)
        }
    }

    private fun setupControls() {
        binding.btnPrev.setOnClickListener {
            deps.bluetoothBridge.sendMediaCommand(MediaCommand.PREVIOUS)
        }
        binding.btnPlayPause.setOnClickListener {
            deps.bluetoothBridge.sendMediaCommand(MediaCommand.PLAY_PAUSE)
        }
        binding.btnNext.setOnClickListener {
            deps.bluetoothBridge.sendMediaCommand(MediaCommand.NEXT)
        }
        binding.btnOffsetMinus.setOnClickListener {
            val updated = deps.lyricsSyncEngine.nudgeOffsetMs(-500L)
            persistOffsetForCurrentTrack(updated)
        }
        binding.btnOffsetPlus.setOnClickListener {
            val updated = deps.lyricsSyncEngine.nudgeOffsetMs(500L)
            persistOffsetForCurrentTrack(updated)
        }
        binding.btnOffsetReset.setOnClickListener {
            val updated = deps.lyricsSyncEngine.resetOffset()
            persistOffsetForCurrentTrack(updated)
        }
        binding.btnRestartTimer.setOnClickListener {
            deps.lyricsSyncEngine.seekToTimestampMs(0L)
        }
        binding.btnRetryLyrics.setOnClickListener {
            currentTrack?.let { fetchLyricsForTrack(it, forceRefresh = true) }
        }
    }

    private fun observeStreams() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    deps.mediaAggregator.activePlayback.collect { onPlaybackUpdated(it) }
                }
                launch {
                    deps.lyricsSyncEngine.state.collect { renderSyncClock(it) }
                }
            }
        }
    }

    private fun onPlaybackUpdated(snapshot: PlaybackSnapshot) {
        deps.lyricsSyncEngine.onPlaybackSnapshot(snapshot)

        binding.tvCaptureTier.text = snapshot.captureTier.label
        binding.btnPlayPause.setImageResource(
            if (snapshot.isPlaying) R.drawable.ic_dash_pause else R.drawable.ic_dash_play
        )

        val track = snapshot.track
        currentTrack = track
        if (track == null || !track.isValid) {
            binding.tvTrackTitle.text = "Waiting for Audio..."
            binding.tvTrackArtist.text = "Play music or enable Mock in ⚙"
            lastLoadedTrackKey = null
            deps.lyricsSyncEngine.setLyrics(emptyList())
            showStatus("No Active Track", "Start music over Bluetooth, Web Radio, or enable Mock in ⚙ Settings.", showRetry = false)
            return
        }

        binding.tvTrackTitle.text = track.title
        binding.tvTrackArtist.text = track.artist.ifBlank { "Unknown Artist" }

        if (track.cacheKey != lastLoadedTrackKey) {
            lastLoadedTrackKey = track.cacheKey
            fetchLyricsForTrack(track, forceRefresh = false)
        }
    }

    private fun fetchLyricsForTrack(track: TrackIdentity, forceRefresh: Boolean) {
        lyricsFetchJob?.cancel()
        deps.lyricsSyncEngine.setLyrics(emptyList())
        showStatus("Loading Lyrics...", "${track.title} — ${track.artist}", showRetry = false)

        lyricsFetchJob = viewLifecycleOwner.lifecycleScope.launch {
            val savedOffset = deps.lyricsRepository.getSavedOffsetMs(track.cacheKey)
                ?: deps.mcuSettingsStore.defaultBtOffsetMs
            deps.lyricsSyncEngine.setOffsetMs(savedOffset)

            when (val result = deps.lyricsRepository.loadLyrics(track, forceRefresh)) {
                is LyricsLoadState.Loaded -> {
                    val doc = result.document
                    // Auto-heal truncated Topway BT titles (e.g. "tukmu" -> "Lagu Untukmu") using LRCLIB's clean metadata
                    if (doc.trackName.isNotBlank()) binding.tvTrackTitle.text = doc.trackName
                    if (doc.artistName.isNotBlank()) binding.tvTrackArtist.text = doc.artistName
                    if (doc.hasSyncedLyrics) {
                        deps.lyricsSyncEngine.setLyrics(doc.syncedLines)
                        lyricsAdapter.submitLines(doc.syncedLines)
                        showSyncedLyrics()
                    } else if (doc.hasPlainLyrics) {
                        binding.tvPlainLyrics.text = doc.plainLyrics
                        showPlainLyrics()
                    } else {
                        showStatus("No Lyrics Found", "LRCLIB has no lyrics for this track.", showRetry = true)
                    }
                }
                is LyricsLoadState.Instrumental -> {
                    showStatus("♪ Instrumental Track ♪", "${track.title} — ${track.artist}", showRetry = false)
                }
                is LyricsLoadState.NotFound -> {
                    showStatus("Lyrics Not Found", "No LRCLIB match for \"${track.title}\".", showRetry = true)
                }
                is LyricsLoadState.Error -> {
                    showStatus("Offline / Network Error", result.message, showRetry = true)
                }
                is LyricsLoadState.Idle, is LyricsLoadState.Loading -> Unit
            }
        }
    }

    private fun renderSyncClock(clock: SyncClockState) {
        val totalSec = (clock.currentPositionMs / 1000L).coerceAtLeast(0L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        val suffix = if (clock.isEstimatedClock) " EST" else ""
        binding.tvClockPosition.text = String.format(Locale.US, "%02d:%02d%s", min, sec, suffix)

        val offsetSec = clock.userOffsetMs / 1000.0
        binding.btnOffsetReset.text = String.format(Locale.US, "%+.1fs", offsetSec)

        if (clock.activeLineIndex >= 0) {
            val changed = lyricsAdapter.setActiveIndex(clock.activeLineIndex)
            if (changed) {
                smoothScrollToCenter(clock.activeLineIndex)
            }
        }
    }

    private fun smoothScrollToCenter(position: Int) {
        val rv = binding.rvSyncedLyrics
        if (rv.visibility != View.VISIBLE || position < 0 || position >= lyricsAdapter.itemCount) return
        val scroller = CenterSmoothScroller(rv.context).apply {
            targetPosition = position
        }
        layoutManager.startSmoothScroll(scroller)
    }

    private fun persistOffsetForCurrentTrack(offsetMs: Long) {
        val key = currentTrack?.cacheKey ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            deps.lyricsRepository.saveTrackOffsetMs(key, offsetMs)
        }
    }

    private fun showSyncedLyrics() {
        binding.rvSyncedLyrics.visibility = View.VISIBLE
        binding.svPlainLyrics.visibility = View.GONE
        binding.statusOverlay.visibility = View.GONE
    }

    private fun showPlainLyrics() {
        binding.rvSyncedLyrics.visibility = View.GONE
        binding.svPlainLyrics.visibility = View.VISIBLE
        binding.statusOverlay.visibility = View.GONE
    }

    private fun showStatus(title: String, subtitle: String, showRetry: Boolean) {
        binding.rvSyncedLyrics.visibility = View.GONE
        binding.svPlainLyrics.visibility = View.GONE
        binding.statusOverlay.visibility = View.VISIBLE
        binding.tvStatusTitle.text = title
        binding.tvStatusSubtitle.text = subtitle
        binding.btnRetryLyrics.visibility = if (showRetry) View.VISIBLE else View.GONE
    }

    private class CenterSmoothScroller(context: Context) : LinearSmoothScroller(context) {
        override fun calculateDtToFit(
            viewStart: Int,
            viewEnd: Int,
            boxStart: Int,
            boxEnd: Int,
            snapPreference: Int
        ): Int {
            return (boxStart + (boxEnd - boxStart) / 2) - (viewStart + (viewEnd - viewStart) / 2)
        }

        override fun calculateSpeedPerPixel(displayMetrics: DisplayMetrics): Float {
            return 90f / displayMetrics.densityDpi
        }
    }
}
