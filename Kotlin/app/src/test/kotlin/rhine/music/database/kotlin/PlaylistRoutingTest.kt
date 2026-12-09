package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Test
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary

/** 发现页 / 歌单管理的取轨分流：榜单与用户歌单在 QQ / 酷狗 / 波点上接口不同。 */
class PlaylistRoutingTest {
    private fun playlist(platform: MusicPlatform, id: String, isChart: Boolean = false) =
        MusicPlaylistSummary(id, "测试歌单", "测试", "", 30, platform, isChart = isChart)

    @Test
    fun userPlaylistsUsePlaylistRoute() {
        assertEquals(PlaylistTrackRoute.NETEASE_PLAYLIST, playlistTrackRoute(playlist(MusicPlatform.NETEASE, "123")))
        assertEquals(PlaylistTrackRoute.QQ_PLAYLIST, playlistTrackRoute(playlist(MusicPlatform.QQ, "123")))
        assertEquals(PlaylistTrackRoute.KUGOU_PLAYLIST, playlistTrackRoute(playlist(MusicPlatform.KUGOU, "123")))
        assertEquals(PlaylistTrackRoute.BODIAN_PLAYLIST, playlistTrackRoute(playlist(MusicPlatform.BODIAN, "123")))
    }

    @Test
    fun chartEntriesUseChartRoute() {
        assertEquals(PlaylistTrackRoute.QQ_CHART, playlistTrackRoute(playlist(MusicPlatform.QQ, "26", isChart = true)))
        assertEquals(PlaylistTrackRoute.KUGOU_CHART, playlistTrackRoute(playlist(MusicPlatform.KUGOU, "8888", isChart = true)))
        assertEquals(PlaylistTrackRoute.BODIAN_CHART, playlistTrackRoute(playlist(MusicPlatform.BODIAN, "16", isChart = true)))
    }

    @Test
    fun platformsWithoutPlaylistApiFallBackToNone() {
        assertEquals(PlaylistTrackRoute.NONE, playlistTrackRoute(playlist(MusicPlatform.LOCAL, "1")))
    }
}
