package rhine.music.database.kotlin

import android.content.pm.ActivityInfo
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.LyricsParser
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.QqMusicApiClient
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.buildArchiveTabs

class NeteaseProtocolParsingTest {
    @Test
    fun parseLrcLinesOrdersTimestampsAndStripsMetadata() {
        val raw = """
            [ti:心动一半]
            [00:12.50]第一句歌词
            [01:02.100][00:25.25]副歌重复句
        """.trimIndent()
        val lines = LyricsParser.parseLrc(raw)
        assertEquals(3, lines.size)
        assertEquals(12_500L, lines[0].timeMs)
        assertEquals("第一句歌词", lines[0].text)
        assertEquals(25_250L, lines[1].timeMs)
        assertEquals("副歌重复句", lines[1].text)
        assertEquals(62_100L, lines[2].timeMs)
    }

    @Test
    fun parseSongArrayAndPersonalizedNewSongsMatchSchema() {
        val songs = JSONArray(
            """
            [
              {
                "id": 186016,
                "name": "晴天",
                "dt": 269000,
                "ar": [{"id": 6452, "name": "周杰伦"}],
                "al": {"id": 18905, "name": "叶惠美", "picUrl": "http://p1.music.126.net/test.jpg"}
              }
            ]
            """.trimIndent(),
        )
        val parsed = NeteaseApiClient.parseSongArray(songs)
        assertEquals(1, parsed.size)
        assertEquals("186016", parsed[0].id)
        assertEquals("晴天", parsed[0].title)
        assertEquals("周杰伦", parsed[0].artist)
        assertEquals("叶惠美", parsed[0].album)
        assertEquals("https://p1.music.126.net/test.jpg?param=512y512", parsed[0].coverUrl)
        assertEquals(MusicPlatform.NETEASE, parsed[0].platform)

        val newsongs = JSONArray(
            """
            [
              {
                "id": 2001,
                "name": "Control's Wishes",
                "picUrl": "http://p2.music.126.net/cover.jpg",
                "song": {
                  "id": 2001,
                  "duration": 212000,
                  "artists": [{"name": "塞壬唱片-MSR"}]
                }
              }
            ]
            """.trimIndent(),
        )
        val parsedNew = NeteaseApiClient.parsePersonalizedNewSongs(newsongs)
        assertEquals(1, parsedNew.size)
        assertEquals("2001", parsedNew[0].id)
        assertEquals("Control's Wishes", parsedNew[0].title)
        assertEquals("塞壬唱片-MSR", parsedNew[0].artist)
        assertEquals("https://p2.music.126.net/cover.jpg?param=512y512", parsedNew[0].coverUrl)
    }

    @Test
    fun archiveLaneModesPersistAcrossAllSixPlatforms() {
        val customSettings = RhineAppSettings(
            platform = MusicPlatform.SIREN,
            showLikedTab = true,
            lane2Mode = ArchiveLane2Mode.DAILY,
            lane3Mode = ArchiveLane3Mode.RADAR,
            showAlbumsTab = false,
            searchSlotMode = ArchiveSearchSlotMode.SEARCH,
        )
        assertEquals(6, MusicPlatform.entries.size)
        val expected = mapOf(
            MusicPlatform.NETEASE to listOf("喜欢的歌曲", "每日推荐", "雷达歌单", "搜索结果"),
            MusicPlatform.QQ to listOf("喜欢的歌曲", "每日 30 首", "飙升榜", "搜索结果"),
            MusicPlatform.KUGOU to listOf("喜欢的歌曲", "每日推荐", "酷狗飙升", "搜索结果"),
            MusicPlatform.BODIAN to listOf("喜欢的歌曲", "每日推荐", "猜你想听", "搜索结果"),
            MusicPlatform.SIREN to listOf("喜欢的歌曲", "全部曲目", "搜索结果"),
            MusicPlatform.LOCAL to listOf("喜欢的歌曲", "本地音乐", "本地检索"),
        )
        for (p in MusicPlatform.entries) {
            val tabs = buildArchiveTabs(customSettings.copy(platform = p))
            assertEquals(expected.getValue(p), tabs.map { it.title })
            assertTrue(tabs.any { it.key == ArchiveSlotKey.LANE2 })
        }
    }

