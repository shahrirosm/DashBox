package app.shahrirosm.dashbox.feature.dashboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import app.shahrirosm.dashbox.core.model.GpsTelemetry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Raw Android LocationManager GPS Speedometer & Trip Computer.
 * Talks directly to the Allwinner T3 P1's external GPS antenna with zero Play Services overhead.
 */
class GpsSpeedTracker(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    private val _telemetry = MutableStateFlow(
        GpsTelemetry(tripDistanceKm = prefs.getFloat(KEY_TRIP_KM, 0f).toDouble())
    )
    val telemetry: StateFlow<GpsTelemetry> = _telemetry.asStateFlow()

    private var isListening = false
    private var lastValidLocation: Location? = null
    private val recentSpeedsKmh = ArrayDeque<Float>(3)

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            handleLocation(location)
        }

        @Deprecated("Deprecated in Android API 29")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit

        override fun onProviderDisabled(provider: String) {
            _telemetry.value = _telemetry.value.copy(hasGpsFix = false, speedKmh = 0)
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (isListening || !hasLocationPermission()) return
        val lm = locationManager ?: return

        try {
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                lm.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    1_000L,
                    1f,
                    locationListener
                )
                isListening = true
                lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { last ->
                    _telemetry.value = _telemetry.value.copy(
                        latitude = last.latitude,
                        longitude = last.longitude
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        if (!isListening) return
        try {
            locationManager?.removeUpdates(locationListener)
        } catch (_: Exception) {
        }
        isListening = false
    }

    fun resetTrip() {
        prefs.edit().putFloat(KEY_TRIP_KM, 0f).apply()
        lastValidLocation = null
        _telemetry.value = _telemetry.value.copy(tripDistanceKm = 0.0)
    }

    fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun handleLocation(location: Location) {
        val rawKmh = if (location.hasSpeed()) {
            (location.speed * 3.6f).coerceAtLeast(0f)
        } else {
            0f
        }

        // 3-sample moving average smooths GPS speed jitter
        if (recentSpeedsKmh.size >= 3) recentSpeedsKmh.removeFirst()
        recentSpeedsKmh.addLast(if (rawKmh < 2.5f) 0f else rawKmh)
        val smoothedKmh = (recentSpeedsKmh.sum() / recentSpeedsKmh.size).roundToInt()

        var tripKm = _telemetry.value.tripDistanceKm
        val prev = lastValidLocation
        if (prev != null && location.accuracy <= 30f && rawKmh >= 5.0f) {
            val deltaMeters = prev.distanceTo(location)
            if (deltaMeters in 2f..1_000f) {
                tripKm += (deltaMeters / 1000.0)
                prefs.edit().putFloat(KEY_TRIP_KM, tripKm.toFloat()).apply()
            }
        }
        if (location.accuracy <= 35f) {
            lastValidLocation = location
        }

        _telemetry.value = GpsTelemetry(
            speedKmh = smoothedKmh,
            tripDistanceKm = tripKm,
            hasGpsFix = true,
            latitude = location.latitude,
            longitude = location.longitude,
            accuracyMeters = location.accuracy
        )
    }

    companion object {
        private const val PREFS_NAME = "dashbox_gps_trip"
        private const val KEY_TRIP_KM = "trip_distance_km"
    }
}
