package com.aura.mirror.phone

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import org.json.JSONArray
import org.json.JSONObject

/**
 * Loads recent local phone videos + thumbnails via MediaStore and stores recent cast links & TV nicknames.
 */
object VideoGalleryHelper {

    data class LocalVideoItem(
        val id: Long,
        val uri: Uri,
        val title: String,
        val durationMs: Long,
        val sizeBytes: Long
    )

    data class RecentLink(
        val title: String,
        val url: String
    )

    private const val PREF_NAME = "aura_mirror_phone_prefs"
    private const val KEY_RECENT_LINKS = "recent_cast_links"
    private const val KEY_TV_ALIASES = "tv_room_aliases"

    private val thumbCache = object : LruCache<Long, Bitmap>(24) {}

    fun queryRecentVideos(context: Context, limit: Int = 16): List<LocalVideoItem> {
        val result = mutableListOf<LocalVideoItem>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE
        )
        val sort = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"
        try {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                sort
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
                val durIdx = c.getColumnIndex(MediaStore.Video.Media.DURATION)
                val sizeIdx = c.getColumnIndex(MediaStore.Video.Media.SIZE)

                while (c.moveToNext() && result.size < limit) {
                    val id = c.getLong(idIdx)
                    val title = (c.getString(nameIdx) ?: "Video").substringBeforeLast(".")
                    val dur = if (durIdx >= 0) c.getLong(durIdx) else 0L
                    val sz = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                    val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                    result.add(LocalVideoItem(id, uri, title, dur, sz))
                }
            }
        } catch (_: Exception) {
        }
        return result
    }

    @Suppress("DEPRECATION")
    fun loadThumbnail(context: Context, item: LocalVideoItem): Bitmap? {
        thumbCache.get(item.id)?.let { return it }
        val bmp: Bitmap? = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(item.uri, Size(240, 144), null)
            } else {
                MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver,
                    item.id,
                    MediaStore.Video.Thumbnails.MINI_KIND,
                    null
                )
            }
        } catch (_: Exception) {
            null
        }
        if (bmp != null) thumbCache.put(item.id, bmp)
        return bmp
    }

    fun getRecentLinks(context: Context): List<RecentLink> {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_RECENT_LINKS, "[]") ?: "[]"
        val out = mutableListOf<RecentLink>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val u = obj.optString("url")
                val t = obj.optString("title", "Video Link")
                if (u.isNotBlank()) out.add(RecentLink(t, u))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun saveRecentLink(context: Context, url: String, title: String? = null) {
        val cleanTitle = title?.takeIf { it.isNotBlank() } ?: run {
            Uri.parse(url).lastPathSegment?.takeIf { it.isNotBlank() } ?: Uri.parse(url).host ?: "Video Link"
        }
        val list = getRecentLinks(context).filterNot { it.url == url }.toMutableList()
        list.add(0, RecentLink(cleanTitle.take(28), url))
        val trimmed = list.take(5)
        val arr = JSONArray()
        for (item in trimmed) {
            arr.put(JSONObject().put("title", item.title).put("url", item.url))
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_RECENT_LINKS, arr.toString()).apply()
    }

    fun removeRecentLink(context: Context, url: String) {
        val list = getRecentLinks(context).filterNot { it.url == url }
        val arr = JSONArray()
        for (item in list) {
            arr.put(JSONObject().put("title", item.title).put("url", item.url))
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_RECENT_LINKS, arr.toString()).apply()
    }

    fun getTvNickname(context: Context, ip: String, defaultName: String): String {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TV_ALIASES, "{}") ?: "{}"
        return try {
            val obj = JSONObject(raw)
            obj.optString(ip).takeIf { it.isNotBlank() } ?: defaultName
        } catch (_: Exception) {
            defaultName
        }
    }

    fun setTvNickname(context: Context, ip: String, nickname: String) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_TV_ALIASES, "{}") ?: "{}"
        val obj = try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
        if (nickname.isBlank()) obj.remove(ip) else obj.put(ip, nickname.trim())
        prefs.edit().putString(KEY_TV_ALIASES, obj.toString()).apply()
    }
}
