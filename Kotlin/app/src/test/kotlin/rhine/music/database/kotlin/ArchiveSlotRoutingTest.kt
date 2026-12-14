package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.archiveSlotAfterPlaylistLoad
import rhine.music.database.kotlin.ui.buildArchiveTabs
import rhine.music.database.kotlin.ui.searchSlotModeOnPlaylistLoad

/** 载入歌单停在「当前歌单」栏而不是覆盖当前栏；搜索栏由此改成当前歌单，隐藏时临时补出。 */
class ArchiveSlotRoutingTest {
    private fun tabs(
        lane2: ArchiveLane2Mode = ArchiveLane2Mode.DAILY,
        playlistContext: Boolean = false,
        slotMode: ArchiveSearchSlotMode = ArchiveSearchSlotMode.SEARCH,
        reveal: Boolean = false,
) = buildArchiveTabs(
        RhineAppSettings(
            lane2Mode = lane2,
            playlistContext = playlistContext,
            searchSlotMode = slotMode,
        ),
        revealCurrentPlaylist = reveal,
    )

    @Test
    fun loadsPlaylistLandsOnCurrentPlaylistSlot() {
        assertEquals(ArchiveSlotKey.SEARCH, archiveSlotAfterPlaylistLoad())
    }

    @Test
    fun searchSlotBecomesCurrentPlaylistAfterLoad() {
        assertEquals(
            ArchiveSearchSlotMode.CURRENT_PLAYLIST,
            searchSlotModeOnPlaylistLoad(ArchiveSearchSlotMode.SEARCH),
        )
        assertEquals(
            ArchiveSearchSlotMode.CURRENT_PLAYLIST,
            searchSlotModeOnPlaylistLoad(ArchiveSearchSlotMode.CURRENT_PLAYLIST),
        )
        // 隐藏此栏是用户明确选择：不写回设置，改由 revealCurrentPlaylist 临时补出。
        assertEquals(
            ArchiveSearchSlotMode.OFF,
            searchSlotModeOnPlaylistLoad(ArchiveSearchSlotMode.OFF),
        )
    }

    @Test
    fun currentPlaylistSlotCarriesPlaylistDataSource() {
        val slot = tabs(slotMode = ArchiveSearchSlotMode.CURRENT_PLAYLIST)
            .first { it.key == ArchiveSlotKey.SEARCH }
        assertEquals("当前歌单", slot.title)
        assertEquals("current_playlist", slot.dataSource)
    }

    @Test
    fun revealedSlotOnlyFillsHiddenSearchSlot() {
        assertNull(tabs(slotMode = ArchiveSearchSlotMode.OFF).firstOrNull { it.key == ArchiveSlotKey.SEARCH })
        val revealed = tabs(slotMode = ArchiveSearchSlotMode.OFF, reveal = true)
            .first { it.key == ArchiveSlotKey.SEARCH }
        assertEquals("current_playlist", revealed.dataSource)
        // 搜索栏本来就是搜索结果时，reveal 不额外改动它。
        val search = tabs(reveal = true).first { it.key == ArchiveSlotKey.SEARCH }
        assertEquals("search", search.dataSource)
    }

    @Test
    fun dailyLaneTurnsIntoMyPlaylistsWhilePlaylistIsOpen() {
        val daily = tabs(lane2 = ArchiveLane2Mode.DAILY).first { it.key == ArchiveSlotKey.LANE2 }
        assertEquals("每日推荐", daily.title)
        val mine = tabs(lane2 = ArchiveLane2Mode.DAILY, playlistContext = true)
            .first { it.key == ArchiveSlotKey.LANE2 }
        assertEquals("我的歌单", mine.title)
        assertEquals("my_playlists", mine.dataSource)
    }

    @Test
    fun playlistsLaneKeepsMyPlaylistsTitle() {
        val mine = tabs(lane2 = ArchiveLane2Mode.PLAYLISTS).first { it.key == ArchiveSlotKey.LANE2 }
        assertEquals("我的歌单", mine.title)
        assertEquals("my_playlists", mine.dataSource)
    }
}
