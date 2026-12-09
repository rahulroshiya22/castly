package com.ultratv.launcher.utils

import android.app.ActivityManager
import android.app.Instrumentation
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.util.Base64
import android.util.Log
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.ultratv.launcher.models.AppInfo
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Locale

object SystemUtils {

    private const val TAG = "SystemUtils"

    /**
     * Returns all installed apps, optionally including system apps.
     */
    fun getInstalledApps(context: Context, includeSystem: Boolean): List<AppInfo> {
        val pm = context.packageManager
        val apps = mutableListOf<AppInfo>()
        val packages = pm.getInstalledApplications(0)

        for (appInfo in packages) {
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (!includeSystem && isSystem) continue

            val name = pm.getApplicationLabel(appInfo).toString()
            val icon = try {
                pm.getApplicationIcon(appInfo)
            } catch (e: Exception) {
                null
            }

            val sourceDir = appInfo.sourceDir
            val size = try {
                File(sourceDir).length()
            } catch (e: Exception) {
                0L
            }

            apps.add(
                AppInfo(
                    packageName = appInfo.packageName,
                    appName = name,
                    icon = icon,
                    isSystemApp = isSystem,
                    lastUsedTime = 0L,
                    appSize = size
                )
            )
        }

        apps.sort()
        return apps
    }

    /**
     * Returns the list of running apps (foreground-visible processes).
     */
    fun getRunningApps(context: Context): List<AppInfo> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = context.packageManager
        val apps = mutableListOf<AppInfo>()

        @Suppress("DEPRECATION")
        val runningApps = am.getRunningAppProcesses() ?: return apps

        for (proc in runningApps) {
            if (proc.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) continue
            val pkgName = proc.processName.split(":").firstOrNull() ?: continue

            val appInfo = try {
                pm.getApplicationInfo(pkgName, 0)
            } catch (e: PackageManager.NameNotFoundException) {
                continue
            }

            val name = pm.getApplicationLabel(appInfo).toString()
            val icon = try {
                pm.getApplicationIcon(appInfo)
            } catch (e: Exception) {
                null
            }
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0

            apps.add(
                AppInfo(
                    packageName = pkgName,
                    appName = name,
                    icon = icon,
                    isSystemApp = isSystem,
                    lastUsedTime = 0L,
                    appSize = 0L
                )
            )
        }

