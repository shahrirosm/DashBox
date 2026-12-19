package app.shahrirosm.dashbox.feature.radio

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import app.shahrirosm.dashbox.core.model.RadioStation

class RadioStationAdapter(
    private val onStationClicked: (RadioStation) -> Unit
) : RecyclerView.Adapter<RadioStationAdapter.StationViewHolder>() {

    private var stations: List<RadioStation> = emptyList()
    private var playingStationId: String? = null

    fun submitList(items: List<RadioStation>) {
        stations = items
        notifyDataSetChanged()
    }

    fun setPlayingStationId(stationId: String?) {
        if (stationId == playingStationId) return
        val prevIdx = stations.indexOfFirst { it.id == playingStationId }
        val newIdx = stations.indexOfFirst { it.id == stationId }
        playingStationId = stationId
        if (prevIdx >= 0) notifyItemChanged(prevIdx)
        if (newIdx >= 0) notifyItemChanged(newIdx)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StationViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_radio_station, parent, false)
        return StationViewHolder(view)
    }

    override fun onBindViewHolder(holder: StationViewHolder, position: Int) {
        val station = stations[position]
        holder.name.text = station.name
        val metaParts = buildList {
            if (station.country.isNotBlank()) add(station.country)
            if (station.codec.isNotBlank()) add(station.codec)
            if (station.bitrateKbps > 0) add("${station.bitrateKbps} kbps")
            if (station.tags.isNotBlank()) add(station.tags.split(",").take(2).joinToString(" • "))
        }
        holder.meta.text = metaParts.joinToString("  ·  ").ifBlank { "Internet Stream" }
        holder.liveBadge.visibility = if (station.id == playingStationId) View.VISIBLE else View.GONE
        holder.itemView.setOnClickListener { onStationClicked(station) }
    }

    override fun getItemCount(): Int = stations.size

    class StationViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.tvStationName)
        val meta: TextView = view.findViewById(R.id.tvStationMeta)
        val liveBadge: TextView = view.findViewById(R.id.tvStationPlayingBadge)
    }
}
