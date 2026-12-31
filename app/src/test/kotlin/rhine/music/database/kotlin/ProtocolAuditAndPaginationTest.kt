package rhine.music.database.kotlin

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.QqMusicApiClient
import rhine.music.database.kotlin.protocol.SirenApiClient
import rhine.music.database.kotlin.protocol.isPlayableAudioContentType

class ProtocolAuditAndPaginationTest {
    @Test
    fun neteaseCollectMissingTrackIdsDoesNotCapAt50Or500() {
        val direct = (1L..500L).map { id ->
            MusicTrack(id = id.toString(), title = "Track $id", artist = "Artist", platform = MusicPlatform.NETEASE)
        }
        val trackIds = JSONArray()
        for (id in 1L..1200L) {
            trackIds.put(JSONObject().put("id", id))
        }
        val (allIds, missingIds) = NeteaseApiClient.collectMissingTrackIds(direct, trackIds)
        assertEquals(1200, allIds.size)
        assertEquals(700, missingIds.size)
        assertEquals("501", missingIds.first())
        assertEquals("1200", missingIds.last())
    }

    @Test
    fun neteaseParseSubscribedAlbumsPageParsesAlbumsAndHasMore() {
        val resp = JSONObject()
            .put("count", 2)
            .put("hasMore", true)
            .put(
                "data",
                JSONArray().put(
                    JSONObject()
                        .put("id", 987654L)
                        .put("name", "Rhine Album")
                        .put("size", 12)
                        .put("picUrl", "http://p1.music.126.net/a.jpg")
                        .put("artists", JSONArray().put(JSONObject().put("name", "MSR"))),
                ),
            )
        val (albums, hasMore) = NeteaseApiClient.parseSubscribedAlbumsPage(resp)
        assertEquals(1, albums.size)
        assertEquals("987654", albums.first().id)
        assertEquals("Rhine Album", albums.first().title)
        assertEquals("MSR", albums.first().artist)
        assertEquals(12, albums.first().trackCount)
        assertTrue(albums.first().coverUrl.startsWith("https://"))
        assertTrue(hasMore)
    }

    @Test
    fun qqParseHasMoreHandlesIntegerBooleanAndString() {
        assertTrue(QqMusicApiClient.parseHasMore(JSONObject().put("hasmore", 1)))
        assertFalse(QqMusicApiClient.parseHasMore(JSONObject().put("hasmore", 0)))
        assertTrue(QqMusicApiClient.parseHasMore(JSONObject().put("hasmore", true)))
        assertFalse(QqMusicApiClient.parseHasMore(JSONObject().put("hasmore", false)))
        assertTrue(QqMusicApiClient.parseHasMore(JSONObject().put("hasmore", "1")))
        assertFalse(QqMusicApiClient.parseHasMore(JSONObject().put("hasmore", "0")))
        assertFalse(QqMusicApiClient.parseHasMore(JSONObject()))
    }

    @Test
    fun qqParseFavoriteAlbumsBuildsCoverAndReadsFields() {
        val arr = JSONArray()
            .put(
                JSONObject()
                    .put("albummid", "001ABC")
                    .put("albumname", "Lone Trail")
                    .put("singername", "MSR")
                    .put("songnum", 8),
            )
            .put(
                JSONObject()
                    .put("mid", "002XYZ")
                    .put("name", "New Release")
                    .put("singers", JSONArray().put(JSONObject().put("name", "A")).put(JSONObject().put("name", "B")))
                    .put("ex", JSONObject().put("track_nums", 5)),
            )
        val albums = QqMusicApiClient.parseFavoriteAlbums(arr)
        assertEquals(2, albums.size)
        assertEquals("001ABC", albums[0].id)
        assertEquals("Lone Trail", albums[0].title)
        assertEquals("MSR", albums[0].artist)
        assertEquals(8, albums[0].trackCount)
        assertTrue(albums[0].coverUrl.contains("001ABC.jpg"))
        assertEquals("002XYZ", albums[1].id)
        assertEquals("A / B", albums[1].artist)
        assertEquals(5, albums[1].trackCount)
    }

    @Test
    fun bodianSeparatesCollectedPlaylistsAndAlbumsWithSubscribedFlag() {
        val mixed = JSONArray()
            .put(
                JSONObject()
                    .put("id", "101")
                    .put("name", "Collected Playlist")
                    .put("sourceType", 4)
                    .put("songNum", 42),
            )
            .put(
                JSONObject()
                    .put("id", "202")
                    .put("albumId", "9001")
                    .put("name", "Collected Album")
                    .put("artist", "MSR")
                    .put("sourceType", 6)
                    .put("songNum", 10),
            )
        val playlists = BodianApiClient.parseBodianPlaylistsStatic(
            JSONObject().put("playLists", mixed),
            creator = "波点 · 收藏歌单",
            subscribed = true,
        )
        assertEquals(1, playlists.size)
        assertEquals("101", playlists.first().id)
        assertTrue(playlists.first().subscribed)
        assertFalse(playlists.first().accountPlaylist)

        val albums = BodianApiClient.parseBodianCollectedAlbums(mixed, onlyAlbumEntries = true)
        assertEquals(1, albums.size)
        assertEquals("9001", albums.first().id)
        assertEquals("Collected Album", albums.first().title)
        assertEquals(10, albums.first().trackCount)
    }

