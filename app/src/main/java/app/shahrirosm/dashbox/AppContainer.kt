package app.shahrirosm.dashbox

import android.content.Context
import app.shahrirosm.dashbox.core.lyrics.LrclibClient
import app.shahrirosm.dashbox.core.lyrics.LyricsCacheDb
import app.shahrirosm.dashbox.core.lyrics.LyricsRepository
import app.shahrirosm.dashbox.core.mcu.BluetoothConnectionManager
import app.shahrirosm.dashbox.core.mcu.FmRadioController
import app.shahrirosm.dashbox.core.mcu.McuProfiles
import app.shahrirosm.dashbox.core.mcu.McuSettingsStore
import app.shahrirosm.dashbox.core.mcu.TopwayTwUtilBridge
import app.shahrirosm.dashbox.core.media.LyricsSyncEngine
import app.shahrirosm.dashbox.core.media.McuMediaBroadcastReceiver
import app.shahrirosm.dashbox.core.media.MediaAggregator
import app.shahrirosm.dashbox.core.media.MediaCaptureBus
import app.shahrirosm.dashbox.core.media.MockMediaProvider
import app.shahrirosm.dashbox.core.model.BluetoothBridge
import app.shahrirosm.dashbox.core.model.McuProfile
import app.shahrirosm.dashbox.core.model.ObdSnapshot
import app.shahrirosm.dashbox.core.model.VehicleTelemetryProvider
import app.shahrirosm.dashbox.core.network.HttpClientFactory
import app.shahrirosm.dashbox.feature.dashboard.DashboardUiDependencies
import app.shahrirosm.dashbox.feature.dashboard.GpsSpeedTracker
import app.shahrirosm.dashbox.feature.dashboard.OpenMeteoWeatherClient
import app.shahrirosm.dashbox.feature.media.MediaUiDependencies
import app.shahrirosm.dashbox.feature.radio.InternetRadioPlayer
import app.shahrirosm.dashbox.feature.radio.RadioBrowserClient
import app.shahrirosm.dashbox.feature.radio.RadioUiDependencies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manual constructor-injection container (zero reflection, zero Dagger/Hilt overhead).
 */
class AppContainer(context: Context) :
    MediaUiDependencies,
    RadioUiDependencies,
    DashboardUiDependencies {

    private val appContext = context.applicationContext
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val mcuSettingsStore = McuSettingsStore(appContext)

    @Volatile
    private var activeProfile: McuProfile = mcuSettingsStore.resolveActiveProfile(appContext)

    @Volatile
    var onNavigateToMediaLyrics: (() -> Unit)? = null

    private val httpClient = HttpClientFactory.create()
    private val lrclibClient = LrclibClient(httpClient)
    private val lyricsCacheDb = LyricsCacheDb(appContext)
    override val lyricsRepository = LyricsRepository(lrclibClient, lyricsCacheDb)

    override val mockMediaProvider = MockMediaProvider().apply {
        setEnabled(mcuSettingsStore.mockModeEnabled)
    }

    private val mcuBroadcastReceiver = McuMediaBroadcastReceiver(
        profileProvider = { activeProfile }
    )

    override val topwayTwUtilBridge = TopwayTwUtilBridge()

    override val mediaAggregator = MediaAggregator(
        providers = listOf(
            mockMediaProvider,
            MediaCaptureBus.icyStreamProvider,
            MediaCaptureBus.mediaSessionProvider,
            topwayTwUtilBridge,
            MediaCaptureBus.mcuBroadcastProvider,
            MediaCaptureBus.accessibilityProvider
        ),
        scope = appScope
    )

    override val lyricsSyncEngine = LyricsSyncEngine(scope = appScope)

    override val bluetoothBridge: BluetoothBridge = BluetoothConnectionManager(
        context = appContext,
        profileProvider = { activeProfile },
        isMockEnabled = { mockMediaProvider.enabled.value },
        dispatchToMock = { cmd -> mockMediaProvider.handleCommand(cmd) },
        dispatchToMediaSession = { cmd -> MediaCaptureBus.dispatchMediaSessionCommand(cmd) },
        dispatchToTopwayTwUtil = { cmd -> topwayTwUtilBridge.sendMediaCommand(cmd) }
    )

    // Phase 2: Hardware FM Radio Controller + Media3 ExoPlayer Online FM
    override val fmRadioController = FmRadioController(
        context = appContext,
        profileProvider = { activeProfile },
        isMockEnabled = { mockMediaProvider.enabled.value }
    )

    override val radioBrowserClient = RadioBrowserClient(httpClient)
    override val internetRadioPlayer = InternetRadioPlayer(appContext, httpClient)

    // Phase 3: GPS Speedometer, Open-Meteo Weather, and OBD-II extensibility slot
    override val gpsSpeedTracker = GpsSpeedTracker(appContext)
    override val weatherClient = OpenMeteoWeatherClient(httpClient)
    override val vehicleTelemetryProvider: VehicleTelemetryProvider = object : VehicleTelemetryProvider {
        private val idle = MutableStateFlow(ObdSnapshot())
        override val snapshot: StateFlow<ObdSnapshot> = idle.asStateFlow()
    }

    init {
        MediaCaptureBus.activeMcuProfile = activeProfile
        mcuBroadcastReceiver.register(appContext, McuProfiles.ALL_VENDOR_MEDIA_ACTIONS)
        topwayTwUtilBridge.start()
    }

    override fun reloadMcuProfile() {
        activeProfile = mcuSettingsStore.resolveActiveProfile(appContext)
        MediaCaptureBus.activeMcuProfile = activeProfile
        mcuBroadcastReceiver.register(appContext, McuProfiles.ALL_VENDOR_MEDIA_ACTIONS)
        bluetoothBridge.refreshState()
        fmRadioController.refreshState()
    }

    override fun navigateToMediaLyricsTab() {
        onNavigateToMediaLyrics?.invoke()
    }
}
