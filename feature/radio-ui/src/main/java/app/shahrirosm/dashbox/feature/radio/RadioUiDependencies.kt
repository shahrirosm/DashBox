package app.shahrirosm.dashbox.feature.radio

import app.shahrirosm.dashbox.core.mcu.FmRadioController

interface RadioUiDependencies {
    val fmRadioController: FmRadioController
    val radioBrowserClient: RadioBrowserClient
    val internetRadioPlayer: InternetRadioPlayer
    fun navigateToMediaLyricsTab()
}

interface RadioUiDependenciesProvider {
    val radioUiDependencies: RadioUiDependencies
}
