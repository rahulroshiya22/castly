package com.ultratv.launcher.adapters

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.provider.Settings
import android.util.LruCache
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.cardview.widget.CardView
import androidx.palette.graphics.Palette
import androidx.recyclerview.widget.RecyclerView
import com.ultratv.launcher.R
import com.ultratv.launcher.models.AppInfo

class AppAdapter(
    private val apps: MutableList<AppInfo>,
    private val showAddButton: Boolean = false,
    private val isFavoritesRow: Boolean = false,
    private val onAddClick: (() -> Unit)? = null,
    private val onRemoveFavorite: ((AppInfo) -> Unit)? = null
) : RecyclerView.Adapter<AppAdapter.ViewHolder>() {

    companion object {
        private const val VIEW_TYPE_APP = 0
        private const val VIEW_TYPE_ADD = 1
        private val colorCache = LruCache<String, Int>(40)
    }

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val cardView: CardView = view as CardView
        val container: LinearLayout = view.findViewById(R.id.cardAppContainer)
        val icon: ImageView = view.findViewById(R.id.ivAppIcon)
        val name: TextView = view.findViewById(R.id.tvAppName)
    }

    override fun getItemViewType(position: Int): Int {
        return if (showAddButton && position == apps.size) VIEW_TYPE_ADD else VIEW_TYPE_APP
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_app, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        if (getItemViewType(position) == VIEW_TYPE_ADD) {
            holder.icon.setImageResource(R.drawable.ic_add)
            holder.name.text = "Add App"
            applyCardStyle(holder.container, Color.parseColor("#0EA5E9"), false)
            holder.cardView.setOnClickListener { onAddClick?.invoke() }
            holder.cardView.setOnLongClickListener(null)
            holder.cardView.setOnFocusChangeListener { v, hasFocus ->
                applyCardStyle(holder.container, Color.parseColor("#0EA5E9"), hasFocus)
                animateFocus(v, hasFocus)
            }
            return
        }

        val app = apps[position]
        if (app.icon != null) {
            holder.icon.setImageDrawable(app.icon)
        } else {
            holder.icon.setImageResource(android.R.drawable.sym_def_app_icon)
        }
        holder.name.text = app.appName

        val baseColor = resolveAppColor(app)
        applyCardStyle(holder.container, baseColor, holder.cardView.hasFocus())

        holder.cardView.setOnClickListener { view -> launchApp(view.context, app) }
        holder.cardView.setOnLongClickListener { view ->
            showAppOptionsDialog(view.context, app)
            true
        }
        holder.cardView.setOnFocusChangeListener { v, hasFocus ->
            applyCardStyle(holder.container, baseColor, hasFocus)
            animateFocus(v, hasFocus)
        }
    }

    override fun getItemCount(): Int = if (showAddButton) apps.size + 1 else apps.size

    fun updateApps(newApps: List<AppInfo>) {
        apps.clear()
        apps.addAll(newApps)
        notifyDataSetChanged()
    }

    private fun animateFocus(v: View, hasFocus: Boolean) {
        val scale = if (hasFocus) 1.08f else 1.0f
        v.animate().scaleX(scale).scaleY(scale).setDuration(140).start()
        (v as? CardView)?.cardElevation = if (hasFocus) 16f else 4f
    }

    private fun resolveAppColor(app: AppInfo): Int {
        colorCache.get(app.packageName)?.let { return it }
        val fallback = Color.parseColor("#1E3A8A")
        val drawable = app.icon ?: return fallback
        return try {
            val bmp = drawableToTinyBitmap(drawable)
            val palette = Palette.from(bmp).maximumColorCount(8).generate()
            if (drawable !is BitmapDrawable) bmp.recycle()
            val picked = palette.getVibrantColor(
                palette.getDominantColor(fallback)
            )
            colorCache.put(app.packageName, picked)
            picked
        } catch (_: Exception) {
            fallback
        }
    }

    private fun drawableToTinyBitmap(drawable: Drawable): Bitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return Bitmap.createScaledBitmap(drawable.bitmap, 24, 24, false)
        }
        val bmp = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, 24, 24)
        drawable.draw(canvas)
        return bmp
    }

    private fun applyCardStyle(container: LinearLayout, accent: Int, focused: Boolean) {
        val topAlpha = if (focused) 0x88 else 0x45
        val botAlpha = if (focused) 0xCC else 0xD8
        val startCol = Color.argb(topAlpha, Color.red(accent), Color.green(accent), Color.blue(accent))
        val endCol = Color.argb(botAlpha, 15, 23, 42)
        val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(startCol, endCol))
        bg.cornerRadius = 20f
        if (focused) {
            bg.setStroke(4, Color.parseColor("#00E5FF"))
        } else {
            bg.setStroke(2, Color.argb(0x38, 255, 255, 255))
        }
        container.background = bg
    }

    private fun launchApp(context: Context, app: AppInfo) {
        try {
            val pm = context.packageManager
            val launchIntent = pm.getLeanbackLaunchIntentForPackage(app.packageName)
                ?: pm.getLaunchIntentForPackage(app.packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
            } else {
                Toast.makeText(context, "Cannot launch ${app.appName}", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Error launching ${app.appName}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppOptionsDialog(context: Context, app: AppInfo) {
        if (isFavoritesRow) {
            val options = arrayOf("Remove from Favorites", "App Info")
            AlertDialog.Builder(context)
                .setTitle(app.appName)
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> onRemoveFavorite?.invoke(app)
                        1 -> openAppInfo(context, app.packageName)
                    }
                }
                .show()
        } else {
            val options = arrayOf("App Info")
            AlertDialog.Builder(context)
                .setTitle(app.appName)
                .setItems(options) { _, which ->
                    if (which == 0) openAppInfo(context, app.packageName)
                }
                .show()
        }
    }

    private fun openAppInfo(context: Context, packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(context, "Cannot open app info", Toast.LENGTH_SHORT).show()
        }
    }
}
