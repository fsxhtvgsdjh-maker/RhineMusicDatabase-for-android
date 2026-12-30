package rhine.music.database.kotlin.data

import android.content.Context
import android.content.SharedPreferences
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack

/**
 * 集合（歌单 / 专辑）本机手动排序持久化：
 * 按 `平台 + 账号 + 集合类型 + 集合 ID` 隔离保存，切换账号或音源互不覆盖，
 * 并按出现次数匹配重复曲目、在仅加载前缀时保留未加载曲目的相对位置。
 */
class CollectionOrderStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadOrder(scopeKey: String): List<String> {
        val raw = prefs.getString(scopeKey, null) ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return raw.split('\n').filter { it.isNotBlank() }
    }

    fun hasCustomOrder(scopeKey: String): Boolean = prefs.contains(scopeKey)

    fun saveOrder(scopeKey: String, tracks: List<MusicTrack>) {
        saveKeys(scopeKey, tracks.map { it.cacheKey })
    }

    fun saveKeys(scopeKey: String, keys: List<String>) {
        if (keys.isEmpty()) {
            clearOrder(scopeKey)
            return
        }
        prefs.edit().putString(scopeKey, keys.joinToString("\n")).apply()
    }

    fun clearOrder(scopeKey: String) {
        prefs.edit().remove(scopeKey).apply()
    }

    companion object {
        private const val PREFS_NAME = "rhine_collection_order"

        fun scopeKey(
            platform: MusicPlatform,
            accountKey: String,
            kind: String,
            collectionId: String,
        ): String = "${platform.id}:${accountKey.ifBlank { "guest" }}:$kind:$collectionId"

        /**
         * 将已保存的 `cacheKey` 顺序应用到服务端返回曲目列表：
         *  - 按真实出现次数消费重复曲目（如同一首歌被加入歌单 2 次，两次位置各自保留）；
         *  - 新增曲目按原始顺序追加到末尾。
         */
        fun applyManualOrder(fetched: List<MusicTrack>, savedKeys: List<String>): List<MusicTrack> {
            if (fetched.isEmpty() || savedKeys.isEmpty()) return fetched
            val buckets = LinkedHashMap<String, ArrayDeque<MusicTrack>>()
            for (track in fetched) {
                buckets.getOrPut(track.cacheKey) { ArrayDeque() }.addLast(track)
            }
            val ordered = ArrayList<MusicTrack>(fetched.size)
            for (key in savedKeys) {
                val deque = buckets[key] ?: continue
                if (deque.isNotEmpty()) {
                    ordered.add(deque.removeFirst())
                }
            }
            for (track in fetched) {
                val deque = buckets[track.cacheKey] ?: continue
                while (deque.isNotEmpty()) {
                    ordered.add(deque.removeFirst())
                }
            }
            return ordered
        }

        fun moveTrack(tracks: List<MusicTrack>, from: Int, to: Int): List<MusicTrack> {
            if (from !in tracks.indices || to !in tracks.indices || from == to) return tracks
            val list = tracks.toMutableList()
            val item = list.removeAt(from)
            list.add(to, item)
            return list
        }

        /**
         * 长列表只加载了前 N 首并调整了顺序时，保留已保存顺序中尚未加载的尾部条目。
         */
        fun mergePartialReorder(fullSavedKeys: List<String>, loadedReorderedKeys: List<String>): List<String> {
            if (fullSavedKeys.isEmpty()) return loadedReorderedKeys
            val remainingCounts = HashMap<String, Int>()
            for (key in loadedReorderedKeys) {
                remainingCounts[key] = (remainingCounts[key] ?: 0) + 1
            }
            val tail = ArrayList<String>()
            for (key in fullSavedKeys) {
                val count = remainingCounts[key] ?: 0
                if (count > 0) {
                    remainingCounts[key] = count - 1
                } else {
                    tail.add(key)
                }
            }
            return loadedReorderedKeys + tail
        }
    }
}
