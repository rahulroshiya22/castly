package com.ultratv.launcher.activities

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.ultratv.launcher.R
import com.ultratv.launcher.models.SettingItem
import com.ultratv.launcher.utils.Constants
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors

class SettingsExplorerActivity : AppCompatActivity() {

    private lateinit var lvCategories: ListView
    private lateinit var lvSettings: ListView
    private lateinit var tvCategoryTitle: TextView

    private val executor = Executors.newSingleThreadExecutor()

    private val categories = listOf(
        "TV & Factory Menus",
        "Display",
        "Sound",
        "Network",
        "Apps",
        "System",
        "Security",
        "Accessibility",
        "Developer",
        "Storage",
        "About",
        "All Activities",
        "System Properties",
        "Settings Database"
    )

    private var selectedCategoryIndex = 0
    private val currentEntries = mutableListOf<ExplorerEntry>()
    private lateinit var settingsAdapter: SettingsListAdapter
    private lateinit var categoryAdapter: CategoryAdapter

    private data class ExplorerEntry(
        val title: String,
        val description: String,
        val actionOrSubtitle: String,
        val iconRes: Int = R.drawable.ic_settings,
        val packageName: String? = null,
        val className: String? = null,
        val isIntentAction: Boolean = true
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings_explorer)
        title = "TV Launcher — Settings Explorer"

        lvCategories = findViewById(R.id.lvCategories)
        lvSettings = findViewById(R.id.lvSettings)
        tvCategoryTitle = findViewById(R.id.tvCategoryTitle)

        categoryAdapter = CategoryAdapter()
        lvCategories.adapter = categoryAdapter

        settingsAdapter = SettingsListAdapter()
        lvSettings.adapter = settingsAdapter

