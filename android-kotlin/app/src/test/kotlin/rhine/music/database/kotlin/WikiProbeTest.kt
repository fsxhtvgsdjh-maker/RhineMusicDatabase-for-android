package rhine.music.database.kotlin

import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.NeteaseApiClient

/**
 * 歌曲百科接口探测（2026-12-05）结论：
 *   weapi `song/wiki`、`v1/song/wiki`、`v2/song/wiki`、`song/detail/wiki`、`song/desc`、`song/baike`、
 *   `music/baike`、`baike/song`、`wiki/song`、`song/encyclopedia`、`song/wiki/detail`、`v1/music/wiki`，
 *   以及 eapi `/api/song/wiki`、`/api/v1/song/wiki`、`/api/song/baike`、`/api/music/wiki`、
 *   `/api/song/wiki/info`、`/api/song/enhance/wiki`、`/api/v1/song/baike` 全部返回
 *   `{"code":404,"message":"接口未找到！"}`；同一批请求里 `song/lyric`、`v3/song/detail` 与
 *   eapi `/api/song/enhance/player/url/v1` 均正常返回，说明加密与请求本身无误。
 *   因此「歌曲操作」面板的百科正文只能给 Qt 的占位文案「暂无歌曲百科」。
 *
 * 本文件保留为离线回归测试：锁住详情页「歌手作品」依赖的 artistId 解析。
 */
class WikiProbeTest {
    @Test
    fun neteaseSongArrayCarriesArtistId() {
        val arr = JSONArray(
            """
            [{"id":186016,"name":"慌啥子嘛","dt":309000,
              "ar":[{"id":6452,"name":"赵本山"}],
              "al":{"id":1,"name":"慌啥子嘛（赵本山版）","picUrl":"http://p1.music.126.net/x.jpg"}}]
            """.trimIndent(),
        )
        val tracks = NeteaseApiClient.parseSongArray(arr)
        assertEquals(1, tracks.size)
        assertEquals("6452", tracks[0].artistId)
        assertEquals("赵本山", tracks[0].artist)
    }

    @Test
    fun neteaseSongArrayWithoutArtistsHasBlankArtistId() {
        val arr = JSONArray("[{\"id\":2,\"name\":\"纯音乐\",\"dt\":1000}]")
        val tracks = NeteaseApiClient.parseSongArray(arr)
        assertEquals(1, tracks.size)
        assertTrue(tracks[0].artistId.isBlank())
    }

    @Test
    fun artistIdDefaultsToBlank() {
        val track = MusicTrack(id = "1", title = "t", artist = "a", platform = MusicPlatform.NETEASE)
        assertEquals("", track.artistId)
    }
}
