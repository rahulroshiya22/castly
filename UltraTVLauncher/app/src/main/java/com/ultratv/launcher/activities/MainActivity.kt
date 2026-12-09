package com.ultratv.launcher.activities

import android.app.ActivityManager
import android.app.AlertDialog
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import android.view.inputmethod.InputMethodManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.ultratv.launcher.R
import com.ultratv.launcher.UltraTVApp
import com.ultratv.launcher.adapters.AppAdapter
import com.ultratv.launcher.adapters.InputSourceAdapter
import com.ultratv.launcher.adapters.QuickTool
import com.ultratv.launcher.adapters.QuickToolAdapter
import com.ultratv.launcher.models.AppInfo
import com.ultratv.launcher.models.InputSourceInfo
import com.ultratv.launcher.models.InputType
import com.ultratv.launcher.receivers.PackageChangeReceiver
import com.ultratv.launcher.services.KeyboardBridgeService
import com.ultratv.launcher.services.WebServerService
import com.ultratv.launcher.utils.Constants
import com.ultratv.launcher.utils.SleepTimerManager
import com.ultratv.launcher.utils.SystemUtils
import com.ultratv.launcher.utils.TvInputHelper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
        private const val REQUEST_PICK_FAVORITE = 1001

        const val ACTION_LAUNCH_APP = "com.ultratv.LAUNCH_APP"
        const val ACTION_SWITCH_INPUT = "com.ultratv.SWITCH_INPUT"
        const val ACTION_OPEN_SETTING = "com.ultratv.OPEN_SETTING"
        const val ACTION_OPEN_URL = "com.ultratv.OPEN_URL"
        const val ACTION_CLEAN_RAM = "com.ultratv.CLEAN_RAM"
    }

    // Status bar views
    private lateinit var tvTime: TextView
    private lateinit var tvDate: TextView
    private lateinit var tvWifi: TextView
    private lateinit var tvRam: TextView
    private lateinit var tvStorage: TextView
    private lateinit var tvIp: TextView
    private lateinit var tvPhoneUrl: TextView
    private lateinit var tvNoRecent: TextView

    // Rows
    private lateinit var rvInputSources: RecyclerView
    private lateinit var rvFavorites: RecyclerView
    private lateinit var rvQuickTools: RecyclerView
    private lateinit var rvRecent: RecyclerView

    // Adapters
    private lateinit var inputSourceAdapter: InputSourceAdapter
    private lateinit var favoritesAdapter: AppAdapter
    private lateinit var quickToolAdapter: QuickToolAdapter
    private lateinit var recentAdapter: AppAdapter

    private val favoriteApps = mutableListOf<AppInfo>()
    private val recentApps = mutableListOf<AppInfo>()

    private val handler = Handler(Looper.getMainLooper())
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val packageChangeReceiver = PackageChangeReceiver()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var sleepTimerSuffix = ""

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())

    private val clockRunnable = object : Runnable {
        override fun run() {
            updateTimeAndDate()
            handler.postDelayed(this, 60_000L)
        }
    }

    private val systemStatsRunnable = object : Runnable {
        override fun run() {
            updateSystemStatus()
            handler.postDelayed(this, 10_000L)
        }
    }

    private val localCommandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handleCommandIntent(intent)
        }
    }

    private val remoteCommandReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handleCommandIntent(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupRows()
        startCompanionServices()
        registerReceivers()
        registerNetworkWatcher()
        SleepTimerManager.setListener { remSec ->
            sleepTimerSuffix = if (remSec > 0L) "  |  ${SleepTimerManager.formatRemaining()}" else ""
            runOnUiThread {
                if (!isFinishing) updateTimeAndDate()
            }
        }

        updateTimeAndDate()
        updateSystemStatus()
        loadFavorites()
        loadRecentApps()

        // Set initial D-pad focus on the first input source item
        rvInputSources.post {
            rvInputSources.findViewHolderForAdapterPosition(0)?.itemView?.requestFocus()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent != null) {
            setIntent(intent)
            handleCommandIntent(intent)
        }
        loadFavorites()
        loadRecentApps()
    }

    override fun onResume() {
        super.onResume()
        updateTimeAndDate()
        updateSystemStatus()
        loadFavorites()
        loadRecentApps()

        handler.removeCallbacks(clockRunnable)
        handler.postDelayed(clockRunnable, 60_000L)

        handler.removeCallbacks(systemStatsRunnable)
        handler.postDelayed(systemStatsRunnable, 10_000L)
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(clockRunnable)
        handler.removeCallbacks(systemStatsRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        SleepTimerManager.setListener(null)
        unregisterNetworkWatcher()
        try {
            LocalBroadcastManager.getInstance(this).unregisterReceiver(localCommandReceiver)
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering local receiver", e)
        }
        try {
            unregisterReceiver(remoteCommandReceiver)
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering remote receiver", e)
        }
        try {
            unregisterReceiver(packageChangeReceiver)
        } catch (e: Exception) {
            Log.w(TAG, "Error unregistering package receiver", e)
        }
        executor.shutdownNow()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_PICK_FAVORITE && resultCode == RESULT_OK && data != null) {
            val pkg = data.getStringExtra("packageName")
                ?: data.getStringExtra("package_name")
            if (!pkg.isNullOrEmpty()) {
                UltraTVApp.getInstance().addFavorite(pkg)
                loadFavorites()
            }
        }
    }

    override fun onBackPressed() {
        // Intentionally do nothing: this activity is the home screen launcher
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun bindViews() {
        tvTime = findViewById(R.id.tvTime)
        tvDate = findViewById(R.id.tvDate)
        tvWifi = findViewById(R.id.tvWifi)
        tvRam = findViewById(R.id.tvRam)
        tvStorage = findViewById(R.id.tvStorage)
        tvIp = findViewById(R.id.tvIp)
        tvPhoneUrl = findViewById(R.id.tvPhoneUrl)
        tvNoRecent = findViewById(R.id.tvNoRecent)

        rvInputSources = findViewById(R.id.rvInputSources)
        rvFavorites = findViewById(R.id.rvFavorites)
        rvQuickTools = findViewById(R.id.rvQuickTools)
        rvRecent = findViewById(R.id.rvRecent)
    }

    private fun setupRows() {
        // Row 1: Input Sources
        val inputSources = listOf(
            InputSourceInfo("av", "AV", InputType.AV, R.drawable.ic_av, "com.android.tv.action.INPUT_AV"),
            InputSourceInfo("hdmi1", "HDMI 1", InputType.HDMI1, R.drawable.ic_hdmi, "com.android.tv.action.INPUT_HDMI1"),
            InputSourceInfo("hdmi2", "HDMI 2", InputType.HDMI2, R.drawable.ic_hdmi, "com.android.tv.action.INPUT_HDMI2"),
            InputSourceInfo("hdmi3", "HDMI 3", InputType.HDMI3, R.drawable.ic_hdmi, "com.android.tv.action.INPUT_HDMI3"),
            InputSourceInfo("usb", "USB", InputType.USB, R.drawable.ic_usb, "com.android.tv.action.INPUT_USB")
        )
        inputSourceAdapter = InputSourceAdapter(inputSources) { source ->
            switchInputSource(source)
        }
        rvInputSources.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvInputSources.adapter = inputSourceAdapter

        // Row 2: Favorite Apps
        favoritesAdapter = AppAdapter(
            apps = favoriteApps,
            showAddButton = true,
            isFavoritesRow = true,
            onAddClick = {
                val intent = Intent(this, AppDrawerActivity::class.java).apply {
                    putExtra("pick_favorite", true)
                }
                @Suppress("DEPRECATION")
                startActivityForResult(intent, REQUEST_PICK_FAVORITE)
            },
            onRemoveFavorite = { app ->
                UltraTVApp.getInstance().removeFavorite(app.packageName)
                Toast.makeText(this, "Removed ${app.appName} from Favorites", Toast.LENGTH_SHORT).show()
                loadFavorites()
            }
        )
        rvFavorites.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvFavorites.adapter = favoritesAdapter

        // Row 3: Quick Tools (8 buttons)
        val quickTools = listOf(
            QuickTool("Mirror", R.drawable.ic_mirror) {
                val ip = SystemUtils.getDeviceIpAddress(this)
                val intent = Intent(this, MirrorActivity::class.java).apply {
                    putExtra("companion_url", "http://$ip:${Constants.WEB_SERVER_PORT}")
                }
                startActivity(intent)
            },
            QuickTool("Files", R.drawable.ic_files) {
                startActivity(Intent(this, FileManagerActivity::class.java))
            },
            QuickTool("Keyboard", R.drawable.ic_keyboard) {
                openKeyboardHelper()
            },
            QuickTool("Browser", R.drawable.ic_browser) {
                startActivity(Intent(this, BrowserActivity::class.java))
            },
            QuickTool("Settings", R.drawable.ic_settings) {
                startActivity(Intent(this, SettingsExplorerActivity::class.java))
            },
            QuickTool("Clean RAM", R.drawable.ic_clean) {
                cleanRam()
            },
            QuickTool("System Info", R.drawable.ic_info) {
                startActivity(Intent(this, SystemInfoActivity::class.java))
            },
            QuickTool("Sleep Timer", R.drawable.ic_clean) {
                showSleepTimerDialog()
            },
            QuickTool("All Apps", R.drawable.ic_apps) {
                startActivity(Intent(this, AppDrawerActivity::class.java))
            }
        )
        quickToolAdapter = QuickToolAdapter(quickTools)
        rvQuickTools.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvQuickTools.adapter = quickToolAdapter

        // Row 4: Recent Apps
        recentAdapter = AppAdapter(
            apps = recentApps,
            showAddButton = false,
            isFavoritesRow = false
        )
        rvRecent.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rvRecent.adapter = recentAdapter
    }

    private fun startCompanionServices() {
        try {
            val webIntent = Intent(this, WebServerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(webIntent)
            } else {
                startService(webIntent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start WebServerService", e)
        }
        try {
            val wsIntent = Intent(this, KeyboardBridgeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(wsIntent)
            } else {
                startService(wsIntent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start KeyboardBridgeService", e)
        }
    }

    private fun registerReceivers() {
        val localFilter = IntentFilter().apply {
            addAction(PackageChangeReceiver.ACTION_APPS_CHANGED)
            addAction(ACTION_LAUNCH_APP)
            addAction(ACTION_SWITCH_INPUT)
            addAction(ACTION_OPEN_SETTING)
            addAction(ACTION_OPEN_URL)
            addAction(ACTION_CLEAN_RAM)
        }
        LocalBroadcastManager.getInstance(this).registerReceiver(localCommandReceiver, localFilter)

        val remoteFilter = IntentFilter().apply {
            addAction(ACTION_LAUNCH_APP)
            addAction(ACTION_SWITCH_INPUT)
            addAction(ACTION_OPEN_SETTING)
            addAction(ACTION_OPEN_URL)
            addAction(ACTION_CLEAN_RAM)
        }
        registerReceiver(remoteCommandReceiver, remoteFilter)

        val packageFilter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        registerReceiver(packageChangeReceiver, packageFilter)
    }

    private fun handleCommandIntent(intent: Intent) {
        when (intent.action) {
            PackageChangeReceiver.ACTION_APPS_CHANGED -> {
                loadFavorites()
                loadRecentApps()
            }
            ACTION_LAUNCH_APP -> {
                val pkg = intent.getStringExtra("packageName")
                    ?: intent.getStringExtra("package_name")
                if (!pkg.isNullOrEmpty()) {
                    launchPackage(pkg)
                }
            }
            ACTION_SWITCH_INPUT -> {
                val inputName = intent.getStringExtra("inputSource")
                    ?: intent.getStringExtra("input_source")
                if (!inputName.isNullOrEmpty()) {
                    switchInputByName(inputName)
                }
            }
            ACTION_OPEN_SETTING -> {
                val settingAction = intent.getStringExtra("settingAction")
                    ?: intent.getStringExtra("setting_action")
                if (!settingAction.isNullOrEmpty()) {
                    SystemUtils.openHiddenSetting(this, settingAction)
                } else {
                    startActivity(Intent(this, SettingsExplorerActivity::class.java))
                }
            }
            ACTION_OPEN_URL -> {
                val url = intent.getStringExtra("url")
                if (!url.isNullOrEmpty()) {
                    val browserIntent = Intent(this, BrowserActivity::class.java).apply {
                        putExtra("url", url)
                        data = Uri.parse(url)
                    }
                    startActivity(browserIntent)
                }
            }
            ACTION_CLEAN_RAM -> {
                cleanRam()
            }
        }
    }

    private fun updateTimeAndDate() {
        val now = Date()
        tvTime.text = timeFormat.format(now)
        tvDate.text = dateFormat.format(now) + sleepTimerSuffix
    }

    private fun registerNetworkWatcher() {
        try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    handler.postDelayed({ if (!isFinishing) updateSystemStatus() }, 800L)
                }
                override fun onLinkPropertiesChanged(network: Network, linkProperties: android.net.LinkProperties) {
                    handler.post { if (!isFinishing) updateSystemStatus() }
                }
                override fun onLost(network: Network) {
                    handler.post { if (!isFinishing) updateSystemStatus() }
                }
            }
            networkCallback = cb
            cm.registerNetworkCallback(NetworkRequest.Builder().build(), cb)
        } catch (e: Exception) {
            Log.w(TAG, "Network watcher unavailable", e)
        }
    }

    private fun unregisterNetworkWatcher() {
        try {
            val cb = networkCallback ?: return
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.unregisterNetworkCallback(cb)
        } catch (_: Exception) {
        }
        networkCallback = null
    }

    private fun showSleepTimerDialog() {
        val options = arrayOf("15 Minutes", "30 Minutes", "60 Minutes", "90 Minutes", "Cancel Timer")
        AlertDialog.Builder(this)
            .setTitle("TV Sleep Timer")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> SleepTimerManager.startTimer(this, 15)
                    1 -> SleepTimerManager.startTimer(this, 30)
                    2 -> SleepTimerManager.startTimer(this, 60)
                    3 -> SleepTimerManager.startTimer(this, 90)
                    4 -> SleepTimerManager.cancelTimer(false, this)
                }
            }
            .show()
    }

    private fun updateSystemStatus() {
        val memInfo = SystemUtils.getMemoryInfo(this)
        val freeRamMB = (memInfo.second - memInfo.first).coerceAtLeast(0L)
        tvRam.text = "${freeRamMB}MB"

        val storageInfo = SystemUtils.getStorageInfo()
        val freeStorageMB = (storageInfo.second - storageInfo.first).coerceAtLeast(0L)
        tvStorage.text = if (freeStorageMB >= 1024L) {
            String.format(Locale.getDefault(), "%.1fGB", freeStorageMB / 1024f)
        } else {
            "${freeStorageMB}MB"
        }

        val ip = SystemUtils.getDeviceIpAddress(this)
        tvIp.text = ip
        val connected = KeyboardBridgeService.isClientConnected()
        tvPhoneUrl.text = if (connected) "● Phone Synced ($ip)" else "📱 http://$ip:${Constants.WEB_SERVER_PORT}"
        tvPhoneUrl.setTextColor(
            android.graphics.Color.parseColor(if (connected) "#34D399" else "#38BDF8")
        )

        tvWifi.text = getWifiStatusText().replace("WiFi ", "")
    }

    private fun getWifiStatusText(): String {
        return try {
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(network)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                "Ethernet"
            } else {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                if (!wm.isWifiEnabled) {
                    "WiFi Off"
                } else {
                    val info = wm.connectionInfo
                    val rssi = info?.rssi ?: -127
                    if (rssi <= -100) {
                        "No WiFi"
                    } else {
                        val level = WifiManager.calculateSignalLevel(rssi, 5)
                        val percent = level * 25
                        "WiFi $percent%"
                    }
                }
            }
        } catch (e: Exception) {
            "WiFi"
        }
    }

    private fun loadFavorites() {
        executor.execute {
            val favPackages = UltraTVApp.getInstance().getFavoritePackages()
            val pm = packageManager
            val loaded = mutableListOf<AppInfo>()

            for (pkg in favPackages) {
                try {
                    val appInfo = pm.getApplicationInfo(pkg, 0)
                    val name = pm.getApplicationLabel(appInfo).toString()
                    val icon = try {
                        pm.getApplicationIcon(appInfo)
                    } catch (e: Exception) {
                        null
                    }
                    loaded.add(
                        AppInfo(
                            packageName = pkg,
                            appName = name,
                            icon = icon,
                            isSystemApp = (appInfo.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0,
                            lastUsedTime = 0L,
                            appSize = 0L
                        )
                    )
                } catch (e: PackageManager.NameNotFoundException) {
                    // Package was uninstalled; skip
                }
            }

            runOnUiThread {
                favoritesAdapter.updateApps(loaded)
            }
        }
    }

    private fun loadRecentApps() {
        executor.execute {
            val loaded = queryRecentApps(8)
            runOnUiThread {
                recentAdapter.updateApps(loaded)
                tvNoRecent.visibility = if (loaded.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
            }
        }
    }

    private fun queryRecentApps(limit: Int): List<AppInfo> {
        val pm = packageManager
        val result = mutableListOf<AppInfo>()
        val seen = HashSet<String>()
        seen.add(packageName)

        // 1. Try UsageStatsManager (API 21+)
        try {
            val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
            val end = System.currentTimeMillis()
            val start = end - 1000L * 60L * 60L * 24L * 7L // last 7 days
            val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start, end)
            if (!stats.isNullOrEmpty()) {
                val sorted = stats
                    .filter { it.lastTimeUsed > 0L && !seen.contains(it.packageName) }
                    .sortedByDescending { it.lastTimeUsed }

                for (stat in sorted) {
                    val pkg = stat.packageName
                    if (seen.contains(pkg)) continue
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                        ?: pm.getLeanbackLaunchIntentForPackage(pkg)
                        ?: continue
                    if (launchIntent.component == null) continue

                    val app = buildAppInfo(pm, pkg, stat.lastTimeUsed) ?: continue
                    seen.add(pkg)
                    result.add(app)
                    if (result.size >= limit) return result
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "UsageStatsManager query failed", e)
        }

        // 2. Fallback to ActivityManager.getRecentTasks on API 28
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            @Suppress("DEPRECATION")
            val tasks = am.getRecentTasks(limit * 2, ActivityManager.RECENT_IGNORE_UNAVAILABLE)
            if (!tasks.isNullOrEmpty()) {
                for (task in tasks) {
                    val pkg = task.baseIntent.component?.packageName ?: continue
                    if (seen.contains(pkg)) continue
                    val launchIntent = pm.getLaunchIntentForPackage(pkg)
                        ?: pm.getLeanbackLaunchIntentForPackage(pkg)
                        ?: continue
                    if (launchIntent.component == null) continue

                    val app = buildAppInfo(pm, pkg, 0L) ?: continue
                    seen.add(pkg)
                    result.add(app)
                    if (result.size >= limit) return result
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "getRecentTasks failed", e)
        }

        return result
    }

    private fun buildAppInfo(pm: PackageManager, pkg: String, lastUsed: Long): AppInfo? {
        return try {
            val info = pm.getApplicationInfo(pkg, 0)
            val name = pm.getApplicationLabel(info).toString()
            val icon = try {
                pm.getApplicationIcon(info)
            } catch (e: Exception) {
                null
            }
            AppInfo(
                packageName = pkg,
                appName = name,
                icon = icon,
                isSystemApp = (info.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0,
                lastUsedTime = lastUsed,
                appSize = 0L
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun switchInputByName(inputName: String) {
        val normalized = inputName.trim().uppercase(Locale.US).replace(" ", "")
        val source = when (normalized) {
            "AV" -> InputSourceInfo("av", "AV", InputType.AV, R.drawable.ic_av, null)
            "HDMI1" -> InputSourceInfo("hdmi1", "HDMI 1", InputType.HDMI1, R.drawable.ic_hdmi, null)
            "HDMI2" -> InputSourceInfo("hdmi2", "HDMI 2", InputType.HDMI2, R.drawable.ic_hdmi, null)
            "HDMI3" -> InputSourceInfo("hdmi3", "HDMI 3", InputType.HDMI3, R.drawable.ic_hdmi, null)
            "USB" -> InputSourceInfo("usb", "USB", InputType.USB, R.drawable.ic_usb, null)
            else -> InputSourceInfo(normalized.lowercase(Locale.US), inputName, InputType.HDMI1, R.drawable.ic_hdmi, null)
        }
        switchInputSource(source)
    }

    private fun switchInputSource(source: InputSourceInfo) {
        Toast.makeText(this, "Switching to ${source.name}...", Toast.LENGTH_SHORT).show()
        executor.execute {
            val ok = TvInputHelper.switchInput(this, source.id)
            if (!ok && source.type != InputType.USB) {
                runOnUiThread {
                    AlertDialog.Builder(this)
                        .setTitle("Switch to ${source.name}")
                        .setMessage("Your TV restricts direct background input switching. Open TV Settings / Source Menu?")
                        .setPositiveButton("Open TV Settings") { _, _ ->
                            TvInputHelper.openNativeTvSettings(this)
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
        }
    }

    private fun runShellCommand(command: String) {
        try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            process.waitFor()
        } catch (e: Exception) {
            Log.w(TAG, "Shell command failed: $command", e)
        }
    }

    private fun launchPackage(pkg: String) {
        try {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
                ?: packageManager.getLeanbackLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } else {
                Toast.makeText(this, "App not found: $pkg", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Failed to launch $pkg", Toast.LENGTH_SHORT).show()
        }
    }

    private fun cleanRam() {
        executor.execute {
            val beforeMem = SystemUtils.getMemoryInfo(this)
            val killedCount = SystemUtils.killBackgroundProcesses(this)
            val afterMem = SystemUtils.getMemoryInfo(this)
            val freedMB = (beforeMem.first - afterMem.first).coerceAtLeast(0L)

            runOnUiThread {
                updateSystemStatus()
                val msg = if (freedMB > 0L) {
                    "Cleaned $killedCount apps (freed ${freedMB}MB RAM)"
                } else {
                    "Cleaned $killedCount background apps"
                }
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun openKeyboardHelper() {
        val ip = SystemUtils.getDeviceIpAddress(this)
        val url = "http://$ip:${Constants.WEB_SERVER_PORT}"
        AlertDialog.Builder(this)
            .setTitle("TV Launcher Keyboard")
            .setMessage("Phone Keyboard Bridge is active.\nOpen $url on your phone to type remotely.")
            .setPositiveButton("Select Keyboard") { _, _ ->
                try {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                } catch (e: Exception) {
                    SystemUtils.openHiddenSetting(this, Settings.ACTION_INPUT_METHOD_SETTINGS)
                }
            }
            .setNeutralButton("Keyboard Settings") { _, _ ->
                SystemUtils.openHiddenSetting(this, Settings.ACTION_INPUT_METHOD_SETTINGS)
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