    @Test
    fun qqMusicuParsingAndHash33MatchUpstream() {
        assertEquals(1173109114, QqMusicApiClient.hash33("test_qrsig_123", 0))
        assertEquals(1208133484, QqMusicApiClient.hash33("test_pskey_value", 5381))
        assertEquals(
            1110890379,
            QqMusicApiClient.hash33("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789", 0),
        )
        val items = JSONArray(
            """
            [
              {
                "mid": "0039MnYb0qxYhV",
                "title": "晴天",
                "singer": [{"name": "周杰伦"}],
                "album": {"mid": "000MkMni19ClKG", "name": "叶惠美"},
                "file": {"media_mid": "0039MnYb0qxYhV"},
                "interval": 269
              }
            ]
            """.trimIndent(),
        )
        val parsed = QqMusicApiClient.parseMusicuSongs(items)
        assertEquals(1, parsed.size)
        assertEquals("0039MnYb0qxYhV", parsed[0].id)
        assertEquals("0039MnYb0qxYhV", parsed[0].mediaMid)
        assertEquals(269_000L, parsed[0].durationMs)
        assertEquals("https://y.gtimg.cn/music/photo_new/T002R500x500M000000MkMni19ClKG.jpg", parsed[0].coverUrl)
        assertEquals(MusicPlatform.QQ, parsed[0].platform)
    }

    @Test
    fun kugouAndBodianSignaturesAreDeterministic() {
        val kgSig = KugouApiClient.signatureAndroidParams(
            mapOf("appid" to "1005", "clientver" to "20489", "keyword" to "hello"),
        )
        assertEquals(32, kgSig.length)
        val kgKey = KugouApiClient.signKey("abc123", "mid001", 0L, 1005)
        assertEquals(32, kgKey.length)

        val bdSign = BodianApiClient.signQuery("/api/play/music/v2/audioUrl", mapOf("musicId" to "12345", "br" to "320kmp3"))
        assertEquals(32, bdSign.length)
        val bdKpk = BodianApiClient.signKpk("/api/play/music/v2/audioUrl", mapOf("musicId" to "12345"))
        assertEquals(32, bdKpk.length)
        assertTrue(BodianApiClient.xorBase64("{\"devId\":\"1\"}").isNotEmpty())
    }

    @Test
    fun expandedSettingsDefaultsPreserveCredentialsAndResolveThemeAndScope() {
        assertEquals(listOf(CdDetailScope.EXTENDED, CdDetailScope.SELECTED_ONLY), CdDetailScope.entries)
        assertTrue(RhineAppSettings().autoRotate)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, RhineAppSettings.requestedOrientationFor(true))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, RhineAppSettings.requestedOrientationFor(false))
        val custom = RhineAppSettings(
            platform = MusicPlatform.KUGOU,
            qqCookie = "uin=123; qm_keyst=abc",
            kugouCookie = "userid=99; token=tok",
            audioOutputPolicy = AudioOutputPolicy.SOURCE,
            alternateSource = true,
            singlePlayMode = SinglePlayMode.APPEND,
            autoRotate = false,
            detailAutoplay = true,
            keepListOnSwitch = true,
            themeMode = ThemeMode.SYSTEM,
            archiveMaskPercent = 80,
            startupAnimation = true,
            vsyncEnabled = false,
            renderScalePercent = 75,
            aaMode = AaMode.SSAA,
            aaScalePercent = 150,
            cdDetailScope = CdDetailScope.SELECTED_ONLY,
            motionMode = MotionMode.REDUCED,
            discRotation = false,
            showPerformanceHud = true,
        )
        assertTrue(custom.resolveDark(systemDark = true))
        assertTrue(!custom.resolveDark(systemDark = false))
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, custom.resolveRequestedOrientation())

        val restored = custom.restoredDefaults()
        assertEquals(MusicPlatform.KUGOU, restored.platform)
        assertEquals("uin=123; qm_keyst=abc", restored.qqCookie)
        assertEquals("userid=99; token=tok", restored.kugouCookie)
        assertTrue(restored.autoRotate)
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_USER, restored.resolveRequestedOrientation())
        assertEquals(CdDetailScope.EXTENDED, restored.cdDetailScope)
        assertEquals(85, restored.renderScalePercent)
        assertEquals(SoundQuality.LOSSLESS, restored.soundQuality)
        assertEquals(AudioOutputPolicy.SYSTEM, restored.audioOutputPolicy)
        assertEquals(AaMode.OFF, restored.aaMode)
    }

    @Test
    fun opticalSceneControllerCdDetailScopeRespectsSelectedOnlyVsExtended() {
        val controller = OpticalSceneController().apply {
            trackCount = 30
            selectTrack(10)
            detailScope = CdDetailScope.EXTENDED
            fastForwardForTest(2.0) // 入场结束后邻卡才进入视野
        }
        val extendedFrame = controller.stepAndBuildFrame(1440, 2560)
        assertTrue(extendedFrame.heroActors.size > 1)
        assertTrue(extendedFrame.heroActors.any { it.isSelected })
        assertTrue(extendedFrame.heroActors.any { it.isNeighborDetail })

        controller.detailScope = CdDetailScope.SELECTED_ONLY
        val selectedOnlyFrame = controller.stepAndBuildFrame(1440, 2560)
        assertEquals(1, selectedOnlyFrame.heroActors.size)
        assertTrue(selectedOnlyFrame.heroActors[0].isSelected)
    }
}
