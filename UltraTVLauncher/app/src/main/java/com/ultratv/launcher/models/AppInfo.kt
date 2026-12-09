package com.ultratv.launcher.models

import android.graphics.drawable.Drawable

data class AppInfo(
    val packageName: String,
    val appName: String,
    val icon: Drawable?,
    val isSystemApp: Boolean,
    val lastUsedTime: Long,
    val appSize: Long
) : Comparable<AppInfo> {

    override fun compareTo(other: AppInfo): Int {
        return appName.compareTo(other.appName, ignoreCase = true)
    }
}