    @Test
    fun bodianParsePlaylistsStaticReadsPicCreatorNameAndMusicCount() {
        val data = JSONObject().put(
            "playLists",
            JSONArray().put(
                JSONObject()
                    .put("id", "303")
                    .put("name", "Bodian Featured")
                    .put("pic", "http://qpic.y.qq.com/music_cover/demo/300?n=1")
                    .put("creatorName", "Curator")
                    .put("musicCount", 58),
            ),
        )
        val playlists = BodianApiClient.parseBodianPlaylistsStatic(data, creator = "fallback", subscribed = false)
        assertEquals(1, playlists.size)
        val pl = playlists.first()
        assertEquals("303", pl.id)
        assertEquals("Bodian Featured", pl.title)
        assertEquals("Curator", pl.creator)
        assertEquals("https://qpic.y.qq.com/music_cover/demo/300?n=1", pl.coverUrl)
        assertEquals(58, pl.trackCount)
    }

    @Test
    fun platformLikedCountForIsolatesAccountsAndPlatforms() {
        val keys = setOf("netease:1", "netease:2", "netease:3", "qq:10", "siren:99", "local:7")
        assertEquals(0, platformLikedCountFor(MusicPlatform.QQ, isLoggedIn = false, likedKeys = keys, platformLikedTracksCount = 0))
        assertEquals(0, platformLikedCountFor(MusicPlatform.KUGOU, isLoggedIn = false, likedKeys = keys, platformLikedTracksCount = 5))
        assertEquals(3, platformLikedCountFor(MusicPlatform.NETEASE, isLoggedIn = true, likedKeys = keys, platformLikedTracksCount = 2))
        assertEquals(12, platformLikedCountFor(MusicPlatform.QQ, isLoggedIn = true, likedKeys = keys, platformLikedTracksCount = 12))
        assertEquals(1, platformLikedCountFor(MusicPlatform.SIREN, isLoggedIn = false, likedKeys = keys, platformLikedTracksCount = 0))
        assertEquals(1, platformLikedCountFor(MusicPlatform.LOCAL, isLoggedIn = false, likedKeys = keys, platformLikedTracksCount = 0))
    }

    @Test
    fun neteasePlaylistPaginationContinuesWhenPageFilteredOut() {
        assertTrue(NeteaseApiClient.shouldContinuePlaylistPagination(hasMore = true, seenCountAfter = 100, seenCountBefore = 50))
        assertFalse(NeteaseApiClient.shouldContinuePlaylistPagination(hasMore = true, seenCountAfter = 100, seenCountBefore = 100))
        assertFalse(NeteaseApiClient.shouldContinuePlaylistPagination(hasMore = false, seenCountAfter = 120, seenCountBefore = 100))
    }

    @Test
    fun sirenSlicePagePaginatesWithoutDuplicates() {
        val siren = SirenApiClient()
        val items = (1..25).map { idx ->
            MusicTrack(id = "$idx", title = "T$idx", artist = "MSR", platform = MusicPlatform.SIREN)
        }
        val page1 = siren.slicePage(items, page = 1, pageSize = 10)
        val page2 = siren.slicePage(items, page = 2, pageSize = 10)
        val page3 = siren.slicePage(items, page = 3, pageSize = 10)
        val page4 = siren.slicePage(items, page = 4, pageSize = 10)
        assertEquals((1..10).map(Int::toString), page1.map { it.id })
        assertEquals((11..20).map(Int::toString), page2.map { it.id })
        assertEquals((21..25).map(Int::toString), page3.map { it.id })
        assertTrue(page4.isEmpty())
    }

    @Test
    fun neteasePlayableAudioContentTypeRejectsHtmlAndAcceptsAudio() {
        assertTrue(isPlayableAudioContentType("audio/mpeg"))
        assertTrue(isPlayableAudioContentType("audio/mp4; codecs=\"mp4a.40.2\""))
        assertTrue(isPlayableAudioContentType("application/ogg"))
        assertTrue(isPlayableAudioContentType("application/octet-stream"))
        assertFalse(isPlayableAudioContentType("text/html; charset=utf-8"))
        assertFalse(isPlayableAudioContentType("application/json"))
        assertFalse(isPlayableAudioContentType(""))
        assertFalse(isPlayableAudioContentType(null))
    }
}
