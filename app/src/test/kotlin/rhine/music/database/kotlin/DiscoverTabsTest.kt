package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.MusicPlatform

/**
 * 发现页标签页回归锁（TEST-REPORT-V2.7 §7 D5）：
 *
 * 「雷达歌单」只有网易云有私人雷达接口（个性化推荐歌单 + 它的曲目）。QQ / 酷狗 / 波点没有对应接口，
 * 原实现用榜单顶替，导致「雷达歌单」与「排行榜」内容一模一样；用户 2026-12-13 拍板「没有就删掉这一栏」。
 * 这里锁住删除结果，以及酷狗「每日推荐」等真实标签不受影响。
 *
 * 注意：资料库第 3 栏的 `ArchiveLane3Mode.RADAR`（界面上也叫「雷达歌单」）是另一个界面，不在本用例范围。
 */
class DiscoverTabsTest {
    private fun ids(platform: MusicPlatform) = discoverTabsFor(platform).map { it.id }

    @Test
    fun radarTabOnlyExistsForNetease() {
        assertTrue(ids(MusicPlatform.NETEASE).contains("radar"))
        assertFalse(ids(MusicPlatform.QQ).contains("radar"))
        assertFalse(ids(MusicPlatform.KUGOU).contains("radar"))
        assertFalse(ids(MusicPlatform.BODIAN).contains("radar"))
        assertFalse(ids(MusicPlatform.SIREN).contains("radar"))
        assertFalse(ids(MusicPlatform.LOCAL).contains("radar"))
    }

    @Test
    fun qqAdaptsDaily30AndUpstreamDiscoverTabs() {
        val qqTabs = discoverTabsFor(MusicPlatform.QQ)
        assertEquals(
            listOf("playlists", "daily", "guess", "new-songs", "charts", "albums", "categories", "my", "fav", "history"),
            qqTabs.map { it.id },
        )
        assertEquals("推荐歌单", qqTabs.first().label)
        assertEquals("每日 30 首", qqTabs.first { it.id == "daily" }.label)
    }

    @Test
    fun kugouBodianSirenAndLocalAdaptTabs() {
        assertEquals(
            listOf("playlists", "daily", "charts", "albums", "categories", "my", "fav", "history"),
            ids(MusicPlatform.KUGOU),
        )
        assertEquals(
            listOf("playlists", "daily", "guess", "charts", "categories", "my", "fav", "history"),
            ids(MusicPlatform.BODIAN),
        )
        assertEquals(
            listOf("catalog", "albums", "history"),
            ids(MusicPlatform.SIREN),
        )
        assertEquals("全部曲目", discoverTabsFor(MusicPlatform.SIREN).first().label)
        assertEquals(
            listOf("catalog", "history"),
            ids(MusicPlatform.LOCAL),
        )
        assertEquals("本地音乐", discoverTabsFor(MusicPlatform.LOCAL).first().label)
    }

    @Test
    fun neteaseTabOrderIsUnchanged() {
        assertEquals(
            listOf("playlists", "daily", "radar", "charts", "albums", "categories", "my", "fav", "history"),
            ids(MusicPlatform.NETEASE),
        )
    }
}
