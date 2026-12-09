package com.ultratv.launcher.adapters

import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.cardview.widget.CardView
import androidx.recyclerview.widget.RecyclerView
import com.ultratv.launcher.R

data class QuickTool(
    val name: String,
    val iconRes: Int,
    val action: () -> Unit
)

class QuickToolAdapter(
    private val tools: List<QuickTool>
) : RecyclerView.Adapter<QuickToolAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardView: CardView = view as CardView
        val icon: ImageView = view.findViewById(R.id.ivToolIcon)
        val name: TextView = view.findViewById(R.id.tvToolName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_quick_tool, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val tool = tools[position]
        holder.icon.setImageResource(tool.iconRes)
        holder.name.text = tool.name

        val tint = when {
            tool.name.contains("Mirror", true) -> Color.parseColor("#00E5FF")
            tool.name.contains("File", true) -> Color.parseColor("#F59E0B")
            tool.name.contains("Key", true) -> Color.parseColor("#A78BFA")
            tool.name.contains("Brows", true) -> Color.parseColor("#38BDF8")
            tool.name.contains("Set", true) -> Color.parseColor("#94A3B8")
            tool.name.contains("RAM", true) -> Color.parseColor("#34D399")
            tool.name.contains("Info", true) -> Color.parseColor("#60A5FA")
            tool.name.contains("Sleep", true) -> Color.parseColor("#F472B6")
            else -> Color.parseColor("#FB7185")
        }
        holder.icon.setColorFilter(tint)

        holder.cardView.setOnClickListener { tool.action.invoke() }
        holder.cardView.setOnFocusChangeListener { v, hasFocus ->
            val scale = if (hasFocus) 1.08f else 1.0f
            v.animate().scaleX(scale).scaleY(scale).setDuration(140).start()
            (v as? CardView)?.cardElevation = if (hasFocus) 14f else 3f
        }
    }

    override fun getItemCount(): Int = tools.size
}
