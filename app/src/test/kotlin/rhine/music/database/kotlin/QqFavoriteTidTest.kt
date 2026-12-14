package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import rhine.music.database.kotlin.protocol.QqMusicApiClient

/**
 * QQ「我喜欢」定位回归锁（V3.0 修 D2 时补）：
 *
 * `PlaylistBaseRead/GetPlaylistByUin` 返回的 `v_playlist` 把系统歌单和自建歌单混在一起，
 * 「我喜欢」必须按 `dirId = 201` 认，不能按名字也不能取第一条。
 * 实测行：tid=2845240044/dir=201（我喜欢）、tid=7766044755/dir=6、tid=7749266159/dir=5。
 * 纯逻辑，离线可跑。
 */
class QqFavoriteTidTest {
    @Test
    fun picksSystemFavoriteByDirId() {
        val rows = listOf(7766044755L to 6, 2845240044L to 201, 7749266159L to 5)
        assertEquals(2845240044L, QqMusicApiClient.pickFavoriteTid(rows))
    }

    @Test
    fun ignoresRowsWithoutUsableTid() {
        assertNull(QqMusicApiClient.pickFavoriteTid(listOf(0L to 201, -1L to 201)))
    }

    @Test
    fun returnsNullWhenAccountHasNoFavoriteDir() {
        assertNull(QqMusicApiClient.pickFavoriteTid(listOf(1L to 2, 2L to 5)))
    }

    @Test
    fun emptyRowsGiveNull() {
        assertNull(QqMusicApiClient.pickFavoriteTid(emptyList()))
    }
}
