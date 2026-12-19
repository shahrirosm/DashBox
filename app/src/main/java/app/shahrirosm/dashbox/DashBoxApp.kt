package app.shahrirosm.dashbox

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import app.shahrirosm.dashbox.core.mcu.McuSettingsStore
import app.shahrirosm.dashbox.feature.dashboard.DashboardUiDependencies
import app.shahrirosm.dashbox.feature.dashboard.DashboardUiDependenciesProvider
import app.shahrirosm.dashbox.feature.dashboard.SolarThemeCalculator
import app.shahrirosm.dashbox.feature.media.MediaUiDependencies
import app.shahrirosm.dashbox.feature.media.MediaUiDependenciesProvider
import app.shahrirosm.dashbox.feature.radio.RadioUiDependencies
import app.shahrirosm.dashbox.feature.radio.RadioUiDependenciesProvider

class DashBoxApp : Application(),
    MediaUiDependenciesProvider,
    RadioUiDependenciesProvider,
    DashboardUiDependenciesProvider {

    lateinit var container: AppContainer
        private set

    override val mediaUiDependencies: MediaUiDependencies
        get() = container

    override val radioUiDependencies: RadioUiDependencies
        get() = container

    override val dashboardUiDependencies: DashboardUiDependencies
        get() = container

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        val gps = container.gpsSpeedTracker.telemetry.value
        applyConfiguredTheme(container.mcuSettingsStore.themeMode, gps.latitude, gps.longitude)
    }

    companion object {
        fun applyConfiguredTheme(
            mode: String,
            latitude: Double? = null,
            longitude: Double? = null
        ) {
            val nightMode = when (mode) {
                McuSettingsStore.THEME_LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                McuSettingsStore.THEME_DARK -> AppCompatDelegate.MODE_NIGHT_YES
                else -> {
                    val isDay = SolarThemeCalculator.isDaytime(latitude, longitude)
                    if (isDay) AppCompatDelegate.MODE_NIGHT_NO else AppCompatDelegate.MODE_NIGHT_YES
                }
            }
            AppCompatDelegate.setDefaultNightMode(nightMode)
        }
    }
}
