package org.fossify.musicplayer.helpers

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class TrackPlayStats(
    val playCount: Int = 0,
    val lastPlayedMs: Long = 0L
)

object PlaybackHistoryHelper {
    private const val PREFS_NAME = "playback_history_prefs"
    private const val KEY_STATS = "track_play_stats"
    private const val MIN_REPEAT_RECORD_MS = 15_000L
    private const val MAX_STORED_ENTRIES = 500

    private val gson = Gson()
    private val mapType = object : TypeToken<MutableMap<String, TrackPlayStats>>() {}.type

    @Synchronized
    fun recordPlay(context: Context, mediaStoreId: Long) {
        if (mediaStoreId <= 0L) return

        val now = System.currentTimeMillis()
        val statsMap = loadStatsMap(context)
        val key = mediaStoreId.toString()
        val existing = statsMap[key]
        if (existing != null && now - existing.lastPlayedMs < MIN_REPEAT_RECORD_MS) {
            return
        }

        statsMap[key] = TrackPlayStats(
            playCount = (existing?.playCount ?: 0) + 1,
            lastPlayedMs = now
        )

        if (statsMap.size > MAX_STORED_ENTRIES) {
            val trimmed = statsMap.entries
                .sortedByDescending { it.value.lastPlayedMs }
                .take(MAX_STORED_ENTRIES)
                .associate { it.key to it.value }
            saveStatsMap(context, trimmed)
        } else {
            saveStatsMap(context, statsMap)
        }
    }

    @Synchronized
    fun getAllStats(context: Context): Map<Long, TrackPlayStats> {
        return loadStatsMap(context).mapNotNull { (key, value) ->
            key.toLongOrNull()?.let { it to value }
        }.toMap()
    }

    private fun loadStatsMap(context: Context): MutableMap<String, TrackPlayStats> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_STATS, null) ?: return mutableMapOf()
        return try {
            gson.fromJson<MutableMap<String, TrackPlayStats>>(json, mapType) ?: mutableMapOf()
        } catch (ignored: Exception) {
            mutableMapOf()
        }
    }

    private fun saveStatsMap(context: Context, map: Map<String, TrackPlayStats>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_STATS, gson.toJson(map)).apply()
    }
}
