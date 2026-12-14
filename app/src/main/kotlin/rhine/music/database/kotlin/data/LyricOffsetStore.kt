package rhine.music.database.kotlin.data

import android.content.Context

/**
 * 逐曲歌词时间校准（毫秒，范围 ±[MAX_OFFSET_MS]）。
 */
class LyricOffsetStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("rhine_kotlin_lyric_offset", Context.MODE_PRIVATE)

    fun get(trackKey: String): Long {
        if (trackKey.isBlank()) return 0L
        return runCatching {
            prefs.getLong(prefKey(trackKey), 0L).coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS)
        }.getOrDefault(0L)
    }

    fun set(trackKey: String, offsetMs: Long) {
        if (trackKey.isBlank()) return
        runCatching {
            prefs.edit()
                .putLong(prefKey(trackKey), offsetMs.coerceIn(-MAX_OFFSET_MS, MAX_OFFSET_MS))
                .apply()
        }
    }

    fun clear() {
        runCatching { prefs.edit().clear().apply() }
    }

    private fun prefKey(trackKey: String): String = "offset:$trackKey"

    private companion object {
        const val MAX_OFFSET_MS = 1000L
    }
}
