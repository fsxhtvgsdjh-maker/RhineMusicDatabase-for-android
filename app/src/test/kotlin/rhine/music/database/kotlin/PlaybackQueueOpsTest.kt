package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import rhine.music.database.kotlin.data.PlaybackQueueOps
import rhine.music.database.kotlin.data.ShuffleDeck
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack
import kotlin.random.Random

class PlaybackQueueOpsTest {
    private fun track(id: String, title: String = "T$id") =
        MusicTrack(id = id, title = title, artist = "A", album = "Al", platform = MusicPlatform.NETEASE)

    @Test
    fun moveItemAdjustsCurrentIndexAcrossAllDirections() {
        val list = listOf(track("1"), track("2"), track("3"), track("4"))
        // 移动当前播放项
        val (m1, i1) = PlaybackQueueOps.moveItem(list, currentIdx = 1, from = 1, to = 3)
        assertEquals(listOf("1", "3", "4", "2"), m1.map { it.id })
        assertEquals(3, i1)

        // 从前方跨越到后方
        val (m2, i2) = PlaybackQueueOps.moveItem(list, currentIdx = 2, from = 0, to = 3)
        assertEquals(listOf("2", "3", "4", "1"), m2.map { it.id })
        assertEquals(1, i2)

        // 从后方跨越到前方
        val (m3, i3) = PlaybackQueueOps.moveItem(list, currentIdx = 1, from = 3, to = 0)
        assertEquals(listOf("4", "1", "2", "3"), m3.map { it.id })
        assertEquals(2, i3)
    }

    @Test
    fun removeItemBlocksPlayingRowAndPreservesDuplicatePositions() {
        val list = listOf(track("dup"), track("x"), track("dup"), track("y"))
        assertNull(PlaybackQueueOps.removeItem(list, currentIdx = 2, removeIdx = 2))

        val res = PlaybackQueueOps.removeItem(list, currentIdx = 2, removeIdx = 0)!!
        assertEquals(listOf("x", "dup", "y"), res.first.map { it.id })
        assertEquals(1, res.second)
        assertEquals("dup", res.first[res.second].id)
    }

    @Test
    fun enqueueBatchPreservesOrderAndShuffleDeckConsumesPriorityNextFirst() {
        val base = listOf(track("1"), track("2"), track("3"))
        val (afterNext, idx, inserted) = PlaybackQueueOps.enqueueBatch(
            tracks = base,
            currentIdx = 0,
            additions = listOf(track("a"), track("b")),
            playNext = true,
        )
        assertEquals(listOf("1", "a", "b", "2", "3"), afterNext.map { it.id })
        assertEquals(0, idx)
        assertEquals(listOf(1, 2), inserted)

        val deck = ShuffleDeck(Random(42))
        deck.enqueuePriorityNext(inserted)
        assertEquals(1, deck.nextIndex(afterNext.size, currentIdx = 0, delta = 1))
        assertEquals(2, deck.nextIndex(afterNext.size, currentIdx = 1, delta = 1))

        val deckMoved = ShuffleDeck(Random(7))
        deckMoved.enqueuePriorityNext(listOf(1, 2))
        deckMoved.onItemMoved(from = 1, to = 4)
        assertEquals(4, deckMoved.nextIndex(afterNext.size, currentIdx = 0, delta = 1))
        assertEquals(1, deckMoved.nextIndex(afterNext.size, currentIdx = 4, delta = 1))
    }
}
