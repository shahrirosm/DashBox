package app.shahrirosm.dashbox.core.model

enum class FmBand(val label: String, val minKhz: Int, val maxKhz: Int, val stepKhz: Int) {
    FM1("FM1", 87_500, 108_000, 100),
    FM2("FM2", 87_500, 108_000, 100),
    AM("AM", 530, 1_710, 10)
}

enum class FmMode {
    MCU_NATIVE,
    FALLBACK_APP,
    MOCK
}

data class FmRadioState(
    val mode: FmMode = FmMode.FALLBACK_APP,
    val band: FmBand = FmBand.FM1,
    val frequencyKhz: Int = 98_500,
    val rdsStationName: String? = null,
    val rdsRadioText: String? = null,
    val signalStrength: Int = 0, // 0..100
    val isScanning: Boolean = false,
    val stockFmPackage: String? = null,
    val statusDetail: String = "MCU FM Ready"
) {
    fun formattedFrequency(): String {
        return if (band == FmBand.AM) {
            "$frequencyKhz kHz"
        } else {
            val mhz = frequencyKhz / 1000
            val tenth = (frequencyKhz % 1000) / 100
            "$mhz.$tenth MHz"
        }
    }
}

data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    val country: String = "",
    val tags: String = "",
    val bitrateKbps: Int = 0,
    val codec: String = ""
)

data class InternetRadioState(
    val currentStation: RadioStation? = null,
    val isBuffering: Boolean = false,
    val isPlaying: Boolean = false,
    val icyRawTitle: String? = null,
    val errorMessage: String? = null
)
