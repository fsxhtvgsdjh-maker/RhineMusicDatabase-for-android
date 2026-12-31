package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.audio.shouldPauseLegacyPlayback
import rhine.music.database.kotlin.data.SessionTrack
import rhine.music.database.kotlin.data.UpdateChecker
import rhine.music.database.kotlin.data.decodePlaybackSessionJson
import rhine.music.database.kotlin.data.sessionTrackFromJson
import rhine.music.database.kotlin.data.toJson
import rhine.music.database.kotlin.data.toMusicTrack
import rhine.music.database.kotlin.data.toSessionTrack
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicTrack

class DataLayerParsingTest {

    @Test
    fun sessionTrackJsonRoundTripPreservesEveryField() {
        val original = SessionTrack(
            id = "186016",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            albumId = "18905",
            coverUrl = "https://p1.music.126.net/test.jpg",
            durationMs = 269_000L,
            platform = MusicPlatform.NETEASE,
            lyricUrl = "https://example.com/lyric.lrc",
            directAudioUrl = "https://example.com/audio.mp3",
            localCoverSongId = 42L,
            mediaMid = "0039MnYb0qxYhV",
            albumAudioId = "album-audio-1",
        )

        val decoded = sessionTrackFromJson(original.toJson())

        assertEquals(original, decoded)
        assertEquals("netease:186016", decoded?.cacheKey)
    }

    @Test
    fun sessionTrackFromJsonRejectsBlankIdAndFallsBackToDefaultPlatform() {
        val missingId = sessionTrackFromJson(org.json.JSONObject().put("title", "无 id"))
        assertNull(missingId)

        val unknownPlatform = sessionTrackFromJson(
            org.json.JSONObject()
                .put("id", "abc")
                .put("title", "未知平台")
                .put("platform", "not-a-platform"),
        )
        assertEquals(MusicPlatform.NETEASE, unknownPlatform?.platform)
    }

    @Test
    fun musicTrackAndSessionTrackConvertBothWays() {
        val track = MusicTrack(
            id = "42",
            title = "Control's Wishes",
            artist = "塞壬唱片-MSR",
            album = "MSR-001",
            albumId = "album-42",
            coverUrl = "https://example.com/cover.jpg",
            durationMs = 212_000L,
            platform = MusicPlatform.SIREN,
            lyricUrl = "https://example.com/l.lrc",
            directAudioUrl = "https://example.com/a.flac",
            localCoverSongId = 7L,
            mediaMid = "mid-42",
            albumAudioId = "aa-42",
        )

        val roundTripped = track.toSessionTrack().toMusicTrack()

        assertEquals(track, roundTripped)
        assertEquals(track.cacheKey, roundTripped.cacheKey)
    }

    @Test
    fun updateCheckerParsesFirstReleaseEntry() {
        val atom = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom">
              <title>Release notes from Rhine-Music-Database</title>
              <entry>
                <id>tag:github.com,2008:Repository/123456789/v1.4.0</id>
                <link rel="alternate" type="text/html" href="https://github.com/Rhine-Music-Database/Rhine-Music-Database/releases/tag/v1.4.0"/>
                <title>v1.4.0</title>
                <updated>2025-11-20T12:34:56Z</updated>
              </entry>
              <entry>
                <id>tag:github.com,2008:Repository/123456789/v1.3.25</id>
                <link rel="alternate" type="text/html" href="https://github.com/Rhine-Music-Database/Rhine-Music-Database/releases/tag/v1.3.25"/>
                <title>v1.3.25</title>
                <updated>2025-10-01T08:00:00Z</updated>
              </entry>
            </feed>
        """.trimIndent()

        val release = UpdateChecker.parseAtom(atom)

        assertEquals("v1.4.0", release?.tagName)
        assertEquals("v1.4.0", release?.title)
        assertEquals("2025-11-20T12:34:56Z", release?.publishedAt)
        assertEquals("2025-11-20", release?.publishedAt?.take(10))
        assertTrue(release?.htmlUrl.orEmpty().endsWith("/releases/tag/v1.4.0"))
    }

    @Test
    fun updateCheckerReturnsNullForBlankOrEntrylessFeed() {
        assertNull(UpdateChecker.parseAtom(""))
        assertNull(UpdateChecker.parseAtom("<feed><title>no entries</title></feed>"))
        assertNull(UpdateChecker.parseAtom("<entry><title>缺少 id 与时间</title></entry>"))
    }

    @Test
    fun decodePlaybackSessionJsonRemapsIndexWhenInvalidTracksAreDropped() {
        val raw = """
            {
              "tracks": [
                {"id": "", "title": "broken-0"},
                {"id": "10", "title": "song-10"},
                {"id": "", "title": "broken-2"},
                {"id": "20", "title": "song-20"},
                {"id": "30", "title": "song-30"}
              ],
              "index": 3,
              "positionMs": 1200,
              "wasPlaying": true,
              "savedAtMs": 999
            }
        """.trimIndent()
        val session = decodePlaybackSessionJson(raw)
        assertEquals(3, session?.tracks?.size)
        assertEquals(1, session?.index)
        assertEquals("20", session?.tracks?.get(session.index)?.id)

        // When saved index itself is dropped, selection moves to the next surviving item.
        val droppedSelected = raw.replace("\"index\": 3", "\"index\": 2")
        val session2 = decodePlaybackSessionJson(droppedSelected)
        assertEquals(1, session2?.index)
        assertEquals("20", session2?.tracks?.get(session2.index)?.id)
    }

    @Test
    fun shouldPauseLegacyPlaybackHandlesCleanDestroyNotificationStartAndProcessKill() {
        // 无起播记录：不暂停
        org.junit.Assert.assertFalse(shouldPauseLegacyPlayback(0L, 1000L, 2000L))
        // 正常销毁后重启：起播早于销毁时刻 -> 暂停；晚于销毁（通知栏新起播）-> 保留
        assertTrue(shouldPauseLegacyPlayback(900L, 1000L, 2000L))
        org.junit.Assert.assertFalse(shouldPauseLegacyPlayback(1500L, 1000L, 2000L))
        // 进程强停未走 onDestroy（uiDestroyedAtMs == 0）：早于本次界面创建 -> 暂停；晚于 -> 保留
        assertTrue(shouldPauseLegacyPlayback(1500L, 0L, 2000L))
        org.junit.Assert.assertFalse(shouldPauseLegacyPlayback(2500L, 0L, 2000L))
    }
}
