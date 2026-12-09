package com.ultratv.launcher.activities

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.ultratv.launcher.R
import com.ultratv.launcher.utils.SystemUtils
import java.io.File
import java.net.NetworkInterface
import java.util.concurrent.Executors

class SystemInfoActivity : AppCompatActivity() {

    private lateinit var progressRam: ProgressBar
    private lateinit var tvRamInfo: TextView
    private lateinit var btnCleanRam: Button
    private lateinit var progressStorage: ProgressBar
    private lateinit var tvStorageInfo: TextView
    private lateinit var btnClearCache: Button
    private lateinit var tvCpuInfo: TextView
    private lateinit var tvNetworkInfo: TextView
    private lateinit var tvDeviceInfo: TextView
    private lateinit var layoutTemperature: LinearLayout
    private lateinit var tvTemperature: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private var isRefreshing = false

    private val ramRefreshRunnable = object : Runnable {
        override fun run() {
            if (!isRefreshing) return
            updateRamUsage()
            updateCpuAndTempAsync()
            handler.postDelayed(this, 2000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_system_info)
        title = "TV Launcher — System Info"

        progressRam = findViewById(R.id.progressRam)
        tvRamInfo = findViewById(R.id.tvRamInfo)
        btnCleanRam = findViewById(R.id.btnCleanRam)
        progressStorage = findViewById(R.id.progressStorage)
        tvStorageInfo = findViewById(R.id.tvStorageInfo)
        btnClearCache = findViewById(R.id.btnClearCache)
        tvCpuInfo = findViewById(R.id.tvCpuInfo)
        tvNetworkInfo = findViewById(R.id.tvNetworkInfo)
        tvDeviceInfo = findViewById(R.id.tvDeviceInfo)
        layoutTemperature = findViewById(R.id.layoutTemperature)
        tvTemperature = findViewById(R.id.tvTemperature)

        btnCleanRam.setOnClickListener { cleanRam() }
        btnClearCache.setOnClickListener { clearAllCache() }

        updateRamUsage()
        updateStorageUsage()
        updateNetworkInfo()
        updateDeviceInfo()
        updateCpuAndTempAsync()
    }

    override fun onResume() {
        super.onResume()
        isRefreshing = true
        handler.removeCallbacks(ramRefreshRunnable)
        handler.postDelayed(ramRefreshRunnable, 2000L)
    }

    override fun onPause() {
        super.onPause()
        isRefreshing = false
        handler.removeCallbacks(ramRefreshRunnable)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
    }

    private fun updateRamUsage() {
        val (usedMB, totalMB) = SystemUtils.getMemoryInfo(this)
        val pct = if (totalMB > 0) ((usedMB * 100) / totalMB).toInt().coerceIn(0, 100) else 0
        progressRam.progress = pct
        val freeMB = (totalMB - usedMB).coerceAtLeast(0L)
        tvRamInfo.text = "$usedMB MB used / $totalMB MB total ($pct% • $freeMB MB free)"
    }

    private fun updateStorageUsage() {
        val (usedMB, totalMB) = SystemUtils.getStorageInfo()
        val pct = if (totalMB > 0) ((usedMB * 100) / totalMB).toInt().coerceIn(0, 100) else 0
        progressStorage.progress = pct
        val usedGB = usedMB / 1024.0
        val totalGB = totalMB / 1024.0
        val freeGB = (totalMB - usedMB).coerceAtLeast(0L) / 1024.0
        tvStorageInfo.text = String.format(
            "%.2f GB used / %.2f GB total (%d%% • %.2f GB free)",
            usedGB, totalGB, pct, freeGB
        )
    }

    private fun updateCpuAndTempAsync() {
        executor.execute {
            val usage = SystemUtils.getCpuUsage()
            val cores = Runtime.getRuntime().availableProcessors()
            val cpuHardware = readCpuInfoSummary()
            val tempC = readThermalTemperature()

            runOnUiThread {
                if (!isFinishing) {
                    tvCpuInfo.text = String.format(
                        "Cores: %d • Live Load: %.1f%%\nABI: %s\n%s",
                        cores,
                        usage,
                        Build.SUPPORTED_ABIS.joinToString(", "),
                        cpuHardware
                    )
                    if (tempC != null) {
                        layoutTemperature.visibility = View.VISIBLE
                        tvTemperature.text = String.format("%.1f °C", tempC)
                    } else {
                        layoutTemperature.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun readCpuInfoSummary(): String {
        return try {
            val lines = File("/proc/cpuinfo").readLines()
            val hw = lines.firstOrNull { it.startsWith("Hardware", ignoreCase = true) }
                ?.substringAfter(":")?.trim()
            val model = lines.firstOrNull { it.startsWith("model name", ignoreCase = true) || it.startsWith("Processor", ignoreCase = true) }
                ?.substringAfter(":")?.trim()
            buildString {
                if (!model.isNullOrEmpty()) append("Processor: $model")
                if (!hw.isNullOrEmpty()) {
                    if (isNotEmpty()) append(" • ")
                    append("Hardware: $hw")
                }
                if (isEmpty()) append("Architecture: ${System.getProperty("os.arch") ?: "ARM"}")
            }
        } catch (_: Exception) {
            "Architecture: ${System.getProperty("os.arch") ?: "ARM"}"
        }
    }

    private fun readThermalTemperature(): Float? {
        val paths = listOf(
            "/sys/class/thermal/thermal_zone0/temp",
            "/sys/class/thermal/thermal_zone1/temp",
            "/sys/devices/virtual/thermal/thermal_zone0/temp",
            "/sys/class/hwmon/hwmon0/temp1_input"
        )
        for (p in paths) {
            try {
                val f = File(p)
                if (f.exists() && f.canRead()) {
                    val raw = f.readText().trim().toFloatOrNull() ?: continue
                    return if (raw > 1000f) raw / 1000f else raw
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    private fun updateNetworkInfo() {
        val ip = SystemUtils.getDeviceIpAddress(this)
        var mac = "Unavailable"
        var ssid = "N/A (Ethernet / Disconnected)"
        var signal = "N/A"

        try {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val info = wm.connectionInfo
            if (info != null) {
                val rawSsid = info.ssid
                if (!rawSsid.isNullOrEmpty() && rawSsid != "<unknown ssid>") {
                    ssid = rawSsid.removePrefix("\"").removeSuffix("\"")
                }
                if (info.rssi > -127) {
                    val level = WifiManager.calculateSignalLevel(info.rssi, 5)
                    signal = "${info.rssi} dBm ($level/4 bars • ${info.linkSpeed} Mbps)"
                }
                val wifiMac = info.macAddress
                if (!wifiMac.isNullOrEmpty() && wifiMac != "02:00:00:00:00:00") {
                    mac = wifiMac
                }
            }
        } catch (_: Exception) {
        }

        if (mac == "Unavailable") {
            mac = getHardwareMacAddress()
        }

        tvNetworkInfo.text = buildString {
            appendLine("IP Address: $ip")
            appendLine("MAC Address: $mac")
            appendLine("Wi-Fi SSID: $ssid")
            append("Signal Strength: $signal")
        }
    }

    private fun getHardwareMacAddress(): String {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                if (iface.isLoopback) continue
                val hw = iface.hardwareAddress ?: continue
                if (hw.isNotEmpty()) {
                    return hw.joinToString(":") { String.format("%02X", it) }
                }
            }
        } catch (_: Exception) {
        }
        return "02:00:00:00:00:00"
    }

    private fun updateDeviceInfo() {
        val info = SystemUtils.getDeviceInfo()
        val kernel = try {
            File("/proc/version").readText().trim().substringBefore(" (")
        } catch (_: Exception) {
            System.getProperty("os.version") ?: "Unknown"
        }

        tvDeviceInfo.text = buildString {
            appendLine("App: TV Launcher by Rahul OP")
            for ((k, v) in info) {
                appendLine("$k: $v")
            }
            append("Kernel: $kernel")
        }
    }

    private fun cleanRam() {
        val (beforeUsed, _) = SystemUtils.getMemoryInfo(this)
        val killed = SystemUtils.killBackgroundProcesses(this)
        System.gc()
        val (afterUsed, _) = SystemUtils.getMemoryInfo(this)
        val freed = (beforeUsed - afterUsed).coerceAtLeast(0L)
        updateRamUsage()
        Toast.makeText(
            this,
            "Killed $killed background apps • Freed $freed MB RAM",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun clearAllCache() {
        executor.execute {
            var clearedBytes = 0L
            clearedBytes += dirSize(cacheDir)
            cacheDir.deleteRecursively()
            externalCacheDir?.let {
                clearedBytes += dirSize(it)
                it.deleteRecursively()
            }

            // Attempt clearing accessible external caches
            val pm = packageManager
            for (ai in pm.getInstalledApplications(0)) {
                try {
                    val pkgCtx = createPackageContext(ai.packageName, 0)
                    val cDir = pkgCtx.cacheDir
                    if (cDir != null && cDir.canWrite()) {
                        clearedBytes += dirSize(cDir)
                        cDir.deleteRecursively()
                    }
                } catch (_: Exception) {
                }
            }

            runOnUiThread {
                if (!isFinishing) {
                    updateStorageUsage()
                    val mb = clearedBytes / (1024.0 * 1024.0)
                    Toast.makeText(
                        this,
                        String.format("Cache cleared (%.2f MB freed)", mb),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        var sum = 0L
        dir.listFiles()?.forEach { sum += dirSize(it) }
        return sum
    }
}
