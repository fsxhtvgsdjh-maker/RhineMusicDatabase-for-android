package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary

/**
 * 发现页首标签数据源回归锁（TEST-REPORT-V2.7 §7 D6）：
 *
 * 网易云首标签名为「推荐歌单」，内容必须是个性化推荐（未登录也能取）；登录后的自建 / 收藏歌单
 * 分别有「我的歌单」「收藏歌单」两个独立标签页，不能再顶替首标签。酷狗 / QQ / 波点的首标签是
 * 「排行榜」，各取自己的榜单列表；塞壬 / 本地没有在线歌单，必须为空而不是抛错。
 * 纯逻辑，离线可跑。
 */
class DiscoverPlaylistsTest {
    private fun pl(platform: MusicPlatform, id: String, title: String) = MusicPlaylistSummary(
        id = id,
        title = title,
        creator = "",
        coverUrl = "",
        trackCount = 0,
        platform = platform,
    )

    private val recommended = listOf(pl(MusicPlatform.NETEASE, "rec1", "私人推荐"))
    private val account = listOf(
        pl(MusicPlatform.NETEASE, "mine1", "我的自建"),
        pl(MusicPlatform.NETEASE, "sub1", "收藏的歌单"),
    )

    @Test
    fun neteaseFirstTabShowsRecommendationsEvenWhenLoggedIn() {
        val out = discoverPlaylistsFor(
            MusicPlatform.NETEASE, recommended, account, emptyList(), emptyList(), emptyList(),
        )
        assertEquals(listOf("rec1"), out.map { it.id })
    }

    @Test
    fun neteaseFallsBackToAccountPlaylistsWhenRecommendationIsEmpty() {
        val out = discoverPlaylistsFor(
            MusicPlatform.NETEASE, emptyList(), account, emptyList(), emptyList(), emptyList(),
        )
        assertEquals(listOf("mine1", "sub1"), out.map { it.id })
    }

    @Test
    fun otherPlatformsUseTheirOwnChartSource() {
        val qq = listOf(pl(MusicPlatform.QQ, "qq-chart", "巅峰榜"))
        val kugou = listOf(pl(MusicPlatform.KUGOU, "kg-chart", "酷狗TOP500"))
        val bodian = listOf(pl(MusicPlatform.BODIAN, "bd-chart", "波点榜"))
        fun ids(platform: MusicPlatform) = discoverPlaylistsFor(
            platform, recommended, account, qq, kugou, bodian,
        ).map { it.id }
        assertEquals(listOf("qq-chart"), ids(MusicPlatform.QQ))
        assertEquals(listOf("kg-chart"), ids(MusicPlatform.KUGOU))
        assertEquals(listOf("bd-chart"), ids(MusicPlatform.BODIAN))
    }

    @Test
    fun platformsWithoutDiscoverPlaylistsStayEmpty() {
        fun ids(platform: MusicPlatform) = discoverPlaylistsFor(
            platform, recommended, account, emptyList(), emptyList(), emptyList(),
        )
        assertTrue(ids(MusicPlatform.SIREN).isEmpty())
        assertTrue(ids(MusicPlatform.LOCAL).isEmpty())
    }
}
