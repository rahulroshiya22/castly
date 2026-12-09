package com.aura.mirror.tv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores the last 10 texts, passwords, or URLs sent from Phone to TV
 * so users can re-copy or open them anytime from TV Vault.
 */
object TvClipboardVault {
    private const val PREFS = "mirror_tv_clipboard_vault"
    private const val KEY_ITEMS = "items_json"
    private const val MAX_ITEMS = 10

    data class ClipEntry(
        val text: String,
        val timestampMs: Long
    )

    fun saveEntry(context: Context, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val existing = getEntries(context).filterNot { it.text == clean }.toMutableList()
        existing.add(0, ClipEntry(clean, System.currentTimeMillis()))
        if (existing.size > MAX_ITEMS) {
            existing.subList(MAX_ITEMS, existing.size).clear()
        }
        val arr = JSONArray()
        existing.forEach { entry ->
            arr.put(JSONObject().put("text", entry.text).put("ts", entry.timestampMs))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ITEMS, arr.toString())
            .apply()
    }

    fun getEntries(context: Context): List<ClipEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ITEMS, "[]") ?: "[]"
        val out = mutableListOf<ClipEntry>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val t = obj.optString("text")
                if (t.isNotBlank()) {
                    out.add(ClipEntry(t, obj.optLong("ts", 0L)))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun clearAll(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ITEMS)
            .apply()
    }
}
