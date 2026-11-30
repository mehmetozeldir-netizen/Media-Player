package com.mediaplayer.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent user library data. This class does not request or modify Android permissions.
 * Media is identified by its content URI so IDs remain distinct across audio/video collections.
 */
class MediaLibraryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("media_library_v1", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()

    fun isFavorite(uri: String): Boolean = favorites().contains(uri)

    fun toggleFavorite(uri: String): Boolean {
        val values = favorites().toMutableSet()
        val nowFavorite = if (values.contains(uri)) {
            values.remove(uri)
            false
        } else {
            values.add(uri)
            true
        }
        prefs.edit().putStringSet("favorites", values).apply()
        return nowFavorite
    }

    fun recordPlayed(uri: String, video: Boolean) {
        val key = if (video) "recent_videos" else "recent_audio"
        val values = JSONArray(prefs.getString(key, "[]") ?: "[]")
        val updated = JSONArray().put(uri)
        for (i in 0 until values.length()) {
            val value = values.optString(i)
            if (value.isNotBlank() && value != uri && updated.length() < 50) updated.put(value)
        }
        prefs.edit().putString(key, updated.toString()).apply()
    }

    fun recent(video: Boolean): List<String> {
        val key = if (video) "recent_videos" else "recent_audio"
        val array = JSONArray(prefs.getString(key, "[]") ?: "[]")
        return (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
    }

    fun playlists(): Map<String, List<String>> {
        val root = runCatching { JSONObject(prefs.getString("playlists", "{}") ?: "{}") }.getOrDefault(JSONObject())
        val result = linkedMapOf<String, List<String>>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val array = root.optJSONArray(name) ?: JSONArray()
            result[name] = (0 until array.length()).map { array.optString(it) }.filter { it.isNotBlank() }
        }
        return result
    }

    fun createPlaylist(name: String): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        val all = playlists().toMutableMap()
        if (all.keys.any { it.equals(clean, ignoreCase = true) }) return false
        all[clean] = emptyList()
        savePlaylists(all)
        return true
    }

    fun addToPlaylist(name: String, uri: String): Boolean {
        val all = playlists().toMutableMap()
        val current = all[name]?.toMutableList() ?: return false
        if (!current.contains(uri)) current.add(uri)
        all[name] = current
        savePlaylists(all)
        return true
    }

    fun removeFromPlaylist(name: String, uri: String) {
        val all = playlists().toMutableMap()
        all[name] = all[name].orEmpty().filterNot { it == uri }
        savePlaylists(all)
    }

    private fun savePlaylists(all: Map<String, List<String>>) {
        val root = JSONObject()
        all.forEach { (name, items) ->
            root.put(name, JSONArray().also { array -> items.forEach(array::put) })
        }
        prefs.edit().putString("playlists", root.toString()).apply()
    }

    fun lastMedia(): String? = prefs.getString("last_media_uri", null)
    fun saveLastMedia(uri: String, positionMs: Long) {
        prefs.edit().putString("last_media_uri", uri).putLong("last_position_ms", positionMs).apply()
    }
    fun lastPositionMs(): Long = prefs.getLong("last_position_ms", 0L)
}

enum class MediaSortMode(val label: String) {
    NAME_ASC("Adı: A → Z"),
    NAME_DESC("Adı: Z → A"),
    SIZE_ASC("Boyut: küçükten büyüğe"),
    SIZE_DESC("Boyut: büyükten küçüğe"),
    DATE_ASC("Eklenme: eskiden yeniye"),
    DATE_DESC("Eklenme: yeniden eskiye"),
    DURATION_ASC("Süre: kısadan uzuna"),
    DURATION_DESC("Süre: uzundan kısaya")
}
