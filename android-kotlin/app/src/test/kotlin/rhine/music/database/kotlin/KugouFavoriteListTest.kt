package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import rhine.music.database.kotlin.protocol.KugouApiClient

/**
 * 酷狗「我喜欢」定位回归锁（2026-12-13 实现云端红心时补）：
 *
 * 红心必须写进账号里那份真正的「我喜欢」，所以定位顺序是
 * 官方 is_def=2 列表 → 同名自建歌单 → 新建，三者都不能被普通自建歌单插队。
 * 纯逻辑，离线可跑。
 */
class KugouFavoriteListTest {
    private fun row(listId: String, name: String, favorite: Boolean = false) =
        KugouApiClient.CloudPlaylist(
            listId = listId,
            name = name,
            count = 0,
            coverUrl = "",
            collected = false,
            favorite = favorite,
        )

    @Test
    fun officialFavoriteWins() {
        val rows = listOf(
            row("111", "通勤"),
            row("222", "我喜欢"),
            row("333", "随便", favorite = true),
        )
        assertEquals("333", KugouApiClient.pickFavoriteListId(rows))
    }

    @Test
    fun fallsBackToSameNameOwnList() {
        val rows = listOf(row("111", "通勤"), row("222", " 我喜欢 "), row("333", "我喜欢 · 副本"))
        assertEquals("222", KugouApiClient.pickFavoriteListId(rows))
    }

    @Test
    fun returnsNullWhenNothingMatches() {
        assertNull(KugouApiClient.pickFavoriteListId(listOf(row("111", "通勤"), row("222", "收藏夹"))))
        assertNull(KugouApiClient.pickFavoriteListId(emptyList()))
    }

    @Test
    fun blankListIdIsSkipped() {
        val rows = listOf(row("", "我喜欢", favorite = true), row("222", "我喜欢"))
        assertEquals("222", KugouApiClient.pickFavoriteListId(rows))
    }

    @Test
    fun favoriteListNameIsStable() {
        assertEquals("我喜欢", KugouApiClient.FAVORITE_LIST_NAME)
    }
}
