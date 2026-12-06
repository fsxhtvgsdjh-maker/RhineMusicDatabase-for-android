package rhine.music.database.kotlin.data

import android.content.Context
import org.json.JSONArray

/**
 * 搜索历史（最多 [MAX_SEARCH] 条）与播放历史（最多 [MAX_PLAY] 条）。
 * 新条目置顶，重复条目去重；读写失败静默降级为只读内存结果。
 */
class RhineHistoryStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("rhine_kotlin_history", Context.MODE_PRIVATE)

    fun searchHistory(): List<String> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_SEARCH, "[]").orEmpty())
        (0 until arr.length())
            .map { i -> arr.optString(i, "") }
            .filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    fun addSearch(keyword: String) {
        val query = keyword.trim()
        if (query.isBlank()) return
        val updated = (listOf(query) + searchHistory().filterNot { it.equals(query, ignoreCase = true) })
            .take(MAX_SEARCH)
        persistStrings(KEY_SEARCH, updated)
    }

    fun clearSearch() {
        runCatching { prefs.edit().remove(KEY_SEARCH).apply() }
    }

    fun playHistory(): List<SessionTrack> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_PLAY, "[]").orEmpty())
        (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let(::sessionTrackFromJson)
        }
    }.getOrDefault(emptyList())

    fun addPlay(track: SessionTrack) {
        if (track.id.isBlank()) return
        val key = track.cacheKey
        val updated = (listOf(track) + playHistory().filterNot { it.cacheKey == key }).take(MAX_PLAY)
        runCatching {
            val arr = JSONArray()
            updated.forEach { arr.put(it.toJson()) }
            prefs.edit().putString(KEY_PLAY, arr.toString()).apply()
        }
    }

    fun clearPlay() {
        runCatching { prefs.edit().remove(KEY_PLAY).apply() }
    }

    private fun persistStrings(key: String, values: List<String>) {
        runCatching {
            val arr = JSONArray()
            values.forEach { arr.put(it) }
            prefs.edit().putString(key, arr.toString()).apply()
        }
    }

    private companion object {
        const val KEY_SEARCH = "search_history"
        const val KEY_PLAY = "play_history"
        const val MAX_SEARCH = 12
        const val MAX_PLAY = 200
    }
}
