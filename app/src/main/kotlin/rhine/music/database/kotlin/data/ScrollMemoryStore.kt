package rhine.music.database.kotlin.data

/**
 * 进程内列表滚动位置记忆：按 `平台 + 账号 + 页面 + 查询/标签` 保存和恢复
 * `LazyListState` 的 `(firstVisibleItemIndex, firstVisibleItemScrollOffset)`。
 */
object ScrollMemoryStore {
    private val positions = HashMap<String, Pair<Int, Int>>()

    fun key(
        platformId: String,
        accountKey: String,
        pageId: String,
        subKey: String = "",
    ): String = "$platformId:${accountKey.ifBlank { "guest" }}:$pageId:$subKey"

    fun save(key: String, index: Int, offset: Int) {
        if (key.isBlank()) return
        positions[key] = index.coerceAtLeast(0) to offset.coerceAtLeast(0)
    }

    fun restore(key: String): Pair<Int, Int> {
        if (key.isBlank()) return 0 to 0
        return positions[key] ?: (0 to 0)
    }

    fun clearPrefix(prefix: String) {
        positions.keys.removeAll { it.startsWith(prefix) }
    }
}
