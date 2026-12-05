package rhine.music.database.kotlin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.LyricsParser
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicSource
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.QqMusicApiClient
import rhine.music.database.kotlin.protocol.SirenApiClient

/**
 * 网易云目录 / 评论解析单元测试（基于真实响应脱敏后的 fixtures，不触网）。
 */
class NeteaseDirectoryParsingTest {

    private fun fixtureText(name: String): String {
        val stream = javaClass.getResourceAsStream("/fixtures/$name")
            ?: error("缺少测试数据：/fixtures/$name")
        return stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private fun fixtureJson(name: String): JSONObject = JSONObject(fixtureText(name))

    @Test
    fun parseAlbumArrayReadsSearchAlbums() {
        val result = fixtureJson("netease_search_album.json").getJSONObject("result")
        val albums = NeteaseApiClient.parseAlbumArray(result.getJSONArray("albums"))
        assertEquals(2, albums.size)
        val album = albums[0]
        assertEquals("135740501", album.id)
        assertEquals("30", album.title)
        assertEquals("Adele", album.artist)
        assertEquals(12, album.trackCount)
        assertEquals(1_637_251_200_000L, album.publishTimeMs)
        assertEquals(MusicPlatform.NETEASE, album.platform)
        assertTrue(album.coverUrl.startsWith("https://p1.music.126.net/"))
    }

    @Test
    fun parseAlbumArrayReadsArtistHotAlbums() {
        val root = fixtureJson("netease_artist_albums.json")
        val albums = NeteaseApiClient.parseAlbumArray(root.getJSONArray("hotAlbums"))
        assertEquals(2, albums.size)
        assertTrue(albums[0].title.isNotBlank())
        assertTrue(albums[0].artist.isNotBlank())
        assertTrue(albums[0].trackCount > 0)
        assertEquals(MusicPlatform.NETEASE, albums[0].platform)
    }

    @Test
    fun parseArtistArrayReadsSearchArtists() {
        val result = fixtureJson("netease_search_artist.json").getJSONObject("result")
        val artists = NeteaseApiClient.parseArtistArray(result.getJSONArray("artists"))
        assertEquals(2, artists.size)
        assertEquals("46487", artists[0].id)
        assertEquals("Adele", artists[0].name)
        assertTrue(artists[0].songCount > 0)
        assertTrue(artists[0].albumCount > 0)
        assertEquals(MusicPlatform.NETEASE, artists[0].platform)
    }

    @Test
    fun parsePlaylistArrayReadsSearchCategoryAndToplist() {
        val search = fixtureJson("netease_search_playlist.json").getJSONObject("result")
        val fromSearch = NeteaseApiClient.parsePlaylistArray(search.getJSONArray("playlists"))
        assertEquals(2, fromSearch.size)
        assertTrue(fromSearch[0].title.isNotBlank())
        assertTrue(fromSearch[0].creator.isNotBlank())
        assertEquals(MusicPlatform.NETEASE, fromSearch[0].platform)

        val category = fixtureJson("netease_playlist_list.json")
        val fromCategory = NeteaseApiClient.parsePlaylistArray(category.getJSONArray("playlists"))
        assertEquals(2, fromCategory.size)
        assertTrue(fromCategory[0].trackCount > 0)

        val toplist = fixtureJson("netease_toplist.json")
        val fromToplist = NeteaseApiClient.parsePlaylistArray(toplist.getJSONArray("list"))
        assertEquals(2, fromToplist.size)
        assertTrue(fromToplist[0].title.isNotBlank())
    }

    @Test
    fun parseSongArrayReadsAlbumSongs() {
        val root = fixtureJson("netease_album_detail.json")
        val tracks = NeteaseApiClient.parseSongArray(root.getJSONArray("songs"))
        assertEquals(2, tracks.size)
        val track = tracks[0]
        assertTrue(track.id.isNotBlank())
        assertTrue(track.title.isNotBlank())
        assertTrue(track.artist.isNotBlank())
        assertTrue(track.durationMs > 0L)
        assertEquals(MusicPlatform.NETEASE, track.platform)
        assertTrue(track.coverUrl.startsWith("https://"))
    }

    @Test
    fun parseCommentArrayReadsHotAndLatestComments() {
        val root = fixtureJson("netease_comments.json")
        val comments = NeteaseApiClient.parseCommentArray(root.getJSONArray("comments"))
        assertEquals(2, comments.size)
        assertTrue(comments[0].id.isNotBlank())
        assertTrue(comments[0].userName.isNotBlank())
        assertTrue(comments[0].content.isNotBlank())
        assertTrue(comments[0].timeMs > 0L)
        assertTrue(comments[0].avatarUrl.startsWith("https://"))

        val hot = NeteaseApiClient.parseCommentArray(root.getJSONArray("hotComments"), hot = true)
        assertEquals(2, hot.size)
        assertTrue(hot.all { it.hot })
    }

    @Test
    fun lyricFixtureParsesIntoDocumentWithWordTiming() {
        val root = fixtureJson("netease_lyric_yrc.json")
        val lrc = root.getJSONObject("lrc").getString("lyric")
        val yrc = root.getJSONObject("yrc").getString("lyric")
        val document = LyricsParser.parse(raw = lrc, karaokeRaw = yrc)
        assertTrue(document.lines.isNotEmpty())
        assertTrue(document.hasWordTiming)
        assertEquals(lrc, document.raw)
        assertEquals(yrc, document.karaokeRaw)
        assertTrue(document.lines.any { it.words.isNotEmpty() })
    }

    @Test
    fun everyRemoteClientImplementsMusicSource() {
        val sources: List<MusicSource> = listOf(
            NeteaseApiClient(),
            QqMusicApiClient(),
            KugouApiClient(),
            BodianApiClient(),
            SirenApiClient(),
        )
        assertEquals(MusicPlatform.NETEASE, sources[0].platform)
        assertEquals(MusicPlatform.QQ, sources[1].platform)
        assertEquals(MusicPlatform.KUGOU, sources[2].platform)
        assertEquals(MusicPlatform.BODIAN, sources[3].platform)
        assertEquals(MusicPlatform.SIREN, sources[4].platform)
    }
}
