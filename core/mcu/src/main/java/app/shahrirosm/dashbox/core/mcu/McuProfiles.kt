package app.shahrirosm.dashbox.core.mcu

import android.content.Context
import android.content.pm.PackageManager
import app.shahrirosm.dashbox.core.model.McuProfile

/**
 * Known Allwinner T3 P1 / aftermarket head unit MCU presets.
 * Auto-detection probes installed packages; users can override the stock BT package
 * in Settings after running the Task 0 ADB diagnostic checklist.
 */
object McuProfiles {

    val ALL_VENDOR_MEDIA_ACTIONS: List<String> = listOf(
        // Standard Android / AOSP / AVRCP Controller
        "com.android.music.metachanged",
        "com.android.music.playstatechanged",
        "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT",
        "com.spotify.music.metadatachanged",
        "com.spotify.music.playbackstatechanged",
        // Topway (T3 / TS7 / TS8 / TS10)
        "com.tw.bt.ACTION_MUSIC_INFO",
        "com.tw.bt.music.info",
        "com.tw.music.metachanged",
        // XYAUTO / K2001N (Allwinner T3 P1)
        "com.xyauto.broadcast.btmusic",
        "com.xyauto.bt.music.info",
        "com.xyauto.bt.ACTION_MUSIC_INFO",
        "com.xygala.bt.music",
        // GOCSDK / Goodocom (Very common on T3 P1)
        "com.goc.music.info",
        "com.goodocom.gocsdk.music",
        "com.goodocom.gocsdk.ACTION_MUSIC_INFO",
        "com.goodocom.gocsdk.ID3_INFO",
        // FYT / SYU
        "com.syu.bt.music",
        "com.syu.ms.ACTION_MUSIC_INFO",
        // Forfan / TS / Janc / NWD / Microntek / Autochips
        "com.ts.MainUI.btmusic",
        "com.forfan.bt.music",
        "com.nwd.android.bt.music",
        "com.microntek.bt.music",
        "com.autochips.bluetooth.music",
        "com.car.bt.music"
    )

    val GENERIC_AOSP = McuProfile(
        id = "generic_aosp",
        displayName = "Generic / All-Vendor T3 P1",
        stockBtPackage = null,
        stockFmPackage = null,
        mediaBroadcastActions = ALL_VENDOR_MEDIA_ACTIONS
    )

    val TOPWAY_T3 = McuProfile(
        id = "topway_t3",
        displayName = "Topway (T3 / TS7 / TS8)",
        stockBtPackage = "com.tw.bt",
        stockFmPackage = "com.tw.radio",
        mediaBroadcastActions = listOf(
            "com.tw.bt.ACTION_MUSIC_INFO",
            "com.android.music.metachanged"
        )
    )

    val XYAUTO_T3 = McuProfile(
        id = "xyauto_t3",
        displayName = "XYAUTO / K2001N (T3 P1)",
        stockBtPackage = "com.xyauto.bt",
        stockFmPackage = "com.xyauto.radio",
        mediaBroadcastActions = listOf(
            "com.xyauto.broadcast.btmusic",
            "com.xyauto.bt.music.info",
            "com.android.music.metachanged"
        )
    )

    val GOCSDK_T3 = McuProfile(
        id = "gocsdk_t3",
        displayName = "GOCSDK (Goodocom BT)",
        stockBtPackage = "com.goodocom.gocsdk",
        stockFmPackage = "com.t3.radio",
        mediaBroadcastActions = listOf(
            "com.goc.music.info",
            "com.goodocom.gocsdk.music",
            "com.android.music.metachanged"
        )
    )

    val FYT_SYU = McuProfile(
        id = "fyt_syu",
        displayName = "FYT / SYU",
        stockBtPackage = "com.syu.bt",
        stockFmPackage = "com.syu.radio",
        mediaBroadcastActions = listOf(
            "com.syu.bt.music",
            "com.android.music.metachanged"
        )
    )

    val ALL_PRESETS: List<McuProfile> = listOf(
        GENERIC_AOSP,
        TOPWAY_T3,
        XYAUTO_T3,
        GOCSDK_T3,
        FYT_SYU
    )

    private val KNOWN_BT_PACKAGES = listOf(
        "com.tw.bt",
        "com.xyauto.bt",
        "com.xygala.bt",
        "com.goodocom.gocsdk",
        "com.goc.bt",
        "com.syu.bt",
        "com.autochips.bluetooth",
        "com.nwd.android.bt",
        "com.car.bt",
        "com.ts.MainUI"
    )

    fun detectBestProfile(context: Context): McuProfile {
        val pm = context.packageManager
        for (preset in ALL_PRESETS) {
            val pkg = preset.stockBtPackage ?: continue
            if (isPackageInstalled(pm, pkg)) return preset
        }
        val detectedPkg = KNOWN_BT_PACKAGES.firstOrNull { isPackageInstalled(pm, it) }
        return if (detectedPkg != null) {
            GENERIC_AOSP.copy(
                id = "detected_$detectedPkg",
                displayName = "Detected ($detectedPkg)",
                stockBtPackage = detectedPkg
            )
        } else {
            GENERIC_AOSP
        }
    }

    fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
