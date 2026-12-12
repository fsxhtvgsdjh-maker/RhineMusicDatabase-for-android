package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Test
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.ArchiveTabSlot
import rhine.music.database.kotlin.ui.archiveSlotAfterPlaylistLoad

/** 载入歌单后资料库停在哪个栏：「我的歌单」优先，其次才避开搜索结果栏。 */
class ArchiveSlotRoutingTest {
    private val myPlaylists = ArchiveTabSlot(ArchiveSlotKey.LANE2, "我的歌单", "my_playlists")
    private val daily = ArchiveTabSlot(ArchiveSlotKey.LANE2, "每日推荐", "daily")
    private val liked = ArchiveTabSlot(ArchiveSlotKey.LIKED, "喜欢的歌曲", "liked")
    private val search = ArchiveTabSlot(ArchiveSlotKey.SEARCH, "搜索结果", "search")

    @Test
    fun loadsPlaylistLandsOnMyPlaylists() {
        val tabs = listOf(liked, myPlaylists, search)
        assertEquals(ArchiveSlotKey.LANE2, archiveSlotAfterPlaylistLoad(tabs, ArchiveSlotKey.LIKED, false))
        assertEquals(ArchiveSlotKey.LANE2, archiveSlotAfterPlaylistLoad(tabs, ArchiveSlotKey.SEARCH, true))
    }

    @Test
    fun keepsCurrentSlotWithoutMyPlaylists() {
        val tabs = listOf(liked, daily, search)
        assertEquals(ArchiveSlotKey.LIKED, archiveSlotAfterPlaylistLoad(tabs, ArchiveSlotKey.LIKED, false))
        assertEquals(ArchiveSlotKey.LANE2, archiveSlotAfterPlaylistLoad(tabs, ArchiveSlotKey.LANE2, false))
    }

    @Test
    fun leavesSearchSlotWhenItMirrorsTheQueue() {
        val tabs = listOf(liked, daily, search)
        // 搜索栏换成「当前歌单」时，歌单内容就在那一栏，不必换栏。
        assertEquals(ArchiveSlotKey.SEARCH, archiveSlotAfterPlaylistLoad(tabs, ArchiveSlotKey.SEARCH, false))
        // 搜索栏还是「搜索结果」时会被歌单顶掉，要落到别的栏。
        assertEquals(ArchiveSlotKey.LIKED, archiveSlotAfterPlaylistLoad(tabs, ArchiveSlotKey.SEARCH, true))
    }
}
