package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.NeteaseApiClient

/**
 * 红心接口回归锁（探测日期 2026-12-06，匿名 weapi 探测，music.163.com）：
 *
 *   `like`       + {id, like, alg, source}       -> {"code":404,"message":"接口未找到！"}
 *   `song/like`  + {trackId, like, alg, time}    -> {"code":301,...}（路径存在，需登录）
 *   `song/like`  + {trackId, like, alg, source}  -> {"code":301,...}
 *   `song/like`  + {id, like, alg, source}       -> {"code":400,"message":"请求参数错误"}
 *
 * 结论：客户端必须走 `/api/song/like`，且参数名用 `trackId`。
 * 本文件为离线回归测试，防止端点被改回已下线的 `/api/like`。
 */
class LikeProbeTest {
    @Test
    fun likeEndpointIsSongLike() {
        assertEquals("/api/song/like", NeteaseApiClient.LIKE_ENDPOINT)
    }

    @Test
    fun likePayloadUsesTrackId() {
        val payload = NeteaseApiClient.likeRequestPayload("186016", true)
        assertEquals("186016", payload.optString("trackId"))
        assertTrue(payload.optBoolean("like"))
        assertEquals("itembased", payload.optString("alg"))
        assertEquals(3, payload.optInt("time"))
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
