package com.ultratv.launcher.adapters

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.ultratv.launcher.R
import com.ultratv.launcher.models.InputSourceInfo
import com.ultratv.launcher.models.InputType

class InputSourceAdapter(
    private val items: List<InputSourceInfo>,
    private val onItemClick: (InputSourceInfo) -> Unit
) : RecyclerView.Adapter<InputSourceAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val icon: ImageView = view.findViewById(R.id.ivInputIcon)
        val name: TextView = view.findViewById(R.id.tvInputName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_input_source, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.icon.setImageResource(item.iconRes)
        holder.name.text = item.name

        val accentColor = when (item.type) {
            InputType.AV -> Color.parseColor("#F59E0B")
            InputType.HDMI1 -> Color.parseColor("#00E5FF")
            InputType.HDMI2 -> Color.parseColor("#34D399")
            InputType.HDMI3 -> Color.parseColor("#A78BFA")
            InputType.USB -> Color.parseColor("#F472B6")
            InputType.COMPONENT -> Color.parseColor("#60A5FA")
        }
        holder.icon.setColorFilter(accentColor)

        holder.itemView.setOnClickListener { onItemClick(item) }
        holder.itemView.setOnFocusChangeListener { v, hasFocus ->
            holder.icon.setColorFilter(if (hasFocus) Color.parseColor("#09131F") else accentColor)
            holder.name.setTextColor(if (hasFocus) Color.parseColor("#09131F") else Color.WHITE)
            val scale = if (hasFocus) 1.07f else 1.0f
            v.animate().scaleX(scale).scaleY(scale).setDuration(130).start()
        }
    }

    override fun getItemCount(): Int = items.size
}