        apps.sort()
        return apps
    }

    /**
     * Kills background processes of all third-party apps. Returns the count killed.
     */
    fun killBackgroundProcesses(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(0)
        var killed = 0

        for (appInfo in packages) {
            if ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            if (appInfo.packageName == context.packageName) continue

            am.killBackgroundProcesses(appInfo.packageName)
            killed++
        }

        return killed
    }

    /**
     * Returns (usedMB, totalMB) of device RAM.
     */
    fun getMemoryInfo(context: Context): Pair<Long, Long> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)

        val totalMB = mi.totalMem / (1024L * 1024L)
        val availMB = mi.availMem / (1024L * 1024L)
        val usedMB = totalMB - availMB

        return Pair(usedMB, totalMB)
    }

    /**
     * Returns (usedMB, totalMB) of internal storage.
     */
    fun getStorageInfo(): Pair<Long, Long> {
        val stat = StatFs(Environment.getDataDirectory().path)
        val totalBytes = stat.totalBytes
        val freeBytes = stat.availableBytes
        val usedBytes = totalBytes - freeBytes

        val totalMB = totalBytes / (1024L * 1024L)
        val usedMB = usedBytes / (1024L * 1024L)

        return Pair(usedMB, totalMB)
    }

    /**
     * Returns current CPU usage as a percentage (0-100).
     */
    fun getCpuUsage(): Float {
        return try {
            val first = readCpuStats()
            Thread.sleep(300)
            val second = readCpuStats()

            val idle1 = first[3]
            val idle2 = second[3]
            val total1 = first.sum()
            val total2 = second.sum()

            val diffIdle = idle2 - idle1
            val diffTotal = total2 - total1

            if (diffTotal <= 0L) 0f
            else ((diffTotal - diffIdle).toFloat() / diffTotal.toFloat()) * 100f
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read CPU usage", e)
            0f
        }
    }

    private fun readCpuStats(): LongArray {
        val reader = BufferedReader(FileReader("/proc/stat"))
        val line = reader.readLine()
        reader.close()
        val parts = line.split("\\s+".toRegex())
        return parts.drop(1).take(7).map { it.toLong() }.toLongArray()
    }

    /**
     * Returns the device's IP address on the local network.
     */
    fun getDeviceIpAddress(context: Context): String {
        try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val wifiInfo = wm.connectionInfo
            if (wifiInfo != null) {
                val ip = wifiInfo.ipAddress
                if (ip != 0) {
                    @Suppress("DEPRECATION")
                    return android.text.format.Formatter.formatIpAddress(ip)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Wi-Fi IP lookup failed", e)
        }

        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val iface = interfaces.nextElement()
                val addresses = iface.inetAddresses
                while (addresses.hasMoreElements()) {
                    val addr = addresses.nextElement()
                    if (!addr.isLoopbackAddress && addr is Inet4Address) {
                        return addr.hostAddress ?: "0.0.0.0"
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "NetworkInterface IP lookup failed", e)
        }

        return "0.0.0.0"
    }

    /**
     * Returns a map of useful device information.
     */
    fun getDeviceInfo(): Map<String, String> {
        val info = linkedMapOf<String, String>()
        info["Model"] = Build.MODEL
        info["Brand"] = Build.BRAND
        info["Manufacturer"] = Build.MANUFACTURER
        info["Device"] = Build.DEVICE
        info["Board"] = Build.BOARD
        info["Hardware"] = Build.HARDWARE
        info["Android Version"] = Build.VERSION.RELEASE
        info["SDK Level"] = Build.VERSION.SDK_INT.toString()
        info["Build ID"] = Build.DISPLAY
        info["Build Type"] = Build.TYPE
        info["ABI"] = Build.SUPPORTED_ABIS.joinToString(", ")
        info["Serial"] = try {
            @Suppress("DEPRECATION")
            Build.SERIAL
        } catch (e: Exception) {
            "unknown"
        }
        return info
    }

    /**
     * Opens a hidden Android settings page by its action string.
     */
    fun openHiddenSetting(context: Context, action: String) {
        try {
            val intent = Intent(action)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open setting: $action", e)
        }
    }

    /**
     * Launches a specific activity by package and class name.
     */
    fun launchActivity(context: Context, packageName: String, activityName: String) {
        try {
            val intent = Intent()
            intent.component = ComponentName(packageName, activityName)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch $packageName/$activityName", e)
        }
    }

    // ---- Phone Control & Broadcast Support ----

    /**
     * Broadcasts a phone control command locally within the app.
     */
    fun sendPhoneControlBroadcast(context: Context, command: String, payload: String? = null) {
        val intent = Intent(Constants.ACTION_PHONE_CONTROL).apply {
            putExtra(Constants.EXTRA_CONTROL_COMMAND, command)
            if (payload != null) {
                putExtra(Constants.EXTRA_CONTROL_PAYLOAD, payload)
            }
        }
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent)
    }

    /**
     * Registers a local BroadcastReceiver to handle phone control commands.
     */
    fun registerPhoneControlReceiver(
        context: Context,
        onCommand: (command: String, payload: String?) -> Unit
    ): BroadcastReceiver {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val cmd = intent.getStringExtra(Constants.EXTRA_CONTROL_COMMAND) ?: return
                val payload = intent.getStringExtra(Constants.EXTRA_CONTROL_PAYLOAD)
                onCommand(cmd, payload)
            }
        }
        LocalBroadcastManager.getInstance(context)
            .registerReceiver(receiver, IntentFilter(Constants.ACTION_PHONE_CONTROL))
        return receiver
    }

    /**
     * Safely unregisters a local phone control BroadcastReceiver.
     */
    fun unregisterPhoneControlReceiver(context: Context, receiver: BroadcastReceiver) {
        try {
            LocalBroadcastManager.getInstance(context).unregisterReceiver(receiver)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to unregister phone control receiver", e)
        }
    }

    /**
     * Injects a key event via `input keyevent` shell command, falling back to Instrumentation.
     */
    fun injectKeyEvent(keyCode: Int) {
        try {
            val process = Runtime.getRuntime().exec(arrayOf("input", "keyevent", keyCode.toString()))
            val exitCode = process.waitFor()
            if (exitCode == 0) return
        } catch (e: Exception) {
            Log.w(TAG, "Shell input keyevent failed for $keyCode, trying Instrumentation", e)
        }

        try {
            Instrumentation().sendKeyDownUpSync(keyCode)
        } catch (e: Exception) {
            Log.e(TAG, "Instrumentation keyevent failed for $keyCode", e)
        }
    }

    /**
     * Injects text via `input text` shell command.
     */
    fun injectText(text: String) {
        if (text.isEmpty()) return
        try {
            // Android's `input text` interprets %s as space
            val formatted = text.replace(" ", "%s")
            val process = Runtime.getRuntime().exec(arrayOf("input", "text", formatted))
            process.waitFor()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to inject text", e)
        }
    }

    /**
     * Adjusts device media volume: "up", "down", "mute", or "unmute".
     */
    fun setVolume(context: Context, direction: String) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        when (direction.lowercase(Locale.ROOT)) {
            "up" -> audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_RAISE,
                AudioManager.FLAG_SHOW_UI
            )
            "down" -> audioManager.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                AudioManager.ADJUST_LOWER,
                AudioManager.FLAG_SHOW_UI
            )
            "mute" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_TOGGLE_MUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.setStreamMute(AudioManager.STREAM_MUSIC, true)
                }
            }
            "unmute" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    audioManager.adjustStreamVolume(
                        AudioManager.STREAM_MUSIC,
                        AudioManager.ADJUST_UNMUTE,
                        AudioManager.FLAG_SHOW_UI
                    )
                } else {
                    @Suppress("DEPRECATION")
                    audioManager.setStreamMute(AudioManager.STREAM_MUSIC, false)
                }
            }
        }
    }

    /**
     * Captures the current screen using `screencap -p` and returns JPEG bytes, or null on failure.
     */
    fun takeScreenshot(context: Context): ByteArray? {
        var bitmap: Bitmap? = null
        return try {
            val process = Runtime.getRuntime().exec(arrayOf("screencap", "-p"))
            bitmap = BitmapFactory.decodeStream(process.inputStream)
            process.waitFor()

            if (bitmap == null) {
                // Fallback via temporary cache file
                val tmpFile = File(context.cacheDir, "screencap_tmp.png")
                val fileProc = Runtime.getRuntime().exec(arrayOf("screencap", "-p", tmpFile.absolutePath))
                fileProc.waitFor()
                if (tmpFile.exists() && tmpFile.length() > 0) {
                    bitmap = BitmapFactory.decodeFile(tmpFile.absolutePath)
                }
                tmpFile.delete()
            }

            if (bitmap == null) return null

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 70, out)
            out.toByteArray()
        } catch (e: Exception) {
            Log.e(TAG, "Screenshot capture failed", e)
            null
        } finally {
            bitmap?.recycle()
        }
    }

    /**
     * Returns a JSON array string of installed launchable apps with name, package, and base64 icon.
     */
    @JvmOverloads
    fun getInstalledAppsJson(context: Context, includeSystem: Boolean = false): String {
        val pm = context.packageManager
        val packages = pm.getInstalledApplications(0)
        val jsonArray = JSONArray()

        val sortedApps = packages.mapNotNull { appInfo ->
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val hasLaunchIntent = pm.getLaunchIntentForPackage(appInfo.packageName) != null
            if (!includeSystem && isSystem && !hasLaunchIntent) return@mapNotNull null

            val name = pm.getApplicationLabel(appInfo).toString()
            Pair(name, appInfo)
        }.sortedBy { it.first.lowercase(Locale.ROOT) }

        for ((name, appInfo) in sortedApps) {
            val obj = JSONObject()
            obj.put("name", name)
            obj.put("package", appInfo.packageName)

            val iconBase64 = try {
                val drawable = pm.getApplicationIcon(appInfo)
                drawableToBase64(drawable, 48)
            } catch (e: Exception) {
                ""
            }
            obj.put("icon", iconBase64)
            jsonArray.put(obj)
        }

        return jsonArray.toString()
    }

    private fun drawableToBase64(drawable: Drawable, sizePx: Int): String {
        val sourceBitmap = if (drawable is BitmapDrawable && drawable.bitmap != null) {
            drawable.bitmap
        } else {
            val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else sizePx
            val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else sizePx
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, canvas.width, canvas.height)
            drawable.draw(canvas)
            bmp
        }

        val scaled = Bitmap.createScaledBitmap(sourceBitmap, sizePx, sizePx, true)
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 85, out)

        if (scaled !== sourceBitmap) scaled.recycle()
        if (drawable !is BitmapDrawable) sourceBitmap.recycle()

        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
