package app.shahrirosm.dashbox.core.mcu

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import app.shahrirosm.dashbox.core.model.FmBand
import app.shahrirosm.dashbox.core.model.FmMode
import app.shahrirosm.dashbox.core.model.FmRadioBridge
import app.shahrirosm.dashbox.core.model.FmRadioState
import app.shahrirosm.dashbox.core.model.McuProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Hardware FM Radio Controller for Allwinner T3 P1 head units:
 * - Persists 6 presets per band in SharedPreferences (0 KB dependency overhead).
 * - Supports Mock FM Tuner mode on emulator (simulated RDS stations & signal strength).
 * - Dispatches configurable MCU FM tuning intents when discovered via ADB + JADX,
 *   and provides a 1-tap fallback launcher for the stock head unit FM Radio APK.
 */
class FmRadioController(
    context: Context,
    private val profileProvider: () -> McuProfile,
    private val isMockEnabled: () -> Boolean
) : FmRadioBridge {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences =
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(FmRadioState())
    val state: StateFlow<FmRadioState> = _state.asStateFlow()

    private val _presets = MutableStateFlow<List<Int>>(DEFAULT_FM1_PRESETS)
    val presets: StateFlow<List<Int>> = _presets.asStateFlow()

    override val isSupported: Boolean
        get() = isMockEnabled() || !profileProvider().stockFmPackage.isNullOrBlank()

    // Simulated strong Malaysia (Klang Valley) FM stations for emulator / offline testing
    private val mockStations = linkedMapOf(
        89_900 to ("BFM 89.9" to "Kuala Lumpur · The Business Station"),
        92_900 to ("HITZ 92.9" to "Kuala Lumpur · All The Hits"),
        94_500 to ("MIX 94.5" to "Today's Best Music"),
        97_600 to ("HOT FM 97.6" to "Yang Hangat & Terbaik"),
        101_800 to ("MY FM 101.8" to "Malaysia Chinese Hits"),
        103_300 to ("ERA 103.3" to "Muzik Hit Terkini")
    )

    init {
        val lastFreq = prefs.getInt(KEY_LAST_FREQ, 92_900)
        loadPresetsForBand(FmBand.FM1)
        tuneKhz(lastFreq)
    }

    fun refreshState() {
        val current = _state.value
        updateStateForFrequency(current.band, current.frequencyKhz)
    }

    fun selectBand(band: FmBand) {
        loadPresetsForBand(band)
        val firstPreset = _presets.value.firstOrNull() ?: band.minKhz
        updateStateForFrequency(band, firstPreset)
    }

    override fun tuneKhz(freqKhz: Int): Boolean {
        val band = _state.value.band
        val clamped = freqKhz.coerceIn(band.minKhz, band.maxKhz)
        prefs.edit().putInt(KEY_LAST_FREQ, clamped).apply()
        updateStateForFrequency(band, clamped)

        if (!isMockEnabled()) {
            sendMcuFmBroadcast(ACTION_MCU_FM_TUNE, clamped)
        }
        return true
    }

    fun stepUp(): Boolean {
        val current = _state.value
        val next = if (current.frequencyKhz + current.band.stepKhz > current.band.maxKhz) {
            current.band.minKhz
        } else {
            current.frequencyKhz + current.band.stepKhz
        }
        return tuneKhz(next)
    }

    fun stepDown(): Boolean {
        val current = _state.value
        val prev = if (current.frequencyKhz - current.band.stepKhz < current.band.minKhz) {
            current.band.maxKhz
        } else {
            current.frequencyKhz - current.band.stepKhz
        }
        return tuneKhz(prev)
    }

    override fun seekUp(): Boolean {
        val current = _state.value
        if (isMockEnabled() && current.band != FmBand.AM) {
            val nextStation = mockStations.keys.firstOrNull { it > current.frequencyKhz }
                ?: mockStations.keys.first()
            return tuneKhz(nextStation)
        }
        sendMcuFmBroadcast(ACTION_MCU_FM_SEEK_UP, current.frequencyKhz)
        return stepUp()
    }

    override fun seekDown(): Boolean {
        val current = _state.value
        if (isMockEnabled() && current.band != FmBand.AM) {
            val prevStation = mockStations.keys.lastOrNull { it < current.frequencyKhz }
                ?: mockStations.keys.last()
            return tuneKhz(prevStation)
        }
        sendMcuFmBroadcast(ACTION_MCU_FM_SEEK_DOWN, current.frequencyKhz)
        return stepDown()
    }

    fun savePreset(slotIndex: Int) {
        if (slotIndex !in 0 until PRESET_COUNT) return
        val current = _state.value
        val updated = _presets.value.toMutableList()
        while (updated.size < PRESET_COUNT) updated.add(current.band.minKhz)
        updated[slotIndex] = current.frequencyKhz
        _presets.value = updated
        prefs.edit()
            .putString(presetKey(current.band), updated.joinToString(","))
            .apply()
    }

    override fun openStockFmApp(): Boolean {
        val pkg = profileProvider().stockFmPackage ?: return false
        val intent = appContext.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
        return true
    }

    private fun updateStateForFrequency(band: FmBand, freqKhz: Int) {
        val profile = profileProvider()
        val mock = isMockEnabled()
        val mode = when {
            mock -> FmMode.MOCK
            !profile.stockFmPackage.isNullOrBlank() -> FmMode.MCU_NATIVE
            else -> FmMode.FALLBACK_APP
        }

        val rdsPair = if (mock && band != FmBand.AM) mockStations[freqKhz] else null
        val signal = when {
            rdsPair != null -> 92
            mock -> 24
            else -> 0
        }

        _state.value = FmRadioState(
            mode = mode,
            band = band,
            frequencyKhz = freqKhz,
            rdsStationName = rdsPair?.first,
            rdsRadioText = rdsPair?.second,
            signalStrength = signal,
            isScanning = false,
            stockFmPackage = profile.stockFmPackage,
            statusDetail = when (mode) {
                FmMode.MOCK -> if (rdsPair != null) "Mock FM • Stereo Lock" else "Mock FM • Static"
                FmMode.MCU_NATIVE -> "MCU FM (${profile.stockFmPackage})"
                FmMode.FALLBACK_APP -> "Configure Stock FM in ⚙ Settings"
            }
        )
    }

    private fun loadPresetsForBand(band: FmBand) {
        val saved = prefs.getString(presetKey(band), null)
        val parsed = saved?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == PRESET_COUNT }
        _presets.value = parsed ?: when (band) {
            FmBand.FM1 -> DEFAULT_FM1_PRESETS
            FmBand.FM2 -> DEFAULT_FM2_PRESETS
            FmBand.AM -> DEFAULT_AM_PRESETS
        }
    }

    private fun sendMcuFmBroadcast(action: String, freqKhz: Int) {
        val intent = Intent(action).apply {
            putExtra("freq", freqKhz)
            putExtra("freq_khz", freqKhz)
            profileProvider().stockFmPackage?.let { setPackage(it) }
        }
        try {
            appContext.sendBroadcast(intent)
        } catch (_: Exception) {
        }
    }

    private fun presetKey(band: FmBand) = "presets_${band.name}"

    companion object {
        private const val PREFS_NAME = "dashbox_fm_radio"
        private const val KEY_LAST_FREQ = "last_freq_khz"
        private const val PRESET_COUNT = 6

        // Standard customizable MCU broadcast actions (tailor per T3 P1 JADX output)
        const val ACTION_MCU_FM_TUNE = "app.shahrirosm.dashbox.MCU_FM_TUNE"
        const val ACTION_MCU_FM_SEEK_UP = "app.shahrirosm.dashbox.MCU_FM_SEEK_UP"
        const val ACTION_MCU_FM_SEEK_DOWN = "app.shahrirosm.dashbox.MCU_FM_SEEK_DOWN"

        private val DEFAULT_FM1_PRESETS = listOf(89_900, 92_900, 94_500, 97_600, 101_800, 103_300)
        private val DEFAULT_FM2_PRESETS = listOf(90_300, 95_800, 98_800, 100_100, 105_700, 107_900)
        private val DEFAULT_AM_PRESETS = listOf(540, 660, 770, 880, 1_010, 1_130)
    }
}
