package app.shahrirosm.dashbox.feature.media

import android.Manifest
import android.app.ActivityManager
import android.app.Dialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import app.shahrirosm.dashbox.core.media.MediaCaptureBus
import app.shahrirosm.dashbox.feature.media.databinding.DialogHeadUnitInspectorBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Zero-ADB on-device diagnostic & APK export tool for Allwinner T3 P1 head units.
 */
class HeadUnitInspectorDialogFragment : DialogFragment() {

    private val keywords = listOf(
        "bt", "blue", "radio", "fm", "mcu", "tw.", "xyauto", "xygala",
        "syu", "goc", "forfan", "microntek", "nwd", "autochips", "car.", "ts."
    )

    private var _binding: DialogHeadUnitInspectorBinding? = null
    private lateinit var deps: MediaUiDependencies

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            runExportStockApks()
        } else {
            runExportStockApks(useAppExternalDir = true)
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        deps = (requireActivity().application as MediaUiDependenciesProvider).mediaUiDependencies
        val binding = DialogHeadUnitInspectorBinding.inflate(LayoutInflater.from(requireContext()))
        _binding = binding

        val am = requireContext().getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024 * 1024)

        val versionName = try {
            @Suppress("DEPRECATION")
            requireContext().packageManager.getPackageInfo(requireContext().packageName, 0).versionName
        } catch (_: Exception) {
            "?"
        }

        binding.tvDeviceInfo.text = buildString {
            appendLine("DashBox v$versionName | True API: ${Build.VERSION.SDK_INT} (${Build.VERSION.RELEASE})")
            appendLine("Board: ${Build.BOARD} | Hardware: ${Build.HARDWARE} | RAM: ${totalRamMb} MB")
            append("Stock BT: ${deps.mcuSettingsStore.customStockBtPackage ?: "Auto"} | FM: ${deps.mcuSettingsStore.customStockFmPackage ?: "Auto"}")
        }

        binding.tvLiveCaptureDebug.text = buildString {
            appendLine("Topway TWUtil: ${deps.topwayTwUtilBridge.debugStatus}")
            appendLine("Last TWUtil Msg: ${deps.topwayTwUtilBridge.lastMessageDebug}")
            appendLine("MediaSessions: ${MediaCaptureBus.activeSessionPackagesDebug}")
            appendLine("Last Broadcast: ${MediaCaptureBus.lastBroadcastDebug}")
            appendLine("--- com.tw.bt components ---")
            appendLine(inspectPackageComponents("com.tw.bt"))
            appendLine("--- com.tw.radio components ---")
            append(inspectPackageComponents("com.tw.radio"))
        }

        binding.btnExportStockApks.setOnClickListener {
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                ContextCompat.checkSelfPermission(
                    requireContext(),
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                runExportStockApks()
            }
        }

        populateDetectedPackages(binding.containerDetectedPackages, deps)
        binding.btnCloseInspector.setOnClickListener { dismiss() }

        return AlertDialog.Builder(requireContext())
            .setView(binding.root)
            .create()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun runExportStockApks(useAppExternalDir: Boolean = false) {
        val binding = _binding ?: return
        binding.btnExportStockApks.isEnabled = false
        binding.btnExportStockApks.text = "Exporting APKs..."
        binding.tvExportResult.visibility = View.VISIBLE
        binding.tvExportResult.text = "Copying stock APKs..."

        lifecycleScope.launch {
            val report = withContext(Dispatchers.IO) {
                val outDir = if (useAppExternalDir) {
                    requireContext().getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                        ?: requireContext().filesDir
                } else {
                    @Suppress("DEPRECATION")
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                }
                outDir.mkdirs()

                val targets = listOf(
                    (deps.mcuSettingsStore.customStockBtPackage ?: "com.tw.bt") to "dashbox_stock_bt.apk",
                    (deps.mcuSettingsStore.customStockFmPackage ?: "com.tw.radio") to "dashbox_stock_fm.apk",
                    "com.tw.service" to "dashbox_stock_tw_service.apk"
                )

                val lines = mutableListOf<String>()
                val pm = requireContext().packageManager
                for ((pkg, outName) in targets) {
                    try {
                        @Suppress("DEPRECATION")
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        val src = File(appInfo.sourceDir)
                        val dst = File(outDir, outName)
                        src.copyTo(dst, overwrite = true)
                        val kb = dst.length() / 1024
                        lines.add("OK: ${dst.absolutePath} (${kb} KB)")
                    } catch (e: PackageManager.NameNotFoundException) {
                        lines.add("SKIP: $pkg not installed")
                    } catch (e: Exception) {
                        lines.add("ERR ($pkg): ${e.message}")
                    }
                }
                lines.joinToString("\n")
            }

            _binding?.let { b ->
                b.btnExportStockApks.isEnabled = true
                b.btnExportStockApks.text = "Export Stock BT & FM APKs to Download/"
                b.tvExportResult.text = report
            }
        }
    }

    private fun inspectPackageComponents(pkg: String): String {
        val pm = requireContext().packageManager
        return try {
            @Suppress("DEPRECATION")
            val flags = PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS
            val info = pm.getPackageInfo(pkg, flags)
            val svcs = info.services?.map { it.name.substringAfterLast('.') }.orEmpty()
            val rcvs = info.receivers?.map { it.name.substringAfterLast('.') }.orEmpty()
            val prov = info.providers?.map { it.authority }.orEmpty()
            "S:${svcs.joinToString(",")} | R:${rcvs.joinToString(",")} | P:${prov.joinToString(",")}"
        } catch (_: Exception) {
            "Not installed"
        }
    }

    private fun populateDetectedPackages(container: LinearLayout, deps: MediaUiDependencies) {
        val ctx = requireContext()
        val pm = ctx.packageManager
        @Suppress("DEPRECATION")
        val packages = pm.getInstalledApplications(0)
            .map { it.packageName }
            .filter { pkg ->
                val lower = pkg.lowercase()
                keywords.any { lower.contains(it) } && pkg != ctx.packageName
            }
            .sortedWith(compareByDescending<String> { it.startsWith("com.tw.") }.thenBy { it })
            .take(30)

        if (packages.isEmpty()) {
            val tv = TextView(ctx).apply {
                text = "No vendor BT/FM packages visible."
                setTextColor(ContextCompat.getColor(ctx, R.color.dash_text_secondary))
                textSize = 14f
            }
            container.addView(tv)
            return
        }

        for (pkg in packages) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(12, 8, 12, 8)
                setBackgroundResource(R.drawable.bg_dash_pill)
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = 8
                layoutParams = lp
            }

            val label = TextView(ctx).apply {
                text = pkg
                setTextColor(ContextCompat.getColor(ctx, R.color.dash_text_primary))
                textSize = 13f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val btnSetBt = Button(ctx).apply {
                text = "Set BT"
                isAllCaps = false
                textSize = 12f
                setBackgroundResource(R.drawable.bg_dash_button)
                setTextColor(ContextCompat.getColor(ctx, R.color.dash_text_primary))
                setOnClickListener {
                    deps.mcuSettingsStore.customStockBtPackage = pkg
                    deps.reloadMcuProfile()
                    Toast.makeText(ctx, "Stock BT set to $pkg", Toast.LENGTH_SHORT).show()
                }
            }

            val btnSetFm = Button(ctx).apply {
                text = "Set FM"
                isAllCaps = false
                textSize = 12f
                setBackgroundResource(R.drawable.bg_dash_button)
                setTextColor(ContextCompat.getColor(ctx, R.color.dash_accent))
                setOnClickListener {
                    deps.mcuSettingsStore.customStockFmPackage = pkg
                    deps.reloadMcuProfile()
                    Toast.makeText(ctx, "Stock FM set to $pkg", Toast.LENGTH_SHORT).show()
                }
            }

            row.addView(label)
            row.addView(btnSetBt)
            row.addView(btnSetFm)
            container.addView(row)
        }
    }
}
