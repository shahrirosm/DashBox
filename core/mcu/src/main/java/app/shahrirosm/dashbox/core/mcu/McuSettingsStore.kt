package app.shahrirosm.dashbox.core.mcu

import android.content.Context
import android.content.SharedPreferences
import app.shahrirosm.dashbox.core.model.McuProfile

class McuSettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var selectedProfileId: String?
        get() = prefs.getString(KEY_PROFILE_ID, null)
        set(value) = prefs.edit().putString(KEY_PROFILE_ID, value).apply()

    var customStockBtPackage: String?
        get() = prefs.getString(KEY_CUSTOM_BT_PKG, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_CUSTOM_BT_PKG, value?.trim()).apply()

    var customStockFmPackage: String?
        get() = prefs.getString(KEY_CUSTOM_FM_PKG, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_CUSTOM_FM_PKG, value?.trim()).apply()

    var defaultBtOffsetMs: Long
        get() = prefs.getLong(KEY_DEFAULT_BT_OFFSET_MS, 0L)
        set(value) = prefs.edit().putLong(KEY_DEFAULT_BT_OFFSET_MS, value).apply()

    var mockModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_MOCK_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_MOCK_MODE, value).apply()

    /** "auto" (07:00-19:00 Light, 19:00-07:00 Dark), "light", or "dark" */
    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, THEME_AUTO) ?: THEME_AUTO
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    fun resolveActiveProfile(context: Context): McuProfile {
        val base = selectedProfileId?.let { id ->
            McuProfiles.ALL_PRESETS.firstOrNull { it.id == id }
        } ?: McuProfiles.detectBestProfile(context)

        val customBt = customStockBtPackage
        val customFm = customStockFmPackage
        return base.copy(
            stockBtPackage = customBt ?: base.stockBtPackage,
            stockFmPackage = customFm ?: base.stockFmPackage
        )
    }

    companion object {
        private const val PREFS_NAME = "dashbox_settings"
        private const val KEY_PROFILE_ID = "mcu_profile_id"
        private const val KEY_CUSTOM_BT_PKG = "custom_stock_bt_pkg"
        private const val KEY_CUSTOM_FM_PKG = "custom_stock_fm_pkg"
        private const val KEY_DEFAULT_BT_OFFSET_MS = "default_bt_offset_ms"
        private const val KEY_MOCK_MODE = "mock_mode_enabled"
        private const val KEY_THEME_MODE = "theme_mode"

        const val THEME_AUTO = "auto"
        const val THEME_LIGHT = "light"
        const val THEME_DARK = "dark"
    }
}
