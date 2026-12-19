package app.shahrirosm.dashbox.feature.radio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import app.shahrirosm.dashbox.core.model.InternetRadioState
import app.shahrirosm.dashbox.feature.radio.databinding.FragmentInternetRadioBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class InternetRadioFragment : Fragment() {

    private var _binding: FragmentInternetRadioBinding? = null
    private val binding get() = _binding!!

    private lateinit var deps: RadioUiDependencies
    private lateinit var adapter: RadioStationAdapter
    private var fetchJob: Job? = null
    private var selectedTag: String? = null // null = Malaysia (MY) default

    private val genreButtons: List<Pair<Button, String?>>
        get() = listOf(
            binding.btnGenreMalaysia to null,
            binding.btnGenrePop to "pop",
            binding.btnGenreRock to "rock",
            binding.btnGenreChill to "chill",
            binding.btnGenreJazz to "jazz",
            binding.btnGenre80s to "80s"
        )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInternetRadioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        deps = (requireActivity().application as RadioUiDependenciesProvider).radioUiDependencies

        setupList()
        setupControls()
        observePlayerState()
        loadStations(tag = null)
    }

    override fun onDestroyView() {
        fetchJob?.cancel()
        _binding = null
        super.onDestroyView()
    }

    private fun setupList() {
        adapter = RadioStationAdapter { station ->
            deps.internetRadioPlayer.playStation(station)
        }
        binding.rvStations.apply {
            layoutManager = GridLayoutManager(requireContext(), 2)
            adapter = this@InternetRadioFragment.adapter
            itemAnimator = null
        }
    }

    private fun setupControls() {
        genreButtons.forEach { (button, tag) ->
            button.setOnClickListener {
                selectedTag = tag
                updateGenreChipStyles()
                loadStations(tag)
            }
        }

        binding.btnStreamPlayPause.setOnClickListener {
            deps.internetRadioPlayer.togglePlayPause()
        }

        binding.btnStreamStop.setOnClickListener {
            deps.internetRadioPlayer.stop()
        }

        binding.btnViewStreamLyrics.setOnClickListener {
            deps.navigateToMediaLyricsTab()
        }
    }

    private fun loadStations(tag: String?) {
        fetchJob?.cancel()
        binding.rvStations.visibility = View.GONE
        binding.tvRadioListStatus.visibility = View.VISIBLE
        binding.tvRadioListStatus.text = if (tag == null) {
            "Loading Malaysia stations..."
        } else {
            "Loading $tag stations..."
        }

        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val stations = deps.radioBrowserClient.fetchStations(
                    countryCode = if (tag == null) "MY" else null,
                    tag = tag,
                    limit = 30
                )
                if (stations.isEmpty()) {
                    binding.tvRadioListStatus.text = "No HTTPS stations found for ${tag ?: "Malaysia"}."
                } else {
                    adapter.submitList(stations)
                    binding.tvRadioListStatus.visibility = View.GONE
                    binding.rvStations.visibility = View.VISIBLE
                }
            } catch (e: Exception) {
                binding.tvRadioListStatus.text = "Radio Browser unavailable: ${e.message ?: "offline"}"
            }
        }
    }

    private fun observePlayerState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                deps.internetRadioPlayer.state.collect { renderPlayerState(it) }
            }
        }
    }

    private fun renderPlayerState(state: InternetRadioState) {
        val station = state.currentStation
        adapter.setPlayingStationId(if (state.isPlaying || state.isBuffering) station?.id else null)

        if (station == null) {
            binding.tvNowPlayingStation.text = "Select a Malaysia station to stream"
            binding.tvNowPlayingIcy.text = "Live ICY song titles feed directly into LRCLIB Lyrics"
            binding.btnStreamPlayPause.text = "Play"
            binding.btnViewStreamLyrics.visibility = View.GONE
            return
        }

        binding.tvNowPlayingStation.text = station.name
        binding.tvNowPlayingIcy.text = when {
            state.errorMessage != null -> state.errorMessage
            state.isBuffering -> "Buffering stream..."
            !state.icyRawTitle.isNullOrBlank() -> "♪ ${state.icyRawTitle}"
            state.isPlaying -> "Playing live stream (waiting for ICY track title...)"
            else -> "Paused"
        }

        binding.btnStreamPlayPause.text = when {
            state.isBuffering -> "..."
            state.isPlaying -> "Pause"
            else -> "Play"
        }

        val hasParsedSong = IcyMetadataParser.parse(state.icyRawTitle, station.name) != null
        binding.btnViewStreamLyrics.visibility = if (hasParsedSong) View.VISIBLE else View.GONE
    }

    private fun updateGenreChipStyles() {
        val ctx = requireContext()
        genreButtons.forEach { (button, tag) ->
            val selected = tag == selectedTag
            button.setBackgroundResource(
                if (selected) R.drawable.bg_radio_accent_button else R.drawable.bg_radio_button
            )
            button.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (selected) R.color.radio_accent_on else R.color.radio_text_primary
                )
            )
        }
    }
}
