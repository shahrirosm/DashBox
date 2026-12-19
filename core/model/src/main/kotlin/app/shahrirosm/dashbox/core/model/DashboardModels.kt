package app.shahrirosm.dashbox.core.model

import kotlinx.coroutines.flow.StateFlow

data class GpsTelemetry(
    val speedKmh: Int = 0,
    val tripDistanceKm: Double = 0.0,
    val hasGpsFix: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val accuracyMeters: Float = 999f
)

data class WeatherInfo(
    val temperatureC: Int,
    val conditionLabel: String,
    val conditionIcon: String,
    val updatedAtMs: Long = 0L
)

/**
 * Future ELM327 OBD-II extensibility model & contract.
 */
data class ObdSnapshot(
    val isConnected: Boolean = false,
    val rpm: Int = 0,
    val coolantTempC: Int = 0,
    val batteryVolts: Float = 0f
)

interface VehicleTelemetryProvider {
    val snapshot: StateFlow<ObdSnapshot>
}
