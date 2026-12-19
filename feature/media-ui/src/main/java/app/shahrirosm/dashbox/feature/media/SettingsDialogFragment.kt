package app.shahrirosm.dashbox.feature.media

import android.app.Dialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import app.shahrirosm.dashbox.feature.media.databinding.DialogSettingsBinding
import kotlinx.coroutines.launch

class SettingsDialogFragment : DialogFragment() {

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val deps = (requireActivity().application as MediaUiDependenciesProvider).mediaUiDependencies
        val binding = DialogSettingsBinding.inflate(LayoutInflater.from(requireContext()))

        binding.switchMockMode.isChecked = deps.mockMediaProvider.enabled.value
        binding.switchSimulateNoAvrcpPos.isChecked = deps.mockMediaProvider.simulateMissingAvrcpPosition.value
        binding.etCustomBtPackage.setText(deps.mcuSettingsStore.customStockBtPackage.orEmpty())

        binding.switchMockMode.setOnCheckedChangeListener { _, isChecked ->
            deps.mcuSettingsStore.mockModeEnabled = isChecked
            deps.mockMediaProvider.setEnabled(isChecked)
            deps.bluetoothBridge.refreshState()
        }

        binding.switchSimulateNoAvrcpPos.setOnCheckedChangeListener { _, isChecked ->
            deps.mockMediaProvider.setSimulateMissingAvrcpPosition(isChecked)
        }

        binding.btnDemoTrack1.setOnClickListener {
            deps.mockMediaProvider.setEnabled(true)
            binding.switchMockMode.isChecked = true
            deps.mockMediaProvider.selectTrack(0)
            dismiss()
        }

        binding.btnDemoTrack2.setOnClickListener {
            deps.mockMediaProvider.setEnabled(true)
            binding.switchMockMode.isChecked = true
            deps.mockMediaProvider.selectTrack(1)
            dismiss()
        }

        binding.btnDemoTrack3.setOnClickListener {
            deps.mockMediaProvider.setEnabled(true)
            binding.switchMockMode.isChecked = true
            deps.mockMediaProvider.selectTrack(2)
            dismiss()
        }

        binding.btnManageBluetooth.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            BluetoothManagerDialogFragment().show(fm, "dashbox_bt_manager")
        }

        binding.btnHardwareInspector.setOnClickListener {
            val fm = parentFragmentManager
            dismiss()
            HeadUnitInspectorDialogFragment().show(fm, "dashbox_inspector")
        }

        binding.btnNotifAccess.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(requireContext(), "Notification Access unavailable", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnA11yAccess.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(requireContext(), "Accessibility Settings unavailable", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnClearCache.setOnClickListener {
            lifecycleScope.launch {
                deps.lyricsRepository.clearCache()
                Toast.makeText(requireContext(), "Lyrics cache cleared", Toast.LENGTH_SHORT).show()
            }
        }

        binding.btnSaveClose.setOnClickListener {
            deps.mcuSettingsStore.customStockBtPackage = binding.etCustomBtPackage.text?.toString()
            deps.reloadMcuProfile()
            dismiss()
        }

        return AlertDialog.Builder(requireContext())
            .setView(binding.root)
            .create()
    }
}
