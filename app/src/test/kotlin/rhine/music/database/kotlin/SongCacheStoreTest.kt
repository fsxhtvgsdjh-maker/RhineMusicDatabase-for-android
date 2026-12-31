package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.audio.SongCacheKeys
import rhine.music.database.kotlin.data.CachedSong
import rhine.music.database.kotlin.data.CachedSongsStore
import rhine.music.database.kotlin.protocol.MusicPlatform
import java.io.File
import java.nio.file.Files

/**
 * 手动缓存的稳定键与已缓存清单的离线回归测试。
 *
 * 键必须是「平台 : 歌曲 id : 音质档」而不是播放直链：直链带时效，换一次解析缓存就失效。
 */
class SongCacheStoreTest {

    private fun withStore(block: (CachedSongsStore, File) -> Unit) {
        val dir = Files.createTempDirectory("rmd-song-cache").toFile()
        val file = File(dir, "cached-songs.json")
        try {
            block(CachedSongsStore(file), file)
        } finally {
            runCatching { dir.deleteRecursively() }
        }
    }

    private fun song(
        id: String = "186016",
        qualityLevel: String = "lossless",
        title: String = "Mugdaxkum Bar",
        sizeBytes: Long = 12_345_678L,
        platform: MusicPlatform = MusicPlatform.NETEASE,
    ) = CachedSong(
        platform = platform,
        id = id,
        title = title,
        artist = "Abdusami Arkin",
        album = "Mugdaxkum Bar",
        coverUrl = "https://p1.music.126.net/x.jpg",
        durationMs = 309_000L,
        qualityLevel = qualityLevel,
        qualityTag = "FLAC · 1000kbps",
        streamUrl = "https://example.com/" + id + ".flac",
        sizeBytes = sizeBytes,
        cachedAtMs = 1_700_000_000_000L,
    )

    @Test
    fun keyIsStableAndScoped() {
        assertEquals(
            "rmd-song:netease:186016:lossless",
            SongCacheKeys.key(MusicPlatform.NETEASE, "186016", "lossless"),
        )
        assertEquals("rmd-song:netease:186016:auto", SongCacheKeys.key(MusicPlatform.NETEASE, " 186016 ", ""))
        assertEquals("netease:186016", SongCacheKeys.trackKey(MusicPlatform.NETEASE, " 186016 "))
        assertTrue(SongCacheKeys.isSongKey("rmd-song:netease:186016:lossless"))
        assertFalse(SongCacheKeys.isSongKey("https://example.com/a.flac"))
    }

    @Test
    fun keyDiffersPerPlatformAndQuality() {
        val netease = SongCacheKeys.key(MusicPlatform.NETEASE, "1", "lossless")
        val qq = SongCacheKeys.key(MusicPlatform.QQ, "1", "lossless")
        val standard = SongCacheKeys.key(MusicPlatform.NETEASE, "1", "standard")
        assertTrue(netease != qq && netease != standard && qq != standard)
    }

    @Test
    fun missingFileLoadsEmpty() = withStore { store, _ ->
        assertTrue(store.load().isEmpty())
        assertNull(store.find("rmd-song:netease:186016:lossless"))
        assertTrue(store.findTrack("netease:186016").isEmpty())
    }

    @Test
    fun upsertRoundTripsAllFields() = withStore { store, _ ->
        store.upsert(song())
        val loaded = store.load()
        assertEquals(1, loaded.size)
        val cached = loaded[0]
        assertEquals(MusicPlatform.NETEASE, cached.platform)
        assertEquals("186016", cached.id)
        assertEquals("Mugdaxkum Bar", cached.title)
        assertEquals("Abdusami Arkin", cached.artist)
        assertEquals("Mugdaxkum Bar", cached.album)
        assertEquals("https://p1.music.126.net/x.jpg", cached.coverUrl)
        assertEquals(309_000L, cached.durationMs)
        assertEquals("lossless", cached.qualityLevel)
        assertEquals("FLAC · 1000kbps", cached.qualityTag)
        assertEquals("https://example.com/186016.flac", cached.streamUrl)
        assertEquals(12_345_678L, cached.sizeBytes)
        assertEquals(1_700_000_000_000L, cached.cachedAtMs)
        assertEquals(SongCacheKeys.key(MusicPlatform.NETEASE, "186016", "lossless"), cached.cacheKey)
        assertEquals("netease:186016", cached.trackKey)
    }

    @Test
    fun upsertReplacesSameCacheKey() = withStore { store, _ ->
        store.upsert(song(title = "旧标题"))
        val updated = store.upsert(song(title = "新标题", sizeBytes = 999L))
        assertEquals(1, updated.size)
        assertEquals("新标题", updated[0].title)
        assertEquals(999L, store.load()[0].sizeBytes)
    }

    @Test
    fun differentQualityKeepsBothEntries() = withStore { store, _ ->
        store.upsert(song(qualityLevel = "lossless"))
        store.upsert(song(qualityLevel = "standard"))
        assertEquals(2, store.load().size)
        assertEquals(2, store.findTrack("netease:186016").size)
        assertNotNull(store.find(SongCacheKeys.key(MusicPlatform.NETEASE, "186016", "standard")))
    }

    @Test
    fun removeByCacheKeyThenByTrackThenClear() = withStore { store, _ ->
        store.upsert(song(qualityLevel = "lossless"))
        store.upsert(song(qualityLevel = "standard"))
        store.upsert(song(id = "2"))
        val afterKey = store.remove(SongCacheKeys.key(MusicPlatform.NETEASE, "186016", "lossless"))
        assertEquals(2, afterKey.size)
        val afterTrack = store.removeTrack("netease:186016")
        assertEquals(1, afterTrack.size)
        assertEquals("2", afterTrack[0].id)
        assertTrue(store.clear().isEmpty())
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun storePersistsAcrossInstances() = withStore { store, file ->
        store.upsert(song())
        val reopened = CachedSongsStore(file)
        assertEquals(1, reopened.load().size)
        assertEquals("Mugdaxkum Bar", reopened.load()[0].title)
    }

    @Test
    fun atomicSaveOverwritesCleanlyAndLeavesNoTempFile() = withStore { store, file ->
        store.save(listOf(song(id = "1", title = "A")))
        store.save(listOf(song(id = "2", title = "B"), song(id = "3", title = "C")))
        val loaded = store.load()
        assertEquals(2, loaded.size)
        assertEquals(listOf("2", "3"), loaded.map { it.id })
        assertFalse(File(file.parentFile, "${file.name}.tmp").exists())
    }
}
