package app.shahrirosm.dashbox.feature.media

import android.graphics.Typeface
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import app.shahrirosm.dashbox.core.model.LyricLine

class LyricsAdapter(
    private val onLineClicked: (LyricLine) -> Unit
) : RecyclerView.Adapter<LyricsAdapter.LineViewHolder>() {

    private var lines: List<LyricLine> = emptyList()
    private var activeIndex: Int = -1

    fun submitLines(newLines: List<LyricLine>) {
        lines = newLines
        activeIndex = -1
        notifyDataSetChanged()
    }

    fun setActiveIndex(newIndex: Int): Boolean {
        if (newIndex == activeIndex) return false
        val previous = activeIndex
        activeIndex = newIndex
        if (previous in lines.indices) notifyItemChanged(previous)
        if (newIndex in lines.indices) notifyItemChanged(newIndex)
        return true
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_lyric_line, parent, false) as TextView
        return LineViewHolder(view)
    }

    override fun onBindViewHolder(holder: LineViewHolder, position: Int) {
        val line = lines[position]
        val isActive = position == activeIndex
        val tv = holder.textView
        tv.text = line.text

        if (isActive) {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            tv.setTypeface(Typeface.DEFAULT_BOLD)
            tv.setTextColor(ContextCompat.getColor(tv.context, R.color.dash_accent_soft_text))
            tv.setBackgroundResource(R.drawable.bg_dash_active_lyric)
        } else {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            tv.setTypeface(Typeface.DEFAULT)
            tv.setTextColor(ContextCompat.getColor(tv.context, R.color.dash_text_dim))
            tv.setBackgroundColor(0x00000000)
        }

        tv.setOnClickListener { onLineClicked(line) }
    }

    override fun getItemCount(): Int = lines.size

    class LineViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)
}
