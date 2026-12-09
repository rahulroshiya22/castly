package com.ultratv.launcher.activities

import android.app.ActivityManager
import android.app.AlertDialog
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ultratv.launcher.R
import com.ultratv.launcher.UltraTVApp
import com.ultratv.launcher.models.AppInfo
import java.io.File
import java.util.concurrent.Executors

class AppDrawerActivity : AppCompatActivity() {

    private enum class TabFilter { ALL, USER, SYSTEM, GAMES }
    private enum class SortMode { NAME, SIZE, LAST_USED }

    private lateinit var etSearch: EditText
    private lateinit var spinnerSort: Spinner
    private lateinit var tabAll: Button
    private lateinit var tabUser: Button
    private lateinit var tabSystem: Button
    private lateinit var tabGames: Button
    private lateinit var tvAppCount: TextView
    private lateinit var rvApps: RecyclerView

    private val executor = Executors.newSingleThreadExecutor()
    private val allLoadedApps = mutableListOf<DrawerAppItem>()
    private val displayedApps = mutableListOf<DrawerAppItem>()
    private lateinit var adapter: AppGridAdapter

    private var currentTab = TabFilter.ALL
    private var currentSort = SortMode.NAME
    private var searchQuery = ""
    private var pickFavoriteMode = false

    private data class DrawerAppItem(
        val appInfo: AppInfo,
        val isGame: Boolean
    )

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            loadInstalledApps()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_app_drawer)
        pickFavoriteMode = intent?.getBooleanExtra("pick_favorite", false) == true
        title = if (pickFavoriteMode) "TV Launcher — Pick Favorite App" else getString(R.string.app_name)

        etSearch = findViewById(R.id.etSearch)
        spinnerSort = findViewById(R.id.spinnerSort)
        tabAll = findViewById(R.id.tabAll)
        tabUser = findViewById(R.id.tabUser)
        tabSystem = findViewById(R.id.tabSystem)
        tabGames = findViewById(R.id.tabGames)
        tvAppCount = findViewById(R.id.tvAppCount)
        rvApps = findViewById(R.id.rvApps)

        adapter = AppGridAdapter(displayedApps)
        rvApps.layoutManager = GridLayoutManager(this, 5)
        rvApps.adapter = adapter
        rvApps.setHasFixedSize(true)

        setupSortSpinner()
        setupTabs()
        setupSearch()

        registerReceiver(packageChangeReceiver, IntentFilter("com.ultratv.launcher.APPS_CHANGED"))
        loadInstalledApps()
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (_: Exception) {
        }
        executor.shutdownNow()
    }

    private fun setupSortSpinner() {
        val sortOptions = listOf("Name", "Size", "Last Used")
        val spinAdapter = object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            sortOptions
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                view.setTextColor(Color.WHITE)
                view.textSize = 13f
                return view
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getDropDownView(position, convertView, parent) as TextView
                view.setBackgroundColor(Color.parseColor("#2d2d44"))
                view.setTextColor(Color.WHITE)
                view.setPadding(16, 12, 16, 12)
                return view
            }
        }
        spinAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinnerSort.adapter = spinAdapter
        spinnerSort.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentSort = when (position) {
                    1 -> SortMode.SIZE
                    2 -> SortMode.LAST_USED
                    else -> SortMode.NAME
                }
                applyFiltersAndSort()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    private fun setupTabs() {
        tabAll.setOnClickListener { selectTab(TabFilter.ALL) }
        tabUser.setOnClickListener { selectTab(TabFilter.USER) }
        tabSystem.setOnClickListener { selectTab(TabFilter.SYSTEM) }
        tabGames.setOnClickListener { selectTab(TabFilter.GAMES) }
        updateTabHighlight()
    }

    private fun selectTab(tab: TabFilter) {
        currentTab = tab
        updateTabHighlight()
        applyFiltersAndSort()
    }

    private fun updateTabHighlight() {
        val activeColor = Color.parseColor("#00d2ff")
        val inactiveColor = Color.WHITE
        tabAll.setTextColor(if (currentTab == TabFilter.ALL) activeColor else inactiveColor)
        tabUser.setTextColor(if (currentTab == TabFilter.USER) activeColor else inactiveColor)
        tabSystem.setTextColor(if (currentTab == TabFilter.SYSTEM) activeColor else inactiveColor)
        tabGames.setTextColor(if (currentTab == TabFilter.GAMES) activeColor else inactiveColor)
    }

    private fun setupSearch() {
        etSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString()?.trim() ?: ""
                applyFiltersAndSort()
            }

            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun loadInstalledApps() {
        tvAppCount.text = "TV Launcher — Loading apps..."
        executor.execute {
            val pm = packageManager
            val usageMap = queryUsageStatsMap()
            val packages = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            val result = mutableListOf<DrawerAppItem>()

            for (ai in packages) {
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                val isGame = checkIsGame(ai)
                val name = try {
                    pm.getApplicationLabel(ai).toString()
                } catch (_: Exception) {
                    ai.packageName
                }
                val icon = try {
                    pm.getApplicationIcon(ai)
                } catch (_: Exception) {
                    null
                }
                val apkSize = try {
                    File(ai.sourceDir).length()
                } catch (_: Exception) {
                    0L
                }
                val lastUsed = usageMap[ai.packageName] ?: try {
                    pm.getPackageInfo(ai.packageName, 0).lastUpdateTime
                } catch (_: Exception) {
                    0L
                }

                result.add(
                    DrawerAppItem(
                        appInfo = AppInfo(
                            packageName = ai.packageName,
                            appName = name,
                            icon = icon,
                            isSystemApp = isSystem,
                            lastUsedTime = lastUsed,
                            appSize = apkSize
                        ),
                        isGame = isGame
                    )
                )
            }

            runOnUiThread {
                if (!isFinishing) {
                    allLoadedApps.clear()
                    allLoadedApps.addAll(result)
                    applyFiltersAndSort()
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun checkIsGame(ai: ApplicationInfo): Boolean {
        if ((ai.flags and ApplicationInfo.FLAG_IS_GAME) != 0) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ai.category == ApplicationInfo.CATEGORY_GAME) {
            return true
        }
        val pkg = ai.packageName.lowercase()
        return pkg.contains("game") || pkg.contains("play.games")
    }

    private fun queryUsageStatsMap(): Map<String, Long> {
        val map = HashMap<String, Long>()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return map
                val end = System.currentTimeMillis()
                val start = end - 1000L * 60 * 60 * 24 * 30
                val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
                if (stats != null) {
                    for (u in stats) {
                        val prev = map[u.packageName] ?: 0L
                        if (u.lastTimeUsed > prev) {
                            map[u.packageName] = u.lastTimeUsed
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }
        return map
    }

    private fun applyFiltersAndSort() {
        val filtered = allLoadedApps.filter { item ->
            val tabOk = when (currentTab) {
                TabFilter.ALL -> true
                TabFilter.USER -> !item.appInfo.isSystemApp
                TabFilter.SYSTEM -> item.appInfo.isSystemApp
                TabFilter.GAMES -> item.isGame
            }
            val searchOk = searchQuery.isEmpty() ||
                item.appInfo.appName.contains(searchQuery, ignoreCase = true) ||
                item.appInfo.packageName.contains(searchQuery, ignoreCase = true)
            tabOk && searchOk
        }

        val sorted = when (currentSort) {
            SortMode.NAME -> filtered.sortedBy { it.appInfo.appName.lowercase() }
            SortMode.SIZE -> filtered.sortedByDescending { it.appInfo.appSize }
            SortMode.LAST_USED -> filtered.sortedByDescending { it.appInfo.lastUsedTime }
        }

        displayedApps.clear()
        displayedApps.addAll(sorted)
        adapter.notifyDataSetChanged()
        tvAppCount.text = "TV Launcher • ${displayedApps.size} apps"
    }

    private fun launchApp(app: AppInfo) {
        if (pickFavoriteMode) {
            val resultIntent = Intent().apply {
                putExtra("packageName", app.packageName)
            }
            setResult(RESULT_OK, resultIntent)
            finish()
            return
        }
        try {
            val pm = packageManager
            val intent = pm.getLeanbackLaunchIntentForPackage(app.packageName)
                ?: pm.getLaunchIntentForPackage(app.packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                Toast.makeText(this, "${app.appName} has no launchable activity", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open ${app.appName}: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAppOptionsDialog(app: AppInfo) {
        val appInstance = try { UltraTVApp.getInstance() } catch (_: Exception) { null }
        val isFav = appInstance?.getFavoritePackages()?.contains(app.packageName) == true
        val favLabel = if (isFav) "Remove from Favorites" else "Add to Favorites"

        val options = arrayOf(
            "Open",
            "App Info",
            "Uninstall",
            "Force Stop",
            "Clear Cache",
            favLabel
        )

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("${app.appName} (${formatSize(app.appSize)})")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchApp(app)
                    1 -> openAppInfo(app.packageName)
                    2 -> uninstallApp(app)
                    3 -> forceStopApp(app)
                    4 -> clearAppCache(app)
                    5 -> {
                        if (isFav) {
                            appInstance?.removeFavorite(app.packageName)
                            Toast.makeText(this, "Removed from Favorites", Toast.LENGTH_SHORT).show()
                        } else {
                            appInstance?.addFavorite(app.packageName)
                            Toast.makeText(this, "Added to Favorites", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun openAppInfo(packageName: String) {
        try {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Cannot open App Info: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun uninstallApp(app: AppInfo) {
        if (app.isSystemApp) {
            Toast.makeText(this, "System app cannot be uninstalled normally", Toast.LENGTH_SHORT).show()
            openAppInfo(app.packageName)
            return
        }
        try {
            val intent = Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:${app.packageName}")
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Uninstall failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun forceStopApp(app: AppInfo) {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.killBackgroundProcesses(app.packageName)
            try {
                Runtime.getRuntime().exec(arrayOf("am", "force-stop", app.packageName))
            } catch (_: Exception) {
            }
            Toast.makeText(this, "Stopped ${app.appName}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Opening App Info to force stop", Toast.LENGTH_SHORT).show()
            openAppInfo(app.packageName)
        }
    }

    private fun clearAppCache(app: AppInfo) {
        try {
            if (app.packageName == packageName) {
                cacheDir.deleteRecursively()
                externalCacheDir?.deleteRecursively()
                Toast.makeText(this, "Cleared TV Launcher cache", Toast.LENGTH_SHORT).show()
            } else {
                val appCtx = createPackageContext(app.packageName, 0)
                val deleted = appCtx.cacheDir?.deleteRecursively() ?: false
                if (deleted) {
                    Toast.makeText(this, "Cleared cache for ${app.appName}", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Opening App Info to clear cache", Toast.LENGTH_SHORT).show()
                    openAppInfo(app.packageName)
                }
            }
        } catch (_: Exception) {
            Toast.makeText(this, "Opening App Info to clear cache", Toast.LENGTH_SHORT).show()
            openAppInfo(app.packageName)
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format("%.1f MB", mb)
        else String.format("%.0f KB", bytes / 1024.0)
    }

    private inner class AppGridAdapter(
        private val items: List<DrawerAppItem>
    ) : RecyclerView.Adapter<AppGridAdapter.ViewHolder>() {

        inner class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val icon: ImageView = view.findViewById(R.id.ivDrawerAppIcon)
            val name: TextView = view.findViewById(R.id.tvDrawerAppName)
            val size: TextView = view.findViewById(R.id.tvDrawerAppSize)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val v = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_app_drawer, parent, false)
            return ViewHolder(v)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val app = items[position].appInfo
            holder.icon.setImageDrawable(app.icon)
            holder.name.text = app.appName
            holder.size.text = formatSize(app.appSize)

            holder.itemView.setOnClickListener { launchApp(app) }
            holder.itemView.setOnLongClickListener {
                showAppOptionsDialog(app)
                true
            }
            holder.itemView.setOnKeyListener { _, keyCode, event ->
                if (event.action == KeyEvent.ACTION_DOWN && keyCode == KeyEvent.KEYCODE_MENU) {
                    showAppOptionsDialog(app)
                    true
                } else {
                    false
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }
}
