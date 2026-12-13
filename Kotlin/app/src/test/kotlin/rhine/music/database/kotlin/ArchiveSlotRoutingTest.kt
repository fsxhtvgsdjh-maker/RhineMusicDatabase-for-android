package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Test
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.archiveSlotAfterPlaylistLoad
import rhine.music.database.kotlin.ui.buildArchiveTabs

/** 载入歌单后资料库停在「我的歌单」栏；歌单语境下第 2 栏改按「我的歌单」呈现。 */
class ArchiveSlotRoutingTest {
    private fun tabs(lane2: ArchiveLane2Mode, playlistContext: Boolean) = buildArchiveTabs(
        RhineAppSettings(lane2Mode = lane2, playlistContext = playlistContext),
    )

    @Test
    fun loadsPlaylistLandsOnMyPlaylists() {
        assertEquals(ArchiveSlotKey.LANE2, archiveSlotAfterPlaylistLoad())
    }

    @Test
    fun dailyLaneTurnsIntoMyPlaylistsWhilePlaylistIsOpen() {
        val daily = tabs(ArchiveLane2Mode.DAILY, false).first { it.key == ArchiveSlotKey.LANE2 }
        assertEquals("每日推荐", daily.title)
        val mine = tabs(ArchiveLane2Mode.DAILY, true).first { it.key == ArchiveSlotKey.LANE2 }
        assertEquals("我的歌单", mine.title)
        assertEquals("my_playlists", mine.dataSource)
    }

    @Test
    fun playlistsLaneKeepsMyPlaylistsTitle() {
        val mine = tabs(ArchiveLane2Mode.PLAYLISTS, false).first { it.key == ArchiveSlotKey.LANE2 }
        assertEquals("我的歌单", mine.title)
        assertEquals("my_playlists", mine.dataSource)
    }
}