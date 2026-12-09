package com.ultratv.launcher

import android.app.Application
import android.content.SharedPreferences
import com.ultratv.launcher.utils.Constants

class UltraTVApp : Application() {

    companion object {
        const val APP_NAME = "TV Launcher"
        const val DEVELOPER_NAME = "Rahul OP"
        const val APPLICATION_ID = "com.rahulop.tvlauncher"
        private const val KEY_FAVORITES_SEEDED = "favorites_seeded"

        @Volatile
        private var instance: UltraTVApp? = null

        fun getInstance(): UltraTVApp =
            instance ?: throw IllegalStateException("UltraTVApp not initialized")
    }

    private val prefs: SharedPreferences by lazy {
        getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        seedDefaultFavoritesIfFirstRun()
    }

    private fun seedDefaultFavoritesIfFirstRun() {
        if (prefs.getBoolean(KEY_FAVORITES_SEEDED, false)) return
        val candidates = listOf(
            "com.google.android.youtube.tv",
            "com.netflix.mediaclient",
            "in.startv.hotstar",
            "com.hisilicon.tvui",
            "com.hisilicon.miracast",
            "com.android.chrome",
            "com.hikeen.mediaplayer",
            "de.szalkowski.activitylauncher"
        )
        val pm = packageManager
        val found = candidates.filter { pkg ->
            try {
                pm.getPackageInfo(pkg, 0)
                true
            } catch (_: Exception) {
                false
            }
        }
        prefs.edit()
            .putString(Constants.KEY_FAVORITES, found.joinToString(","))
            .putBoolean(KEY_FAVORITES_SEEDED, true)
            .apply()
    }

    fun getAboutText(): String = "$APP_NAME by $DEVELOPER_NAME"

    fun getFavoritePackages(): List<String> {
        val raw = prefs.getString(Constants.KEY_FAVORITES, "") ?: ""
        if (raw.isEmpty()) return emptyList()
        return raw.split(",").filter { it.isNotEmpty() }
    }

    fun addFavorite(pkg: String) {
        val current = getFavoritePackages().toMutableSet()
        current.add(pkg)
        prefs.edit().putString(Constants.KEY_FAVORITES, current.joinToString(",")).apply()
    }

    fun removeFavorite(pkg: String) {
        val current = getFavoritePackages().toMutableSet()
        current.remove(pkg)
        prefs.edit().putString(Constants.KEY_FAVORITES, current.joinToString(",")).apply()
    }
}
