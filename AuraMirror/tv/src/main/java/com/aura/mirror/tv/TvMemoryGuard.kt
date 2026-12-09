package com.aura.mirror.tv

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File

/**
 * Low-RAM Boost & Background Cache Guard tailored for constrained Android TV boxes.
 */
object TvMemoryGuard {

    data class BoostResult(
        val beforeFreeMb: Long,
        val afterFreeMb: Long,
        val totalRamMb: Long,
        val trimmedApps: Int
    ) {
        val reclaimedMb: Long get() = (afterFreeMb - beforeFreeMb).coerceAtLeast(0L)
    }

    fun boostMemory(context: Context): BoostResult {
        val before = TvDeviceStats.readStats(context)
        var trimmed = 0
        try {
            trimDir(context.cacheDir)
            context.externalCacheDir?.let { trimDir(it) }
        } catch (_: Exception) {
        }

        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val pm = context.packageManager
            val ownPkg = context.packageName
            val installed = pm.getInstalledApplications(0)
            for (app in installed) {
                if (app.packageName == ownPkg) continue
                val isSystem = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                if (!isSystem) {
                    try {
                        @Suppress("DEPRECATION")
                        am.killBackgroundProcesses(app.packageName)
                        trimmed++
                    } catch (_: Exception) {
                    }
                }
            }
        } catch (_: Exception) {
        }

        System.gc()
        val after = TvDeviceStats.readStats(context)
        return BoostResult(
            beforeFreeMb = before.freeRamMb,
            afterFreeMb = after.freeRamMb,
            totalRamMb = after.totalRamMb,
            trimmedApps = trimmed
        )
    }

    private fun trimDir(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) trimDir(child)
            child.delete()
        }
    }
}
