package app.shahrirosm.dashbox.feature.radio

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.SeekBar
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.shahrirosm.dashbox.core.model.FmBand
import app.shahrirosm.dashbox.core.model.FmRadioState
import app.shahrirosm.dashbox.feature.radio.databinding.FragmentFmRadioBinding
import kotlinx.coroutines.launch

class FmRadioFragment : Fragment() {

    private var _binding: FragmentFmRadioBinding? = null
    private val binding get() = _binding!!

    private lateinit var deps: RadioUiDependencies
    private var isDraggingDial = false
    private var savePresetMode = false
    private var currentBand = FmBand.FM1

    private val presetButtons: List<Button>
        get() = listOf(
            binding.btnPreset1,
            binding.btnPreset2,
            binding.btnPreset3,
            binding.btnPreset4,
            binding.btnPreset5,
            binding.btnPreset6
        )

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentFmRadioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        deps = (requireActivity().application as RadioUiDependenciesProvider).radioUiDependencies

        setupControls()
        observeState()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun setupControls() {
        binding.btnBandFm1.setOnClickListener { deps.fmRadioController.selectBand(FmBand.FM1) }
        binding.btnBandFm2.setOnClickListener { deps.fmRadioController.selectBand(FmBand.FM2) }
        binding.btnBandAm.setOnClickListener { deps.fmRadioController.selectBand(FmBand.AM) }

        binding.btnStepDown.setOnClickListener { deps.fmRadioController.stepDown() }
        binding.btnStepUp.setOnClickListener { deps.fmRadioController.stepUp() }
        binding.btnSeekDown.setOnClickListener { deps.fmRadioController.seekDown() }
        binding.btnSeekUp.setOnClickListener { deps.fmRadioController.seekUp() }

        binding.btnSavePresetMode.setOnClickListener {
            setSavePresetMode(!savePresetMode)
        }

        binding.btnOpenStockFm.setOnClickListener {
            if (!deps.fmRadioController.openStockFmApp()) {
                Toast.makeText(
                    requireContext(),
                    "No stock FM app detected on this device",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        binding.seekFrequencyDial.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                val freqKhz = currentBand.minKhz + (progress * currentBand.stepKhz)
                deps.fmRadioController.tuneKhz(freqKhz)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                isDraggingDial = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                isDraggingDial = false
            }
        })

        presetButtons.forEachIndexed { index, button ->
            button.setOnClickListener {
                if (savePresetMode) {
                    saveCurrentToSlot(index)
                    setSavePresetMode(false)
                } else {
                    val freq = deps.fmRadioController.presets.value.getOrNull(index) ?: return@setOnClickListener
                    deps.fmRadioController.tuneKhz(freq)
                }
            }
            // Long-press any preset slot anytime to save current frequency directly
            button.setOnLongClickListener {
                saveCurrentToSlot(index)
                setSavePresetMode(false)
                true
            }
        }
    }

    private fun saveCurrentToSlot(slotIndex: Int) {
        deps.fmRadioController.savePreset(slotIndex)
        Toast.makeText(
            requireContext(),
            "Saved ${deps.fmRadioController.state.value.formattedFrequency()} to P${slotIndex + 1}",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun setSavePresetMode(enabled: Boolean) {
        savePresetMode = enabled
        binding.btnSavePresetMode.text = if (enabled) "Cancel Save" else "+ Save Preset"
        binding.tvSavePresetHint.visibility = if (enabled) View.VISIBLE else View.GONE
        renderPresets(deps.fmRadioController.presets.value)
    }

    private fun observeState() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    deps.fmRadioController.state.collect { renderFmState(it) }
                }
                launch {
                    deps.fmRadioController.presets.collect { renderPresets(it) }
                }
            }
        }
    }

    private fun renderFmState(state: FmRadioState) {
        currentBand = state.band
        binding.tvFrequencyReadout.text = state.formattedFrequency()
        binding.tvRdsStation.text = state.rdsStationName ?: state.band.label
        binding.tvRdsRadioText.text =
            state.rdsRadioText ?: "Tap '+ Save Preset' or long-press any slot below to save"
        binding.tvFmModeStatus.text = state.statusDetail

        binding.btnStepDown.text = if (state.band == FmBand.AM) "-10" else "-0.1"
        binding.btnStepUp.text = if (state.band == FmBand.AM) "+10" else "+0.1"

        styleBandButton(binding.btnBandFm1, state.band == FmBand.FM1)
        styleBandButton(binding.btnBandFm2, state.band == FmBand.FM2)
        styleBandButton(binding.btnBandAm, state.band == FmBand.AM)

        val steps = (state.band.maxKhz - state.band.minKhz) / state.band.stepKhz
        binding.seekFrequencyDial.max = steps
        if (!isDraggingDial) {
            val progress = ((state.frequencyKhz - state.band.minKhz) / state.band.stepKhz).coerceIn(0, steps)
            binding.seekFrequencyDial.progress = progress
        }

        renderPresets(deps.fmRadioController.presets.value)
    }

    private fun renderPresets(freqs: List<Int>) {
        val ctx = requireContext()
        val activeFreq = deps.fmRadioController.state.value.frequencyKhz
        val isAm = currentBand == FmBand.AM
        presetButtons.forEachIndexed { index, button ->
            val freq = freqs.getOrNull(index) ?: return@forEachIndexed
            val label = if (isAm) "$freq" else "${freq / 1000}.${(freq % 1000) / 100}"

            if (savePresetMode) {
                button.text = "Save P${index + 1}\n$label"
                button.setBackgroundResource(R.drawable.bg_radio_soft_pill)
                button.setTextColor(ContextCompat.getColor(ctx, R.color.radio_accent_soft_text))
            } else {
                button.text = label
                val isSelected = freq == activeFreq
                button.setBackgroundResource(
                    if (isSelected) R.drawable.bg_radio_accent_button else R.drawable.bg_radio_button
                )
                button.setTextColor(
                    ContextCompat.getColor(
                        ctx,
                        if (isSelected) R.color.radio_accent_on else R.color.radio_text_primary
                    )
                )
            }
        }
    }

    private fun styleBandButton(button: Button, selected: Boolean) {
        val ctx = requireContext()
        if (selected) {
            button.setBackgroundResource(R.drawable.bg_radio_accent_button)
            button.setTextColor(ContextCompat.getColor(ctx, R.color.radio_accent_on))
        } else {
            button.setBackgroundColor(0x00000000)
            button.setTextColor(ContextCompat.getColor(ctx, R.color.radio_text_secondary))
        }
    }
}