        lvCategories.setOnItemClickListener { _, _, position, _ ->
            selectCategory(position)
        }
        lvCategories.setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                selectCategory(position)
            }

            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        })

        lvSettings.setOnItemClickListener { _, _, position, _ ->
            val entry = currentEntries.getOrNull(position) ?: return@setOnItemClickListener
            handleEntryClick(entry)
        }

        selectCategory(0)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun selectCategory(index: Int) {
        selectedCategoryIndex = index
        categoryAdapter.notifyDataSetChanged()
        val category = categories[index]
        tvCategoryTitle.text = "TV Launcher • $category"

        when (category) {
            "TV & Factory Menus" -> loadVendorTvMenus()
            "All Activities" -> loadAllActivities()
            "System Properties" -> loadSystemProperties()
            "Settings Database" -> loadSettingsDatabase()
            else -> loadSettingsForCategory(category)
        }
    }

    private fun loadVendorTvMenus() {
        currentEntries.clear()
        currentEntries.addAll(
            listOf(
                ExplorerEntry(
                    title = "Full Android Settings",
                    description = "Open hidden standard Android Settings menu",
                    actionOrSubtitle = Settings.ACTION_SETTINGS,
                    iconRes = R.drawable.ic_settings,
                    isIntentAction = true
                ),
                ExplorerEntry(
                    title = "Android TV Settings",
                    description = "com.android.tv.settings",
                    actionOrSubtitle = "com.android.tv.settings.MainSettings",
                    iconRes = R.drawable.ic_settings,
                    packageName = "com.android.tv.settings",
                    className = "com.android.tv.settings.MainSettings",
                    isIntentAction = false
                ),
                ExplorerEntry(
                    title = "TV Picture & Hardware Settings (Hikeen)",
                    description = "Picture mode, backlight, sound & channel settings",
                    actionOrSubtitle = "com.hikeen.tvsettings.menu.SettingsActivity",
                    iconRes = R.drawable.ic_av,
                    packageName = "com.hikeen.tvsettings",
                    className = "com.hikeen.tvsettings.menu.SettingsActivity",
                    isIntentAction = false
                ),
                ExplorerEntry(
                    title = "TV System Miracast",
                    description = "Built-in HiSilicon wireless display receiver",
                    actionOrSubtitle = "com.hisilicon.miracast.activity.WelcomeActivity",
                    iconRes = R.drawable.ic_mirror,
                    packageName = "com.hisilicon.miracast",
                    className = "com.hisilicon.miracast.activity.WelcomeActivity",
                    isIntentAction = false
                ),
                ExplorerEntry(
                    title = "Hotel / Lock Menu",
                    description = "com.hikeen.hkhotelmenu (max volume, boot source lock)",
                    actionOrSubtitle = "com.hikeen.hkhotelmenu.menu.SettingsActivity",
                    iconRes = R.drawable.ic_settings,
                    packageName = "com.hikeen.hkhotelmenu",
                    className = "com.hikeen.hkhotelmenu.menu.SettingsActivity",
                    isIntentAction = false
                ),
                ExplorerEntry(
                    title = "HiSilicon TV Settings",
                    description = "com.hisilicon.tvsetting",
                    actionOrSubtitle = "com.hisilicon.tvsetting.main.SettingActivity",
                    iconRes = R.drawable.ic_settings,
                    packageName = "com.hisilicon.tvsetting",
                    className = "com.hisilicon.tvsetting.main.SettingActivity",
                    isIntentAction = false
                ),
                ExplorerEntry(
                    title = "Developer Options",
                    description = "ADB debugging, animation scale, GPU profile",
                    actionOrSubtitle = Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
                    iconRes = R.drawable.ic_settings,
                    isIntentAction = true
                ),
                ExplorerEntry(
                    title = "Accessibility Services (Enable Phone Remote)",
                    description = "Enable TV Launcher Remote Control for global navigation",
                    actionOrSubtitle = Settings.ACTION_ACCESSIBILITY_SETTINGS,
                    iconRes = R.drawable.ic_settings,
                    isIntentAction = true
                ),
                ExplorerEntry(
                    title = "Keyboards & Input (Enable Phone Keyboard)",
                    description = "Switch to TV Launcher Phone Keyboard",
                    actionOrSubtitle = Settings.ACTION_INPUT_METHOD_SETTINGS,
                    iconRes = R.drawable.ic_keyboard,
                    isIntentAction = true
                )
            )
        )
        settingsAdapter.notifyDataSetChanged()
    }

    private fun loadSettingsForCategory(category: String) {
        val extraItems = getCategorySpecificSettings(category)
        val fromConstants = Constants.HIDDEN_SETTINGS.filter {
            it.category.equals(category, ignoreCase = true)
        }

        val combined = linkedMapOf<String, ExplorerEntry>()
        for (s in fromConstants) {
            combined[s.intentAction + s.title] = ExplorerEntry(
                title = s.title,
                description = s.description,
                actionOrSubtitle = s.intentAction,
                iconRes = s.iconRes
            )
        }
        for (s in extraItems) {
            combined[s.intentAction + s.title] = ExplorerEntry(
                title = s.title,
                description = s.description,
                actionOrSubtitle = s.intentAction,
                iconRes = s.iconRes
            )
        }

        currentEntries.clear()
        currentEntries.addAll(combined.values)
        settingsAdapter.notifyDataSetChanged()
    }

    private fun getCategorySpecificSettings(category: String): List<SettingItem> {
        return when (category) {
            "Display" -> listOf(
                SettingItem("Display Settings", "Resolution, overscan, brightness", Settings.ACTION_DISPLAY_SETTINGS, R.drawable.ic_settings, "Display"),
                SettingItem("Daydream / Screensaver", "Screen saver & ambient display", Settings.ACTION_DREAM_SETTINGS, R.drawable.ic_settings, "Display"),
                SettingItem("Cast / Wireless Display", "Miracast & wireless projection", Settings.ACTION_CAST_SETTINGS, R.drawable.ic_mirror, "Display"),
                SettingItem("Night Display / Captioning", "Closed captions and display text", Settings.ACTION_CAPTIONING_SETTINGS, R.drawable.ic_settings, "Display")
            )
            "Sound" -> listOf(
                SettingItem("Sound Settings", "Volume, output & audio effects", Settings.ACTION_SOUND_SETTINGS, R.drawable.ic_settings, "Sound"),
                SettingItem("Do Not Disturb Access", "Notification policy access", Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, R.drawable.ic_settings, "Sound")
            )
            "Network" -> listOf(
                SettingItem("Wi-Fi Settings", "Connect to wireless networks", Settings.ACTION_WIFI_SETTINGS, R.drawable.ic_settings, "Network"),
                SettingItem("Wi-Fi IP / Advanced", "Static IP, MAC & advanced Wi-Fi", Settings.ACTION_WIFI_IP_SETTINGS, R.drawable.ic_settings, "Network"),
                SettingItem("Wireless & Networks", "VPN, Hotspot & network settings", Settings.ACTION_WIRELESS_SETTINGS, R.drawable.ic_settings, "Network"),
                SettingItem("Network Operator", "Mobile/carrier network settings", Settings.ACTION_NETWORK_OPERATOR_SETTINGS, R.drawable.ic_settings, "Network"),
                SettingItem("Data Usage", "Network data usage & restrictions", "android.settings.DATA_USAGE_SETTINGS", R.drawable.ic_settings, "Network")
            )
            "Apps" -> listOf(
                SettingItem("Manage Applications", "All installed apps & storage", Settings.ACTION_MANAGE_ALL_APPLICATIONS_SETTINGS, R.drawable.ic_settings, "Apps"),
                SettingItem("Usage Access", "Apps with usage stats access", Settings.ACTION_USAGE_ACCESS_SETTINGS, R.drawable.ic_settings, "Apps"),
                SettingItem("Overlay Permission", "Display over other apps", Settings.ACTION_MANAGE_OVERLAY_PERMISSION, R.drawable.ic_settings, "Apps"),
                SettingItem("Write System Settings", "Apps allowed to modify system settings", Settings.ACTION_MANAGE_WRITE_SETTINGS, R.drawable.ic_settings, "Apps"),
                SettingItem("Battery Optimization", "Ignore battery optimizations", Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, R.drawable.ic_settings, "Apps")
            )
            "System" -> listOf(
                SettingItem("Main Android Settings", "Open standard Android settings", Settings.ACTION_SETTINGS, R.drawable.ic_settings, "System"),
                SettingItem("Date & Time", "Timezone, NTP and 24-hour clock", Settings.ACTION_DATE_SETTINGS, R.drawable.ic_settings, "System"),
                SettingItem("Locale / Language", "System language selection", Settings.ACTION_LOCALE_SETTINGS, R.drawable.ic_settings, "System"),
                SettingItem("Keyboards & Input", "Virtual keyboards and IMEs", Settings.ACTION_INPUT_METHOD_SETTINGS, R.drawable.ic_keyboard, "System"),
                SettingItem("Home / Default Launcher", "Choose default home launcher", Settings.ACTION_HOME_SETTINGS, R.drawable.ic_settings, "System"),
                SettingItem("Sync & Accounts", "Manage device accounts", Settings.ACTION_SYNC_SETTINGS, R.drawable.ic_settings, "System")
            )
            "Security" -> listOf(
                SettingItem("Security Settings", "Screen lock, credentials & admins", Settings.ACTION_SECURITY_SETTINGS, R.drawable.ic_settings, "Security"),
                SettingItem("Location Settings", "GPS & location services", Settings.ACTION_LOCATION_SOURCE_SETTINGS, R.drawable.ic_settings, "Security"),
                SettingItem("Install Unknown Apps", "Unknown sources app permissions", Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, R.drawable.ic_settings, "Security"),
                SettingItem("Privacy / Backup & Reset", "Backup and factory data reset", Settings.ACTION_PRIVACY_SETTINGS, R.drawable.ic_settings, "Security")
            )
            "Accessibility" -> listOf(
                SettingItem("Accessibility Settings", "Services, talkback & magnification", Settings.ACTION_ACCESSIBILITY_SETTINGS, R.drawable.ic_settings, "Accessibility"),
                SettingItem("Captions Settings", "Subtitle size & style", Settings.ACTION_CAPTIONING_SETTINGS, R.drawable.ic_settings, "Accessibility"),
                SettingItem("Notification Listener", "Notification access services", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, R.drawable.ic_settings, "Accessibility")
            )
            "Developer" -> listOf(
                SettingItem("Developer Options", "ADB debugging, animation scale, GPU", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, R.drawable.ic_settings, "Developer"),
                SettingItem("WebView Implementation", "Select Android System WebView", Settings.ACTION_WEBVIEW_SETTINGS, R.drawable.ic_browser, "Developer"),
                SettingItem("Quick Launch Shortcuts", "Hardware keyboard shortcuts", Settings.ACTION_QUICK_LAUNCH_SETTINGS, R.drawable.ic_keyboard, "Developer")
            )
            "Storage" -> listOf(
                SettingItem("Internal Storage", "Manage internal storage & cache", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, R.drawable.ic_settings, "Storage"),
                SettingItem("SD Card / Memory Card", "External SD and USB storage", Settings.ACTION_MEMORY_CARD_SETTINGS, R.drawable.ic_settings, "Storage")
            )
            "About" -> listOf(
                SettingItem("About Device", "Model, Android version, kernel & build", Settings.ACTION_DEVICE_INFO_SETTINGS, R.drawable.ic_settings, "About"),
                SettingItem("Hard Keyboard Settings", "Physical keyboard layout", Settings.ACTION_HARD_KEYBOARD_SETTINGS, R.drawable.ic_keyboard, "About")
            )
            else -> emptyList()
        }
    }

    private fun loadAllActivities() {
        currentEntries.clear()
        currentEntries.add(ExplorerEntry("Loading all activities...", "Scanning installed packages", "", isIntentAction = false))
        settingsAdapter.notifyDataSetChanged()

        executor.execute {
            val pm = packageManager
            val entries = mutableListOf<ExplorerEntry>()
            val seen = HashSet<String>()

            // 1. Query intent activities (MAIN/LAUNCHER/DEFAULT)
            try {
                val mainIntent = Intent(Intent.ACTION_MAIN, null)
                val resolved = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
                for (ri in resolved) {
                    val act = ri.activityInfo ?: continue
                    val key = "${act.packageName}/${act.name}"
                    if (seen.add(key)) {
                        val label = try {
                            ri.loadLabel(pm).toString()
                        } catch (_: Exception) {
                            act.name.substringAfterLast('.')
                        }
                        entries.add(
                            ExplorerEntry(
                                title = label,
                                description = act.packageName,
                                actionOrSubtitle = act.name,
                                packageName = act.packageName,
                                className = act.name,
                                isIntentAction = false
                            )
                        )
                    }
                }
            } catch (_: Exception) {
            }

            // 2. Scan every installed package's activities
            try {
                @Suppress("DEPRECATION")
                val pkgs = pm.getInstalledPackages(PackageManager.GET_ACTIVITIES)
                for (pkg in pkgs) {
                    val acts = pkg.activities ?: continue
                    val appLabel = try {
                        pkg.applicationInfo?.let { pm.getApplicationLabel(it).toString() } ?: pkg.packageName
                    } catch (_: Exception) {
                        pkg.packageName
                    }
                    for (act in acts) {
                        val key = "${act.packageName}/${act.name}"
                        if (seen.add(key)) {
                            val shortName = act.name.substringAfterLast('.')
                            entries.add(
                                ExplorerEntry(
                                    title = "$appLabel: $shortName",
                                    description = "${act.packageName}${if (!act.exported) " (non-exported)" else ""}",
                                    actionOrSubtitle = act.name,
                                    packageName = act.packageName,
                                    className = act.name,
                                    isIntentAction = false
                                )
                            )
                        }
                    }
                }
            } catch (_: Exception) {
            }

            entries.sortBy { it.title.lowercase() }

            runOnUiThread {
                if (!isFinishing && categories[selectedCategoryIndex] == "All Activities") {
                    tvCategoryTitle.text = "TV Launcher • All Activities (${entries.size})"
                    currentEntries.clear()
                    currentEntries.addAll(entries)
                    settingsAdapter.notifyDataSetChanged()
                }
            }
        }
    }

    private fun loadSystemProperties() {
        currentEntries.clear()
        currentEntries.add(ExplorerEntry("Running getprop...", "Reading system properties", "", isIntentAction = false))
        settingsAdapter.notifyDataSetChanged()

        executor.execute {
            val entries = mutableListOf<ExplorerEntry>()
            try {
                val proc = Runtime.getRuntime().exec("getprop")
                val reader = BufferedReader(InputStreamReader(proc.inputStream))
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim() ?: continue
                    if (trimmed.isEmpty()) continue
                    val sep = trimmed.indexOf("]: [")
                    if (sep > 0) {
                        val key = trimmed.substring(1, sep)
                        val value = trimmed.substring(sep + 4, trimmed.length - 1)
                        entries.add(
                            ExplorerEntry(
                                title = key,
                                description = value.ifEmpty { "(empty)" },
                                actionOrSubtitle = "getprop",
                                isIntentAction = false
                            )
                        )
                    } else {
                        entries.add(ExplorerEntry(trimmed, "", "getprop", isIntentAction = false))
                    }
                }
                reader.close()
            } catch (e: Exception) {
                entries.add(ExplorerEntry("Error reading getprop", e.message ?: "Permission denied", "", isIntentAction = false))
            }

            runOnUiThread {
                if (!isFinishing && categories[selectedCategoryIndex] == "System Properties") {
                    tvCategoryTitle.text = "TV Launcher • System Properties (${entries.size})"
                    currentEntries.clear()
                    currentEntries.addAll(entries)
                    settingsAdapter.notifyDataSetChanged()
                }
            }
        }
    }

    private fun loadSettingsDatabase() {
        currentEntries.clear()
        currentEntries.add(ExplorerEntry("Reading Settings Database...", "Querying System, Secure, Global", "", isIntentAction = false))
        settingsAdapter.notifyDataSetChanged()

        executor.execute {
            val entries = mutableListOf<ExplorerEntry>()
            val tables = listOf(
                "System" to Settings.System.CONTENT_URI,
                "Secure" to Settings.Secure.CONTENT_URI,
                "Global" to Settings.Global.CONTENT_URI
            )

            for ((tableName, uri) in tables) {
                try {
                    contentResolver.query(uri, arrayOf("name", "value"), null, null, "name ASC")?.use { cursor ->
                        val nameIdx = cursor.getColumnIndex("name")
                        val valIdx = cursor.getColumnIndex("value")
                        while (cursor.moveToNext()) {
                            val k = if (nameIdx >= 0) cursor.getString(nameIdx) ?: "" else ""
                            val v = if (valIdx >= 0) cursor.getString(valIdx) ?: "(null)" else "(null)"
                            entries.add(
                                ExplorerEntry(
                                    title = "[$tableName] $k",
                                    description = v,
                                    actionOrSubtitle = uri.toString(),
                                    isIntentAction = false
                                )
                            )
                        }
                    }
                } catch (e: Exception) {
                    entries.add(
                        ExplorerEntry(
                            title = "[$tableName] Error",
                            description = e.message ?: "Unable to query",
                            actionOrSubtitle = uri.toString(),
                            isIntentAction = false
                        )
                    )
                }
            }

            runOnUiThread {
                if (!isFinishing && categories[selectedCategoryIndex] == "Settings Database") {
                    tvCategoryTitle.text = "TV Launcher • Settings Database (${entries.size})"
                    currentEntries.clear()
                    currentEntries.addAll(entries)
                    settingsAdapter.notifyDataSetChanged()
                }
            }
        }
    }

    private fun handleEntryClick(entry: ExplorerEntry) {
        if (entry.packageName != null && entry.className != null) {
            try {
                val intent = Intent().apply {
                    component = ComponentName(entry.packageName, entry.className)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                startActivity(intent)
            } catch (e: Exception) {
                try {
                    Runtime.getRuntime().exec(arrayOf("am", "start", "-n", "${entry.packageName}/${entry.className}"))
                } catch (_: Exception) {
                }
                Toast.makeText(
                    this,
                    "Cannot launch ${entry.className.substringAfterLast('.')}: ${e.javaClass.simpleName}",
                    Toast.LENGTH_SHORT
                ).show()
            }
            return
        }

        if (entry.isIntentAction && entry.actionOrSubtitle.isNotEmpty()) {
            try {
                val intent = Intent(entry.actionOrSubtitle)
                if (entry.actionOrSubtitle == Settings.ACTION_APPLICATION_DETAILS_SETTINGS ||
                    entry.actionOrSubtitle == Settings.ACTION_MANAGE_OVERLAY_PERMISSION ||
                    entry.actionOrSubtitle == Settings.ACTION_MANAGE_WRITE_SETTINGS ||
                    entry.actionOrSubtitle == Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES
                ) {
                    intent.data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(this, "Not available on this TV: ${entry.actionOrSubtitle}", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "${entry.title} = ${entry.description}", Toast.LENGTH_SHORT).show()
        }
    }

    private inner class CategoryAdapter : BaseAdapter() {
        override fun getCount(): Int = categories.size
        override fun getItem(position: Int): String = categories[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val tv = (convertView as? TextView) ?: TextView(this@SettingsExplorerActivity).apply {
                setPadding(20, 18, 16, 18)
                textSize = 15f
            }
            val selected = position == selectedCategoryIndex
            tv.text = categories[position]
            tv.setTextColor(if (selected) Color.parseColor("#00d2ff") else Color.WHITE)
            tv.setBackgroundColor(if (selected) Color.parseColor("#2d2d44") else Color.TRANSPARENT)
            return tv
        }
    }

    private inner class SettingsListAdapter : BaseAdapter() {
        override fun getCount(): Int = currentEntries.size
        override fun getItem(position: Int): ExplorerEntry = currentEntries[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(this@SettingsExplorerActivity)
                .inflate(R.layout.item_setting, parent, false)
            val entry = currentEntries[position]
            view.findViewById<ImageView>(R.id.ivSettingIcon).setImageResource(entry.iconRes)
            view.findViewById<TextView>(R.id.tvSettingTitle).text = entry.title
            view.findViewById<TextView>(R.id.tvSettingDesc).text = entry.description
            view.findViewById<TextView>(R.id.tvSettingAction).text = entry.actionOrSubtitle
            return view
        }
    }
}
