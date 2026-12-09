package com.ultratv.launcher.utils

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import android.widget.Toast
import com.ultratv.launcher.activities.FileManagerActivity
import com.ultratv.launcher.services.RemoteAccessibilityService

/**
 * Switches TV hardware input sources on HiSilicon BigFish / Hikeen / standard Android TV.
 * Tries HiSilicon HitvManager reflection -> TvInputManager passthrough -> TV hardware KeyCodes ->
 * Hikeen/HiSilicon QuickSource & Settings fallback.
 */
object TvInputHelper {

    private const val TAG = "TvInputHelper"

    fun switchInput(context: Context, rawSource: String): Boolean {
        val norm = rawSource.trim().uppercase().replace(" ", "")
        if (norm == "USB") {
            val intent = Intent(context, FileManagerActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            return true
        }

        // 1. Try HiSilicon HitvManager / SourceManager reflection (com.hisilicon.android.tvapi)
        if (tryHisiliconSourceSwitch(norm)) {
            return true
        }

        // 2. Try Android TvInputManager passthrough inputs
        if (tryTvInputManager(context, norm)) {
            return true
        }

        // 3. Try HiSilicon QuickSource or Live TV Play Activity
        val explicitIntents = listOf(
            Intent("com.hisilicon.tvsetting.action.quicksource"),
            Intent("com.hikeen.action.tvsettings"),
            Intent().setComponent(ComponentName("com.hisilicon.tvui", "com.hisilicon.tvui.MainActivity")),
            Intent().setComponent(ComponentName("com.hikeen.tvsettings", "com.hikeen.tvsettings.menu.SettingsActivity"))
        )
        // First try sending specific HDMI/AV hardware keyevent
        val keyCode = when (norm) {
            "HDMI1" -> 243 // KEYCODE_TV_INPUT_HDMI_1
            "HDMI2" -> 244 // KEYCODE_TV_INPUT_HDMI_2
            "HDMI3" -> 245 // KEYCODE_TV_INPUT_HDMI_3
            "HDMI4" -> 246 // KEYCODE_TV_INPUT_HDMI_4
            "AV", "CVBS", "CVBS1" -> 247 // KEYCODE_TV_INPUT_COMPOSITE_1
            "VGA" -> 251 // KEYCODE_TV_INPUT_VGA_1
            else -> KeyEvent.KEYCODE_TV_INPUT // 178
        }
        try {
            RemoteAccessibilityService.instance?.performKey(keyCode)
            Runtime.getRuntime().exec(arrayOf("input", "keyevent", keyCode.toString()))
        } catch (_: Exception) {
        }

        for (intent in explicitIntents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                intent.putExtra("SourceName", mapToHisiliconSourceName(norm))
                if (intent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(intent)
                    return true
                }
            } catch (_: SecurityException) {
                // COMMON_PERMISSION protected activities
            } catch (e: Exception) {
                Log.w(TAG, "Intent failed: ${e.message}")
            }
        }

        // Fallback: send standard TV_INPUT keycode (178) so TV source OSD opens
        try {
            Runtime.getRuntime().exec(arrayOf("input", "keyevent", KeyEvent.KEYCODE_TV_INPUT.toString()))
        } catch (_: Exception) {
        }

        return false
    }

    private fun mapToHisiliconSourceName(norm: String): String {
        return when (norm) {
            "AV", "CVBS", "CVBS1" -> "SOURCE_CVBS1"
            "HDMI1" -> "SOURCE_HDMI1"
            "HDMI2" -> "SOURCE_HDMI2"
            "HDMI3" -> "SOURCE_HDMI3"
            "HDMI4" -> "SOURCE_HDMI4"
            "ATV" -> "SOURCE_ATV"
            "DTV" -> "SOURCE_DTMB"
            else -> "SOURCE_$norm"
        }
    }

    private fun tryHisiliconSourceSwitch(norm: String): Boolean {
        return try {
            val enumCls = Class.forName("com.hisilicon.android.tvapi.constant.EnumSourceIndex")
            val enumName = mapToHisiliconSourceName(norm)
            val srcConst = enumCls.getField(enumName).getInt(null)

            val hitvCls = Class.forName("com.hisilicon.android.tvapi.HitvManager")
            val hitv = hitvCls.getMethod("getInstance").invoke(null) ?: return false
            val srcMgr = hitvCls.getMethod("getSourceManager").invoke(hitv) ?: return false
            val selectMethod = srcMgr.javaClass.methods.firstOrNull {
                it.name == "selectSource" && it.parameterTypes.size == 2
            } ?: return false

            val res = selectMethod.invoke(srcMgr, srcConst, 0)
            Log.i(TAG, "HitvManager selectSource($enumName=$srcConst) -> $res")
            (res as? Int ?: -1) >= 0
        } catch (e: Throwable) {
            Log.d(TAG, "HitvManager reflection skipped: ${e.message}")
            false
        }
    }

    private fun tryTvInputManager(context: Context, norm: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return false
        return try {
            val mgr = context.getSystemService(Context.TV_INPUT_SERVICE) as? TvInputManager ?: return false
            val list = mgr.tvInputList
            if (list.isNullOrEmpty()) return false

            val match = list.firstOrNull { info ->
                val label = info.loadLabel(context).toString().uppercase().replace(" ", "")
                val id = info.id.uppercase()
                label.contains(norm) || id.contains(norm)
            } ?: return false

            val uri = TvContract.buildChannelUriForPassthroughInput(match.id)
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.d(TAG, "TvInputManager switch failed: ${e.message}")
            false
        }
    }

    fun openNativeTvSettings(context: Context) {
        val candidates = listOf(
            Intent("com.hikeen.action.tvsettings"),
            Intent().setComponent(ComponentName("com.hikeen.tvsettings", "com.hikeen.tvsettings.menu.SettingsActivity")),
            Intent().setComponent(ComponentName("com.android.tv.settings", "com.android.tv.settings.MainSettings")),
            Intent(android.provider.Settings.ACTION_SETTINGS)
        )
        for (i in candidates) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (i.resolveActivity(context.packageManager) != null) {
                    context.startActivity(i)
                    return
                }
            } catch (_: Exception) {
            }
        }
        Toast.makeText(context, "Unable to open TV Settings", Toast.LENGTH_SHORT).show()
    }
}
