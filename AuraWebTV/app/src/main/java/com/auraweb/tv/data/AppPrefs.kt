package com.auraweb.tv.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class BookmarkItem(
    val id: String,
    val title: String,
    val url: String,
    val accentHex: String,
    val autoCategory: String = ""
)

/**
 * Fast SharedPreferences-backed configuration store for AuraWebTV.
 */
class AppPrefs(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("aura_web_tv_prefs", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_STARTUP_URL = "startup_url"
        private const val KEY_AUTO_OPEN_STARTUP = "auto_open_startup"
        private const val KEY_AUTO_SELECT_CAT = "auto_select_cat"
        private const val KEY_CATEGORY_KEYWORD = "category_keyword"
        private const val KEY_STRICT_REDIRECT = "strict_redirect"
        private const val KEY_AD_SHIELD = "ad_shield"
        private const val KEY_COSMETIC_CLEAN = "cosmetic_clean"
        private const val KEY_AUTO_FULLSCREEN = "auto_fullscreen"
        private const val KEY_CURSOR_MODE = "cursor_mode"
        private const val KEY_CURSOR_SPEED = "cursor_speed"
        private const val KEY_UA_MODE = "ua_mode"
        private const val KEY_ZOOM_PERCENT = "zoom_percent"
        private const val KEY_DIM_LEVEL = "dim_level"
        private const val KEY_LITE_MODE = "lite_mode"
        private const val KEY_BOOKMARKS = "bookmarks_json"

        const val UA_MODE_AUTO_DESKTOP = 0
        const val UA_MODE_SMART_TV = 1
        const val UA_MODE_ANDROID_TV = 2
        const val UA_MODE_MOBILE = 3

        val ACCENT_PALETTE = listOf(
            "#22D3EE", // Electric Cyan
            "#F59E0B", // Warm Gold
            "#A855F7", // Royal Violet
            "#10B981", // Emerald
            "#F43F5E", // Coral Crimson
            "#3B82F6"  // Cobalt Blue
        )
    }

    var startupUrl: String
        get() = prefs.getString(KEY_STARTUP_URL, "") ?: ""
        set(value) = prefs.edit().putString(KEY_STARTUP_URL, value.trim()).apply()

    var autoOpenStartup: Boolean
        get() = prefs.getBoolean(KEY_AUTO_OPEN_STARTUP, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_OPEN_STARTUP, value).apply()

    var autoSelectCategory: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SELECT_CAT, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SELECT_CAT, value).apply()

    var categoryKeyword: String
        get() = prefs.getString(KEY_CATEGORY_KEYWORD, "India") ?: "India"
        set(value) = prefs.edit().putString(KEY_CATEGORY_KEYWORD, value.trim()).apply()

    var strictRedirectShield: Boolean
        get() = prefs.getBoolean(KEY_STRICT_REDIRECT, true)
        set(value) = prefs.edit().putBoolean(KEY_STRICT_REDIRECT, value).apply()

    var adNetworkShield: Boolean
        get() = prefs.getBoolean(KEY_AD_SHIELD, true)
        set(value) = prefs.edit().putBoolean(KEY_AD_SHIELD, value).apply()

    var cosmeticCleaner: Boolean
        get() = prefs.getBoolean(KEY_COSMETIC_CLEAN, true)
        set(value) = prefs.edit().putBoolean(KEY_COSMETIC_CLEAN, value).apply()

    var autoFullscreenVideo: Boolean
        get() = prefs.getBoolean(KEY_AUTO_FULLSCREEN, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_FULLSCREEN, value).apply()

    var cursorMode: Boolean
        get() = prefs.getBoolean(KEY_CURSOR_MODE, true)
        set(value) = prefs.edit().putBoolean(KEY_CURSOR_MODE, value).apply()

    var cursorSpeed: Int
        get() = prefs.getInt(KEY_CURSOR_SPEED, 1).coerceIn(0, 2)
        set(value) = prefs.edit().putInt(KEY_CURSOR_SPEED, value.coerceIn(0, 2)).apply()

    var userAgentMode: Int
        get() = prefs.getInt(KEY_UA_MODE, UA_MODE_AUTO_DESKTOP).coerceIn(0, 3)
        set(value) = prefs.edit().putInt(KEY_UA_MODE, value.coerceIn(0, 3)).apply()

    var zoomPercent: Int
        get() = prefs.getInt(KEY_ZOOM_PERCENT, 100).coerceIn(75, 135)
        set(value) = prefs.edit().putInt(KEY_ZOOM_PERCENT, value.coerceIn(75, 135)).apply()

    var dimLevel: Int
        get() = prefs.getInt(KEY_DIM_LEVEL, 0).coerceIn(0, 3)
        set(value) = prefs.edit().putInt(KEY_DIM_LEVEL, value.coerceIn(0, 3)).apply()

    var liteMediaMode: Boolean
        get() = prefs.getBoolean(KEY_LITE_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_LITE_MODE, value).apply()

    fun getBookmarks(): MutableList<BookmarkItem> {
        val raw = prefs.getString(KEY_BOOKMARKS, null)
        if (raw.isNullOrBlank()) {
            val defaults = mutableListOf(
                BookmarkItem(
                    id = "yt_tv",
                    title = "YouTube TV",
                    url = "https://www.youtube.com/tv",
                    accentHex = "#F43F5E"
                ),
                BookmarkItem(
                    id = "dd_news",
                    title = "DD News Live",
                    url = "https://ddnews.gov.in/en/",
                    accentHex = "#F59E0B"
                ),
                BookmarkItem(
                    id = "newsonair",
                    title = "NewsOnAIR",
                    url = "https://newsonair.gov.in/",
                    accentHex = "#10B981"
                ),
                BookmarkItem(
                    id = "google",
                    title = "Google Search",
                    url = "https://www.google.com",
                    accentHex = "#22D3EE"
                )
            )
            saveBookmarks(defaults)
            return defaults
        }

        val list = mutableListOf<BookmarkItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    BookmarkItem(
                        id = obj.optString("id", "bm_$i"),
                        title = obj.optString("title", "Web App"),
                        url = obj.optString("url", ""),
                        accentHex = obj.optString("accentHex", ACCENT_PALETTE[i % ACCENT_PALETTE.size]),
                        autoCategory = obj.optString("autoCategory", "")
                    )
                )
            }
        } catch (_: Exception) {
        }
        return list
    }

    fun saveBookmarks(items: List<BookmarkItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("title", item.title)
            obj.put("url", item.url)
            obj.put("accentHex", item.accentHex)
            obj.put("autoCategory", item.autoCategory)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_BOOKMARKS, arr.toString()).apply()
    }

    fun addOrUpdateBookmark(title: String, rawUrl: String, autoCategory: String = ""): BookmarkItem {
        val normalized = normalizeUrl(rawUrl)
        val list = getBookmarks()
        val existingIdx = list.indexOfFirst { it.url.equals(normalized, ignoreCase = true) }
        val cleanTitle = title.trim().ifBlank { deriveTitleFromUrl(normalized) }
        val accent = if (existingIdx >= 0) {
            list[existingIdx].accentHex
        } else {
            ACCENT_PALETTE[list.size % ACCENT_PALETTE.size]
        }
        val item = BookmarkItem(
            id = if (existingIdx >= 0) list[existingIdx].id else "bm_${System.currentTimeMillis()}",
            title = cleanTitle,
            url = normalized,
            accentHex = accent,
            autoCategory = autoCategory.trim()
        )
        if (existingIdx >= 0) {
            list[existingIdx] = item
        } else {
            list.add(0, item)
        }
        saveBookmarks(list)
        return item
    }

    fun removeBookmark(id: String) {
        val list = getBookmarks().filterNot { it.id == id }
        saveBookmarks(list)
    }

    fun normalizeUrl(raw: String): String {
        val trimmed = raw.replace("\r", "").replace("\n", "").trim()
        if (trimmed.isEmpty()) return ""
        return when {
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            trimmed.startsWith("localhost", ignoreCase = true) ||
                trimmed.startsWith("127.0.0.1") ||
                trimmed.startsWith("192.168.") ||
                trimmed.startsWith("10.") -> "http://$trimmed"
            trimmed.contains(".") && !trimmed.contains(" ") -> "https://$trimmed"
            else -> "https://www.google.com/search?q=${android.net.Uri.encode(trimmed)}"
        }
    }

    private fun deriveTitleFromUrl(url: String): String {
        return try {
            val host = android.net.Uri.parse(url).host?.removePrefix("www.") ?: return "Web TV"
            host.substringBefore('.').replaceFirstChar { it.uppercase() }
        } catch (_: Exception) {
            "Web TV"
        }
    }
}
