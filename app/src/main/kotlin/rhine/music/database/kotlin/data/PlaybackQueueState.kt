package rhine.music.database.kotlin.data

import rhine.music.database.kotlin.protocol.MusicTrack
import kotlin.random.Random

/**
 * 基于真实行号的播放队列纯函数工具：
 *  - 所有移动 / 移除 / 插队操作均按行号维护，保留重复曲目的独立位置；
 *  - `ShuffleDeck` 维护行号级随机排列与「下一首」优先插队顺序，避免重复与错位。
 */
object PlaybackQueueOps {

    /**
     * 将 [from] 处的曲目移动到 [to]，并同步返回调整后的当前播放行号。
     */
    fun moveItem(
        tracks: List<MusicTrack>,
        currentIdx: Int,
        from: Int,
        to: Int,
    ): Pair<List<MusicTrack>, Int> {
        if (from !in tracks.indices || to !in tracks.indices || from == to) {
            return tracks to currentIdx
        }
        val list = tracks.toMutableList()
        val moved = list.removeAt(from)
        list.add(to, moved)
        val nextIdx = when {
            currentIdx == from -> to
            from < currentIdx && to >= currentIdx -> currentIdx - 1
            from > currentIdx && to <= currentIdx -> currentIdx + 1
            else -> currentIdx
        }
        return list to nextIdx
    }

    /**
     * 移除指定行号（禁止移除正在播放的当前行，返回 null）。
     */
    fun removeItem(
        tracks: List<MusicTrack>,
        currentIdx: Int,
        removeIdx: Int,
    ): Pair<List<MusicTrack>, Int>? {
        if (removeIdx !in tracks.indices || removeIdx == currentIdx) return null
        val list = tracks.toMutableList()
        list.removeAt(removeIdx)
        val nextIdx = if (removeIdx < currentIdx) currentIdx - 1 else currentIdx
        return list to nextIdx
    }

    /**
     * 批量加入队列或插入到「下一首」位置：
     *  - `playNext = true`：按 [additions] 原序插在 [currentIdx] 之后；
     *  - `playNext = false`：按原序追加到队尾；
     *  - 返回新队列以及本批新插入项的真实行号列表（供随机模式优先消费）。
     */
    fun enqueueBatch(
        tracks: List<MusicTrack>,
        currentIdx: Int,
        additions: List<MusicTrack>,
        playNext: Boolean,
        allowDuplicates: Boolean = false,
    ): Triple<List<MusicTrack>, Int, List<Int>> {
        if (additions.isEmpty()) return Triple(tracks, currentIdx, emptyList())
        val existingKeys = if (allowDuplicates) emptySet() else tracks.map { it.cacheKey }.toSet()
        val seenNew = HashSet<String>()
        val filtered = additions.filter { item ->
            if (allowDuplicates) {
                true
            } else {
                !existingKeys.contains(item.cacheKey) && seenNew.add(item.cacheKey)
            }
        }
        if (filtered.isEmpty()) return Triple(tracks, currentIdx, emptyList())

        val list = tracks.toMutableList()
        val insertedAt = if (playNext) {
            val at = if (tracks.isEmpty()) 0 else (currentIdx + 1).coerceIn(0, tracks.size)
            list.addAll(at, filtered)
            (at until at + filtered.size).toList()
        } else {
            val at = list.size
            list.addAll(filtered)
            (at until at + filtered.size).toList()
        }
        val safeIdx = if (list.isEmpty()) 0 else currentIdx.coerceIn(0, list.lastIndex)
        return Triple(list, safeIdx, insertedAt)
    }

    /**
     * 批量移动/删除后修正单个优先队列行号列表。
     */
    fun shiftPriorityIndicesAfterMove(indices: List<Int>, from: Int, to: Int): List<Int> =
        indices.map { idx ->
            when {
                idx == from -> to
                from < idx && to >= idx -> idx - 1
                from > idx && to <= idx -> idx + 1
                else -> idx
            }
        }

    fun shiftPriorityIndicesAfterRemove(indices: List<Int>, removeIdx: Int): List<Int> =
        indices.mapNotNull { idx ->
            when {
                idx == removeIdx -> null
                idx > removeIdx -> idx - 1
                else -> idx
            }
        }
}

/**
 * 行号级随机播放牌堆：保证一轮内不重复播放，并优先消费用户批量插入的「下一首」行号。
 */
class ShuffleDeck(private val random: Random = Random.Default) {
    private var order: MutableList<Int> = mutableListOf()
    private var orderSize: Int = 0
    private val priorityQueue: ArrayDeque<Int> = ArrayDeque()

    fun reset() {
        order.clear()
        orderSize = 0
        priorityQueue.clear()
    }

    /** 在「下一首」插入批量行号（按传入顺序依次优先播放）。 */
    fun enqueuePriorityNext(insertedIndices: List<Int>) {
        if (insertedIndices.isEmpty()) return
        // 新插队的一批放在队头，保持内部顺序。
        for (i in insertedIndices.lastIndex downTo 0) {
            priorityQueue.addFirst(insertedIndices[i])
        }
    }

    fun onItemMoved(from: Int, to: Int) {
        if (from == to) return
        order = PlaybackQueueOps.shiftPriorityIndicesAfterMove(order, from, to).toMutableList()
        val shifted = PlaybackQueueOps.shiftPriorityIndicesAfterMove(priorityQueue.toList(), from, to)
        priorityQueue.clear()
        priorityQueue.addAll(shifted)
    }

    fun onItemRemoved(removeIdx: Int, newSize: Int) {
        orderSize = newSize
        order = PlaybackQueueOps.shiftPriorityIndicesAfterRemove(order, removeIdx)
            .filter { it in 0 until newSize }
            .toMutableList()
        val shifted = PlaybackQueueOps.shiftPriorityIndicesAfterRemove(priorityQueue.toList(), removeIdx)
            .filter { it in 0 until newSize }
        priorityQueue.clear()
        priorityQueue.addAll(shifted)
    }

    fun nextIndex(size: Int, currentIdx: Int, delta: Int = 1): Int {
        if (size <= 1) return 0
        // 正向切歌时优先消费插队的「下一首」行号
        if (delta >= 0) {
            while (priorityQueue.isNotEmpty()) {
                val candidate = priorityQueue.removeFirst()
                if (candidate in 0 until size && candidate != currentIdx) {
                    order.remove(candidate)
                    return candidate
                }
            }
        }
        if (orderSize != size || order.isEmpty()) {
            refill(size, exclude = currentIdx)
        }
        if (order.isEmpty()) {
            return ((currentIdx + 1) % size + size) % size
        }
        val next = if (delta >= 0) order.removeAt(0) else order.removeAt(order.lastIndex)
        return next.coerceIn(0, size - 1)
    }

    private fun refill(size: Int, exclude: Int) {
        orderSize = size
        order = (0 until size).filter { it != exclude }.shuffled(random).toMutableList()
    }
}
