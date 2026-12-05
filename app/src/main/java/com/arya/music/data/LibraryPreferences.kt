package com.arya.music.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Owns local library and queue persistence; UI code does not serialize preferences directly. */
class LibraryPreferences(context: Context) {
    private val preferences = context.getSharedPreferences("arya_music", Context.MODE_PRIVATE)

    fun loadFavorites(): List<Long> =
        (preferences.getString("favorites", "") ?: "")
            .split(",")
            .mapNotNull(String::toLongOrNull)

    fun saveFavorites(ids: Collection<Long>) {
        preferences.edit().putString("favorites", ids.joinToString(",")).apply()
    }

    fun loadPlaylists(): MutableList<Pair<String, MutableList<Long>>> {
        val result = mutableListOf<Pair<String, MutableList<Long>>>()
        val saved = JSONArray(preferences.getString("playlists", "[]") ?: "[]")
        for (i in 0 until saved.length()) {
            val item = saved.optJSONObject(i) ?: continue
            val ids = mutableListOf<Long>()
            val array = item.optJSONArray("ids") ?: JSONArray()
            for (j in 0 until array.length()) ids.add(array.optLong(j))
            val name = item.optString("name").trim()
            if (name.isNotEmpty()) result.add(name to ids)
        }
        return result
    }

    fun savePlaylists(playlists: List<Pair<String, MutableList<Long>>>) {
        val data = JSONArray()
        playlists.forEach { (name, ids) ->
            data.put(JSONObject().put("name", name).put("ids", JSONArray(ids)))
        }
        preferences.edit().putString("playlists", data.toString()).apply()
    }

    fun loadCustomTrackOrders(): Map<String, List<Long>> {
        val saved = JSONObject(preferences.getString("custom_track_orders", "{}") ?: "{}")
        val result = mutableMapOf<String, List<Long>>()
        val keys = saved.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val ids = saved.optJSONArray(key) ?: continue
            result[key] = (0 until ids.length()).map { ids.optLong(it) }
        }
        return result
    }

    fun saveCustomTrackOrders(orders: Map<String, List<Long>>) {
        val data = JSONObject()
        orders.forEach { (key, ids) -> data.put(key, JSONArray(ids)) }
        preferences.edit().putString("custom_track_orders", data.toString()).apply()
    }

    fun loadQueueIds(): List<Long> =
        (preferences.getString("queue_ids", "") ?: "")
            .split(",")
            .mapNotNull(String::toLongOrNull)

    fun loadShuffleEnabled(): Boolean = preferences.getBoolean("shuffle_enabled", false)
    fun loadRepeatMode(): Int = preferences.getInt("repeat_mode", 0)

    fun loadCrossfadeEnabled(): Boolean = preferences.getBoolean("crossfade_enabled", false)
    fun loadCrossfadeDurationSeconds(): Int =
        preferences.getInt("crossfade_duration_seconds", 5).coerceIn(1, 12)

    fun saveCrossfadeSettings(enabled: Boolean, durationSeconds: Int) {
        preferences.edit()
            .putBoolean("crossfade_enabled", enabled)
            .putInt("crossfade_duration_seconds", durationSeconds.coerceIn(1, 12))
            .apply()
    }

    fun savePlaybackModes(shuffleEnabled: Boolean, repeatMode: Int) {
        preferences.edit()
            .putBoolean("shuffle_enabled", shuffleEnabled)
            .putInt("repeat_mode", repeatMode)
            .apply()
    }

    fun loadQueueIndex(): Int = preferences.getInt("queue_index", 0)
    fun loadQueuePosition(): Long = preferences.getLong("queue_position", 0L)

    fun saveQueue(ids: List<Long>, currentIndex: Int, position: Long) {
        preferences.edit()
            .putString("queue_ids", ids.joinToString(","))
            .putInt("queue_index", currentIndex.coerceAtLeast(0))
            .putLong("queue_position", position.coerceAtLeast(0L))
            .apply()
    }

    fun saveQueuePosition(currentIndex: Int, position: Long) {
        preferences.edit()
            .putInt("queue_index", currentIndex.coerceAtLeast(0))
            .putLong("queue_position", position.coerceAtLeast(0L))
            .apply()
    }
}
