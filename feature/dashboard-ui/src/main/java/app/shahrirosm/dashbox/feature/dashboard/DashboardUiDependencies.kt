package app.shahrirosm.dashbox.feature.dashboard

import app.shahrirosm.dashbox.core.mcu.McuSettingsStore
import app.shahrirosm.dashbox.core.model.BluetoothBridge
import app.shahrirosm.dashbox.core.model.VehicleTelemetryProvider

interface DashboardUiDependencies {
    val gpsSpeedTracker: GpsSpeedTracker
    val weatherClient: OpenMeteoWeatherClient
    val bluetoothBridge: BluetoothBridge
    val mcuSettingsStore: McuSettingsStore
    val vehicleTelemetryProvider: VehicleTelemetryProvider
}

interface DashboardUiDependenciesProvider {
    val dashboardUiDependencies: DashboardUiDependencies
}
