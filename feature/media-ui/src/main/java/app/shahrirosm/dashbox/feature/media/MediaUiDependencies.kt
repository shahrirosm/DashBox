package app.shahrirosm.dashbox.feature.media

import app.shahrirosm.dashbox.core.lyrics.LyricsRepository
import app.shahrirosm.dashbox.core.mcu.McuSettingsStore
import app.shahrirosm.dashbox.core.mcu.TopwayTwUtilBridge
import app.shahrirosm.dashbox.core.media.LyricsSyncEngine
import app.shahrirosm.dashbox.core.media.MediaAggregator
import app.shahrirosm.dashbox.core.media.MockMediaProvider
import app.shahrirosm.dashbox.core.model.BluetoothBridge

interface MediaUiDependencies {
    val mediaAggregator: MediaAggregator
    val lyricsRepository: LyricsRepository
    val lyricsSyncEngine: LyricsSyncEngine
    val bluetoothBridge: BluetoothBridge
    val mockMediaProvider: MockMediaProvider
    val mcuSettingsStore: McuSettingsStore
    val topwayTwUtilBridge: TopwayTwUtilBridge
    fun reloadMcuProfile()
}

interface MediaUiDependenciesProvider {
    val mediaUiDependencies: MediaUiDependencies
}
