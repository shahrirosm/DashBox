package app.shahrirosm.dashbox.feature.media

import android.Manifest
import android.app.Dialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.shahrirosm.dashbox.core.model.BtConnectionState
import app.shahrirosm.dashbox.core.model.BtDeviceInfo
import app.shahrirosm.dashbox.core.model.BtMode
import app.shahrirosm.dashbox.feature.media.databinding.DialogBluetoothManagerBinding
import kotlinx.coroutines.launch

/**
 * Full in-app Bluetooth Manager dialog:
 * - Toggle BT power ON/OFF
 * - View paired devices, Connect / Disconnect, and Forget/Unpair in-app
 * - Scan nearby Bluetooth devices and Pair in-app
 * - Includes Stock MCU BT fallback button for T3 P1 units without Android BT adapter
 */
class BluetoothManagerDialogFragment : DialogFragment() {

    private var _binding: DialogBluetoothManagerBinding? = null
    private val binding get() = _binding!!

    private lateinit var deps: MediaUiDependencies
    private var suppressSwitchCallback = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        deps.bluetoothBridge.refreshState()
        if (grants.values.all { it }) {
            deps.bluetoothBridge.startDiscovery()
        } else {
            Toast.makeText(
                requireContext(),
                "Bluetooth permission needed to scan nearby devices",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        deps = (requireActivity().application as MediaUiDependenciesProvider).mediaUiDependencies
        _binding = DialogBluetoothManagerBinding.inflate(LayoutInflater.from(requireContext()))

        setupControls()
        deps.bluetoothBridge.refreshState()

        val dialog = AlertDialog.Builder(requireContext())
            .setView(binding.root)
            .create()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                deps.bluetoothBridge.connectionState.collect { renderState(it) }
            }
        }

        return dialog
    }

    override fun onDestroyView() {
        deps.bluetoothBridge.stopDiscovery()
        _binding = null
        super.onDestroyView()
    }

    private fun setupControls() {
        binding.switchBtPower.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallback) return@setOnCheckedChangeListener
            if (!deps.bluetoothBridge.setBluetoothEnabled(isChecked)) {
                Toast.makeText(
                    requireContext(),
                    "Unable to toggle Bluetooth directly on this OS",
                    Toast.LENGTH_SHORT
                ).show()
                deps.bluetoothBridge.refreshState()
            }
        }

        binding.btnScanDevices.setOnClickListener {
            if (deps.bluetoothBridge.connectionState.value.mode == BtMode.MOCK) {
                deps.bluetoothBridge.startDiscovery()
                return@setOnClickListener
            }
            val missing = requiredScanPermissions().filter {
                ContextCompat.checkSelfPermission(requireContext(), it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isNotEmpty()) {
                permissionLauncher.launch(missing.toTypedArray())
            } else {
                deps.bluetoothBridge.startDiscovery()
            }
        }

        binding.btnOpenMcuBtFallback.setOnClickListener {
            deps.bluetoothBridge.openStockBtApp()
        }

        binding.btnCloseBtManager.setOnClickListener {
            dismiss()
        }
    }

    private fun renderState(state: BtConnectionState) {
        if (_binding == null) return

        suppressSwitchCallback = true
        binding.switchBtPower.isChecked = state.isAdapterEnabled
        binding.switchBtPower.isEnabled = state.isAdapterAvailable || state.mode == BtMode.MOCK
        suppressSwitchCallback = false

        binding.tvBtStatusDetail.text = state.statusDetail
        binding.btnScanDevices.text = if (state.isScanning) "Scanning..." else "Scan Nearby"
        binding.btnScanDevices.isEnabled = !state.isScanning && state.isAdapterEnabled

        renderDeviceList(
            container = binding.containerPairedDevices,
            devices = state.pairedDevices,
            isPairedList = true
        )
        binding.tvNoPairedDevices.visibility =
            if (state.pairedDevices.isEmpty()) View.VISIBLE else View.GONE

        renderDeviceList(
            container = binding.containerNearbyDevices,
            devices = state.discoveredDevices,
            isPairedList = false
        )
    }

    private fun renderDeviceList(
        container: android.widget.LinearLayout,
        devices: List<BtDeviceInfo>,
        isPairedList: Boolean
    ) {
        container.removeAllViews()
        val inflater = LayoutInflater.from(requireContext())

        for (device in devices) {
            val row = inflater.inflate(R.layout.item_bt_device, container, false)
            val tvName = row.findViewById<TextView>(R.id.tvBtDeviceName)
            val tvSub = row.findViewById<TextView>(R.id.tvBtDeviceSub)
            val btnPrimary = row.findViewById<Button>(R.id.btnBtPrimaryAction)
            val btnSecondary = row.findViewById<Button>(R.id.btnBtSecondaryAction)

            tvName.text = device.name
            tvSub.text = when {
                device.isConnected -> "Connected • ${device.address}"
                isPairedList -> "Paired • ${device.address}"
                else -> "Available • ${device.address}"
            }

            if (isPairedList) {
                btnPrimary.text = if (device.isConnected) "Disconnect" else "Connect"
                btnPrimary.setOnClickListener {
                    if (device.isConnected) {
                        deps.bluetoothBridge.disconnectDevice(device.address)
                    } else {
                        deps.bluetoothBridge.connectDevice(device.address)
                    }
                }
                btnSecondary.visibility = View.VISIBLE
                btnSecondary.text = "Forget"
                btnSecondary.setOnClickListener {
                    deps.bluetoothBridge.unpairDevice(device.address)
                }
            } else {
                btnPrimary.text = "Pair"
                btnPrimary.setOnClickListener {
                    deps.bluetoothBridge.pairDevice(device.address)
                }
                btnSecondary.visibility = View.GONE
            }

            container.addView(row)
        }
    }

    private fun requiredScanPermissions(): List<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
}
