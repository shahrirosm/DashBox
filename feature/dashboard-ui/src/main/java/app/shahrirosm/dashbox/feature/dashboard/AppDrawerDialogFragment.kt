package app.shahrirosm.dashbox.feature.dashboard

import android.app.Dialog
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import app.shahrirosm.dashbox.feature.dashboard.databinding.DialogAppDrawerBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lightweight 4-column Car Launcher App Drawer (zero AppWidget memory bloat).
 */
class AppDrawerDialogFragment : DialogFragment() {

    private data class AppEntry(
        val label: String,
        val packageName: String,
        val icon: Drawable
    )

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val binding = DialogAppDrawerBinding.inflate(LayoutInflater.from(requireContext()))
        val adapter = AppAdapter { entry ->
            val launch = requireContext().packageManager.getLaunchIntentForPackage(entry.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launch)
                dismiss()
            }
        }

        binding.rvLauncherApps.layoutManager = GridLayoutManager(requireContext(), 4)
        binding.rvLauncherApps.adapter = adapter
        binding.btnCloseDrawer.setOnClickListener { dismiss() }

        lifecycleScope.launch {
            val apps = loadInstalledApps()
            adapter.submitList(apps)
        }

        return AlertDialog.Builder(requireContext())
            .setView(binding.root)
            .create()
    }

    private suspend fun loadInstalledApps(): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = requireContext().packageManager
        val selfPkg = requireContext().packageName
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        @Suppress("DEPRECATION")
        val resolved = pm.queryIntentActivities(mainIntent, 0)
        resolved
            .asSequence()
            .filter { it.activityInfo.packageName != selfPkg }
            .map { info ->
                AppEntry(
                    label = info.loadLabel(pm).toString(),
                    packageName = info.activityInfo.packageName,
                    icon = info.loadIcon(pm)
                )
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
            .toList()
    }

    private class AppAdapter(
        private val onClick: (AppEntry) -> Unit
    ) : RecyclerView.Adapter<AppAdapter.VH>() {

        private var items: List<AppEntry> = emptyList()

        fun submitList(list: List<AppEntry>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_launcher_app, parent, false)
            return VH(view)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val item = items[position]
            holder.icon.setImageDrawable(item.icon)
            holder.label.text = item.label
            holder.itemView.setOnClickListener { onClick(item) }
        }

        override fun getItemCount(): Int = items.size

        class VH(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.ivAppIcon)
            val label: TextView = view.findViewById(R.id.tvAppLabel)
        }
    }
}
