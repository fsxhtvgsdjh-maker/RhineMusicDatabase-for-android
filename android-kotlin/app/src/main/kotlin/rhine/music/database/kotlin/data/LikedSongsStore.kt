package rhine.music.database.kotlin.data

import android.content.Context
import org.json.JSONArray

/**
 * 「喜欢」本地清单：键为 `平台id:歌曲id`，与 `MusicTrack.cacheKey` 同构。
 *
 * - 有账号体系的平台（网易云 / QQ / 酷狗 / 波点）在服务端写入成功后落本地，
 *   作为红心图标与「喜欢」列表的快速来源；
 * - 没有账号体系的平台（塞壬唱片 / 本地音乐）红心只落本地。
 * - 读写失败静默降级，绝不抛出。
 */
class LikedSongsStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("rhine_kotlin_liked", Context.MODE_PRIVATE)

    fun likedKeys(): Set<String> = runCatching {
        val arr = JSONArray(prefs.getString(KEY_LIKED, "[]").orEmpty())
        (0 until arr.length())
            .map { i -> arr.optString(i, "") }
            .filter { it.isNotBlank() }
            .toSet()
    }.getOrDefault(emptySet())

    fun isLiked(platformId: String, songId: String): Boolean =
        likedKeys().contains(keyOf(platformId, songId))

    /** 写入 / 移除单条，返回更新后的全量集合。 */
    fun setLiked(platformId: String, songId: String, liked: Boolean): Set<String> {
        val key = keyOf(platformId, songId)
        if (key.isBlank()) return likedKeys()
        val current = likedKeys()
        val updated = if (liked) current + key else current - key
        persist(updated)
        return updated
    }

    /** 用服务端返回的该平台 id 列表覆盖本地该平台部分，返回更新后的全量集合。 */
    fun mergePlatform(platformId: String, songIds: Collection<String>): Set<String> {
        if (platformId.isBlank()) return likedKeys()
        val prefix = "$platformId:"
        val kept = likedKeys().filterNot { it.startsWith(prefix) }.toSet()
        val updated = kept + songIds.filter { it.isNotBlank() }.map { keyOf(platformId, it) }
        persist(updated)
        return updated
    }

    private fun keyOf(platformId: String, songId: String): String =
        if (platformId.isBlank() || songId.isBlank()) "" else "$platformId:$songId"

    private fun persist(keys: Set<String>) {
        runCatching {
            val arr = JSONArray()
            keys.sorted().forEach { arr.put(it) }
            prefs.edit().putString(KEY_LIKED, arr.toString()).apply()
        }
    }

    private companion object {
        const val KEY_LIKED = "liked_songs"
    }
}
