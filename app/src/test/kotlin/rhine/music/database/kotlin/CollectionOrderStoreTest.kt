package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import rhine.music.database.kotlin.data.CollectionOrderStore
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.ui.countCodePoints
import rhine.music.database.kotlin.ui.trimToCodePoints

class CollectionOrderStoreTest {
    private fun track(id: String) =
        MusicTrack(id = id, title = "T$id", artist = "A", album = "Al", platform = MusicPlatform.NETEASE)

    @Test
    fun applyManualOrderMatchesDuplicatesByOccurrenceAndAppendsNewTracks() {
        val fetched = listOf(track("a"), track("b"), track("a"), track("c"))
        val saved = listOf("netease:b", "netease:a", "netease:a")
        val ordered = CollectionOrderStore.applyManualOrder(fetched, saved)
        assertEquals(listOf("b", "a", "a", "c"), ordered.map { it.id })
    }

    @Test
    fun mergePartialReorderPreservesUnloadedTail() {
        val fullSaved = listOf("k1", "k2", "k3", "k4", "k5")
        val loadedReordered = listOf("k3", "k1", "k2")
        val merged = CollectionOrderStore.mergePartialReorder(fullSaved, loadedReordered)
        assertEquals(listOf("k3", "k1", "k2", "k4", "k5"), merged)
    }

    @Test
    fun scopeKeyIsolatesPlatformAccountAndCollection() {
        val k1 = CollectionOrderStore.scopeKey(MusicPlatform.NETEASE, "1001", "pl", "50")
        val k2 = CollectionOrderStore.scopeKey(MusicPlatform.NETEASE, "2002", "pl", "50")
        val k3 = CollectionOrderStore.scopeKey(MusicPlatform.KUGOU, "1001", "pl", "50")
        val k4 = CollectionOrderStore.scopeKey(MusicPlatform.NETEASE, "1001", "album", "50")
        assertNotEquals(k1, k2)
        assertNotEquals(k1, k3)
        assertNotEquals(k1, k4)
    }

    @Test
    fun trimToCodePointsNeverSplitsEmojiSurrogatePairs() {
        val sample = "🎵🎶🎧🎤"
        assertEquals(4, countCodePoints(sample))
        val trimmed = trimToCodePoints(sample, maxCodePoints = 2)
        assertEquals("🎵🎶", trimmed)
        assertEquals(2, countCodePoints(trimmed))
    }
}
