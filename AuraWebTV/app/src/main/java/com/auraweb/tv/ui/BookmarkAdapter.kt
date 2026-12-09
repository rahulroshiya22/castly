package com.auraweb.tv.ui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.auraweb.tv.R
import com.auraweb.tv.data.BookmarkItem

/**
 * TV-optimized card adapter with smooth hardware-scaled D-pad focus animations.
 */
class BookmarkAdapter(
    private var items: List<BookmarkItem>,
    private var startupUrl: String,
    private val onClick: (BookmarkItem) -> Unit,
    private val onLongClick: (BookmarkItem) -> Unit
) : RecyclerView.Adapter<BookmarkAdapter.CardHolder>() {

    class CardHolder(view: View) : RecyclerView.ViewHolder(view) {
        val monogram: TextView = view.findViewById(R.id.tvMonogram)
        val title: TextView = view.findViewById(R.id.tvCardTitle)
        val url: TextView = view.findViewById(R.id.tvCardUrl)
        val tag: TextView = view.findViewById(R.id.tvCardTag)
    }

    fun submitList(newItems: List<BookmarkItem>, newStartupUrl: String) {
        items = newItems
        startupUrl = newStartupUrl
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CardHolder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_bookmark_card, parent, false)
        return CardHolder(v)
    }

    override fun onBindViewHolder(holder: CardHolder, position: Int) {
        val item = items[position]
        holder.title.text = item.title
        holder.url.text = formatHost(item.url)

        val letter = item.title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "W"
        holder.monogram.text = letter
        val badgeBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 26f
            setColor(safeColor(item.accentHex))
        }
        holder.monogram.background = badgeBg

        val isStartup = startupUrl.isNotBlank() && startupUrl.equals(item.url, ignoreCase = true)
        when {
            isStartup -> {
                holder.tag.visibility = View.VISIBLE
                holder.tag.text = "STARTUP"
            }
            item.autoCategory.isNotBlank() -> {
                holder.tag.visibility = View.VISIBLE
                holder.tag.text = item.autoCategory.uppercase()
            }
            else -> {
                holder.tag.visibility = View.GONE
            }
        }

        holder.itemView.setOnClickListener { onClick(item) }
        holder.itemView.setOnLongClickListener {
            onLongClick(item)
            true
        }
        holder.itemView.setOnFocusChangeListener { v, hasFocus ->
            val target = if (hasFocus) 1.04f else 1.0f
            v.animate()
                .scaleX(target)
                .scaleY(target)
                .setDuration(140)
                .setInterpolator(DecelerateInterpolator())
                .start()
            v.elevation = if (hasFocus) 12f else 0f
        }
    }

    override fun getItemCount(): Int = items.size

    private fun formatHost(raw: String): String {
        return try {
            val u = Uri.parse(raw)
            val host = u.host?.removePrefix("www.") ?: raw
            val path = u.path?.takeIf { it.length > 1 } ?: ""
            "$host$path"
        } catch (_: Exception) {
            raw
        }
    }

    private fun safeColor(hex: String): Int {
        return try {
            Color.parseColor(hex)
        } catch (_: Exception) {
            Color.parseColor("#22D3EE")
        }
    }
}
