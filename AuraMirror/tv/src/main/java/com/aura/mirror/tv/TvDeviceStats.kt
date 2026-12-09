package com.aura.mirror.tv

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import org.json.JSONArray
import org.json.JSONObject

object TvDeviceStats {

    data class StorageInfo(
        val freeMb: Long,
        val totalMb: Long,
        val freeRamMb: Long,
        val totalRamMb: Long
    )

    private val KNOWN_BROWSERS = listOf(
        Triple("com.brave.browser", "Brave Browser", "brave"),
        Triple("com.brave.browser_beta", "Brave Beta", "brave"),
        Triple("com.android.chrome", "Google Chrome", "chrome"),
        Triple("com.phlox.tvwebbrowser", "TV Bro", "tvbro"),
        Triple("org.mozilla.firefox", "Firefox", "firefox")
    )

    fun readStats(context: Context): StorageInfo {
        val stat = StatFs(Environment.getDataDirectory().path)
        val freeBytes = stat.availableBlocksLong * stat.blockSizeLong
        val totalBytes = stat.blockCountLong * stat.blockSizeLong

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        return StorageInfo(
            freeMb = (freeBytes / (1024L * 1024L)).coerceAtLeast(0L),
            totalMb = (totalBytes / (1024L * 1024L)).coerceAtLeast(1L),
            freeRamMb = (memInfo.availMem / (1024L * 1024L)).coerceAtLeast(0L),
            totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1L)
        )
    }

    fun getInstalledBrowsers(context: Context): List<JSONObject> {
        val pm = context.packageManager
        val result = ArrayList<JSONObject>()
        result.add(
            JSONObject()
                .put("id", "builtin")
                .put("pkg", context.packageName)
                .put("label", "Mirror Ad-Free")
        )
        for ((pkg, label, id) in KNOWN_BROWSERS) {
            if (isPackageInstalled(pm, pkg)) {
                result.add(
                    JSONObject()
                        .put("id", id)
                        .put("pkg", pkg)
                        .put("label", label)
                )
            }
        }
        return result
    }

    fun getLaunchableAppsJson(context: Context): JSONArray {
        val pm = context.packageManager
        val seen = HashSet<String>()
        val items = ArrayList<Pair<String, String>>()

        val intents = listOf(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER),
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        )
        for (query in intents) {
            val resolved = pm.queryIntentActivities(query, 0)
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || !seen.add(pkg)) continue
                val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                items.add(pkg to label)
            }
        }

        val arr = JSONArray()
        items.sortedBy { it.second.lowercase() }.take(40).forEach { (pkg, label) ->
            arr.put(JSONObject().put("pkg", pkg).put("label", label))
        }
        return arr
    }

    fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }
}
