package app.shahrirosm.dashbox.feature.dashboard

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.shahrirosm.dashbox.core.model.GpsTelemetry
import app.shahrirosm.dashbox.core.model.ObdSnapshot
import app.shahrirosm.dashbox.feature.dashboard.databinding.FragmentDashboardLeftBinding
import kotlinx.coroutines.launch
import java.util.Locale

class DashboardLeftFragment : Fragment() {

    private var _binding: FragmentDashboardLeftBinding? = null
    private val binding get() = _binding!!

    private lateinit var deps: DashboardUiDependencies

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            deps.gpsSpeedTracker.start()
        } else {
            binding.tvGpsStatusPill.text = "Tap for GPS"
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentDashboardLeftBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        deps = (requireActivity().application as DashboardUiDependenciesProvider).dashboardUiDependencies

        setupControls()
        observeTelemetry()
        refreshWeather(force = false)

        if (deps.gpsSpeedTracker.hasLocationPermission()) {
            deps.gpsSpeedTracker.start()
        } else {
            binding.tvGpsStatusPill.text = "Tap for GPS"
        }
    }

    override fun onStart() {
        super.onStart()
        if (deps.gpsSpeedTracker.hasLocationPermission()) {
            deps.gpsSpeedTracker.start()
        }
    }

    override fun onStop() {
        deps.gpsSpeedTracker.stop()
        super.onStop()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun setupControls() {
        binding.cardClockWeather.setOnClickListener {
            refreshWeather(force = true)
        }

        binding.tvGpsStatusPill.setOnClickListener {
            if (!deps.gpsSpeedTracker.hasLocationPermission()) {
                locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
            } else {
                deps.gpsSpeedTracker.start()
            }
        }

        binding.btnResetTrip.setOnClickListener {
            deps.gpsSpeedTracker.resetTrip()
            Toast.makeText(requireContext(), "Trip distance reset", Toast.LENGTH_SHORT).show()
        }

        binding.btnDockWaze.setOnClickListener {
            launchPackageOrNotify("com.waze", "Waze")
        }

        binding.btnDockMaps.setOnClickListener {
            launchPackageOrNotify("com.google.android.apps.maps", "Google Maps")
        }

        binding.btnDockPhone.setOnClickListener {
            if (!deps.bluetoothBridge.openStockBtApp()) {
                try {
                    startActivity(Intent(Intent.ACTION_DIAL))
                } catch (_: Exception) {
                    Toast.makeText(requireContext(), "No Phone app found", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnDockApps.setOnClickListener {
            AppDrawerDialogFragment().show(parentFragmentManager, "dashbox_app_drawer")
        }
    }

    private fun observeTelemetry() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    deps.gpsSpeedTracker.telemetry.collect { renderGps(it) }
                }
                launch {
                    deps.vehicleTelemetryProvider.snapshot.collect { renderObd(it) }
                }
            }
        }
    }

    private fun renderGps(gps: GpsTelemetry) {
        binding.tvSpeedValue.text = gps.speedKmh.toString()
        binding.tvTripDistance.text = String.format(Locale.US, "%.1f km", gps.tripDistanceKm)
        binding.tvGpsStatusPill.text = when {
            !deps.gpsSpeedTracker.hasLocationPermission() -> "Tap for GPS"
            gps.hasGpsFix -> "● GPS Lock"
            else -> "Searching GPS"
        }
    }

    private fun renderObd(obd: ObdSnapshot) {
        binding.tvObdStatus.text = if (obd.isConnected) {
            String.format(Locale.US, "%.1fV · %d°C", obd.batteryVolts, obd.coolantTempC)
        } else {
            "Ready"
        }
    }

    private fun refreshWeather(force: Boolean) {
        viewLifecycleOwner.lifecycleScope.launch {
            val gps = deps.gpsSpeedTracker.telemetry.value
            val info = deps.weatherClient.getWeather(
                latitude = gps.latitude ?: OpenMeteoWeatherClient.DEFAULT_MY_LAT,
                longitude = gps.longitude ?: OpenMeteoWeatherClient.DEFAULT_MY_LON,
                forceRefresh = force
            )
            if (info != null && _binding != null) {
                binding.tvWeatherTemp.text = "${info.temperatureC}°C"
                binding.tvWeatherCondition.text = "${info.conditionIcon} ${info.conditionLabel}"
            }
        }
    }

    private fun launchPackageOrNotify(packageName: String, appName: String) {
        val intent = requireContext().packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(requireContext(), "$appName is not installed", Toast.LENGTH_SHORT).show()
        }
    }
}
