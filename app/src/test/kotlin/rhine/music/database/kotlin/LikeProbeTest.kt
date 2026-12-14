package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.NeteaseApiClient

/**
 * 红心接口回归锁（2026-12-09 对照插件 netease-2.1.6 修正）：
 *
 * 插件网易云 redlike 模块走 weapi `/api/radio/like`，参数
 * `{alg:"itembased", trackId, like, time:"3"}`；
 * 早期探测过的 `/api/song/like` 保留为历史结论（301 需登录），
 * 但插件实际使用 `/api/radio/like`，客户端以插件为准。
 *
 * 本文件为离线回归测试，防止端点 / 参数名被改回已下线的 `/api/like`。
 */
class LikeProbeTest {
    @Test
    fun likeEndpointIsRadioLike() {
        assertEquals("/api/radio/like", NeteaseApiClient.LIKE_ENDPOINT)
    }

    @Test
    fun likePayloadUsesTrackId() {
        val payload = NeteaseApiClient.likeRequestPayload("186016", true)
        assertEquals("186016", payload.optString("trackId"))
        assertTrue(payload.optBoolean("like"))
        assertEquals("itembased", payload.optString("alg"))
        assertEquals("3", payload.optString("time"))
        assertFalse(payload.has("id"))
        assertFalse(payload.has("source"))
    }

    @Test
    fun likePayloadTrimsIdAndCarriesUnlikeFlag() {
        val payload = NeteaseApiClient.likeRequestPayload(" 186016 ", false)
        assertEquals("186016", payload.optString("trackId"))
        assertFalse(payload.optBoolean("like"))
    }
}
