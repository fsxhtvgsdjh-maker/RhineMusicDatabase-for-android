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
    fun kugouKeepsItsOwnDailyRecommendTab() {
        assertTrue(ids(MusicPlatform.KUGOU).contains("daily"))
        assertFalse(ids(MusicPlatform.QQ).contains("daily"))
        assertFalse(ids(MusicPlatform.BODIAN).contains("daily"))
    }

    @Test
    fun chartStaysTheFirstTabForTheThree() {
        assertEquals("playlists", discoverTabsFor(MusicPlatform.QQ).first().id)
        assertEquals("playlists", discoverTabsFor(MusicPlatform.KUGOU).first().id)
        assertEquals("playlists", discoverTabsFor(MusicPlatform.BODIAN).first().id)
        assertEquals("排行榜", discoverTabsFor(MusicPlatform.QQ).first().label)
    }

    @Test
    fun neteaseTabOrderIsUnchanged() {
        assertEquals(
            listOf("playlists", "daily", "radar", "charts", "albums", "categories", "my", "fav", "history"),
            ids(MusicPlatform.NETEASE),
        )
    }
}
