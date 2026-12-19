package app.shahrirosm.dashbox

import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.shahrirosm.dashbox.core.mcu.McuSettingsStore
import app.shahrirosm.dashbox.core.model.BtConnectionState
import app.shahrirosm.dashbox.core.model.BtMode
import app.shahrirosm.dashbox.databinding.ActivityMainBinding
import app.shahrirosm.dashbox.feature.dashboard.DashboardLeftFragment
import app.shahrirosm.dashbox.feature.media.BluetoothManagerDialogFragment
import app.shahrirosm.dashbox.feature.media.MediaLyricsFragment
import app.shahrirosm.dashbox.feature.media.SettingsDialogFragment
import app.shahrirosm.dashbox.feature.radio.FmRadioFragment
import app.shahrirosm.dashbox.feature.radio.InternetRadioFragment
import kotlinx.coroutines.launch
import app.shahrirosm.dashbox.feature.media.R as MediaR

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var container: AppContainer

    private var activeTabTag: String = TAG_MEDIA

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        container = (application as DashBoxApp).container
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        container.onNavigateToMediaLyrics = {
            runOnUiThread { selectTab(TAG_MEDIA) }
        }

        binding.tabMediaLyrics.setOnClickListener { selectTab(TAG_MEDIA) }
        binding.tabFmRadio.setOnClickListener { selectTab(TAG_FM) }
        binding.tabWebRadio.setOnClickListener { selectTab(TAG_WEB) }

        binding.btnThemeMode.setOnClickListener { cycleThemeMode() }
        binding.btnTopBluetooth.setOnClickListener {
            BluetoothManagerDialogFragment().show(supportFragmentManager, "dashbox_bt_manager")
        }
        binding.btnTopSettings.setOnClickListener {
            SettingsDialogFragment().show(supportFragmentManager, "dashbox_settings")
        }

        updateThemeButtonLabel()
        observeBluetoothBadge()

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.leftDashboardContainer, DashboardLeftFragment(), TAG_LEFT)
                .commit()
            selectTab(TAG_MEDIA)
        } else {
            activeTabTag = savedInstanceState.getString(KEY_ACTIVE_TAB, TAG_MEDIA)
            updateTabStyles(activeTabTag)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(KEY_ACTIVE_TAB, activeTabTag)
    }

    override fun onResume() {
        super.onResume()
        if (container.mcuSettingsStore.themeMode == McuSettingsStore.THEME_AUTO) {
            val gps = container.gpsSpeedTracker.telemetry.value
            DashBoxApp.applyConfiguredTheme(McuSettingsStore.THEME_AUTO, gps.latitude, gps.longitude)
        }
        container.bluetoothBridge.refreshState()
        container.fmRadioController.refreshState()
    }

    override fun onDestroy() {
        container.onNavigateToMediaLyrics = null
        super.onDestroy()
    }

    private fun cycleThemeMode() {
        val next = when (container.mcuSettingsStore.themeMode) {
            McuSettingsStore.THEME_AUTO -> McuSettingsStore.THEME_LIGHT
            McuSettingsStore.THEME_LIGHT -> McuSettingsStore.THEME_DARK
            else -> McuSettingsStore.THEME_AUTO
        }
        container.mcuSettingsStore.themeMode = next
        updateThemeButtonLabel()
        val gps = container.gpsSpeedTracker.telemetry.value
        DashBoxApp.applyConfiguredTheme(next, gps.latitude, gps.longitude)
    }

    private fun updateThemeButtonLabel() {
        binding.btnThemeMode.text = when (container.mcuSettingsStore.themeMode) {
            McuSettingsStore.THEME_LIGHT -> "☀ Day"
            McuSettingsStore.THEME_DARK -> "🌙 Night"
            else -> "⏱ Auto"
        }
    }

    private fun observeBluetoothBadge() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.bluetoothBridge.connectionState.collect { renderBtBadge(it) }
            }
        }
    }

    private fun renderBtBadge(state: BtConnectionState) {
        when (state.mode) {
            BtMode.MOCK -> {
                val label = state.deviceName?.take(9) ?: "Mock"
                binding.btnTopBluetooth.text = "● $label"
                binding.btnTopBluetooth.setTextColor(
                    ContextCompat.getColor(
                        this,
                        if (state.isConnected) MediaR.color.dash_bt_ok else MediaR.color.dash_text_secondary
                    )
                )
            }
            BtMode.STANDARD_ANDROID -> {
                val label = state.deviceName?.take(9) ?: "BT"
                binding.btnTopBluetooth.text = if (state.isConnected) "● $label" else "BT"
                binding.btnTopBluetooth.setTextColor(
                    ContextCompat.getColor(
                        this,
                        if (state.isConnected) MediaR.color.dash_bt_ok else MediaR.color.dash_text_secondary
                    )
                )
            }
            BtMode.MCU_FALLBACK -> {
                binding.btnTopBluetooth.text = "BT: MCU"
                binding.btnTopBluetooth.setTextColor(ContextCompat.getColor(this, MediaR.color.dash_bt_mcu))
            }
        }
    }

    private fun selectTab(tag: String) {
        activeTabTag = tag
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()

        val allTags = listOf(TAG_MEDIA, TAG_FM, TAG_WEB)
        for (otherTag in allTags) {
            if (otherTag != tag) {
                fm.findFragmentByTag(otherTag)?.let { tx.hide(it) }
            }
        }

        val existing = fm.findFragmentByTag(tag)
        if (existing != null) {
            tx.show(existing)
        } else {
            val created: Fragment = when (tag) {
                TAG_FM -> FmRadioFragment()
                TAG_WEB -> InternetRadioFragment()
                else -> MediaLyricsFragment()
            }
            tx.add(R.id.mainContainer, created, tag)
        }
        tx.commit()
        updateTabStyles(tag)

        // Automatically switch Topway MCU speaker routing between Online FM and BT Music!
        if (tag == TAG_WEB) {
            container.topwayTwUtilBridge.releaseBluetoothAudioSource()
        } else if (tag == TAG_MEDIA && !container.internetRadioPlayer.state.value.isPlaying) {
            container.topwayTwUtilBridge.activateBluetoothAudioSource()
        }
    }

    private fun updateTabStyles(selectedTag: String) {
        styleTab(binding.tabMediaLyrics, selectedTag == TAG_MEDIA)
        styleTab(binding.tabFmRadio, selectedTag == TAG_FM)
        styleTab(binding.tabWebRadio, selectedTag == TAG_WEB)
    }

    private fun styleTab(button: Button, selected: Boolean) {
        if (selected) {
            button.setBackgroundResource(MediaR.drawable.bg_dash_accent_button)
            button.setTextColor(ContextCompat.getColor(this, MediaR.color.dash_accent_on))
        } else {
            button.setBackgroundColor(0x00000000)
            button.setTextColor(ContextCompat.getColor(this, MediaR.color.dash_text_secondary))
        }
    }

    companion object {
        private const val KEY_ACTIVE_TAB = "active_tab"
        private const val TAG_LEFT = "left_dashboard"
        private const val TAG_MEDIA = "tab_media"
        private const val TAG_FM = "tab_fm"
        private const val TAG_WEB = "tab_web"
    }
}
