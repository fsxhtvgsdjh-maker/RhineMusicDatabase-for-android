package rhine.music.database.kotlin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.QqMusicApiClient

/**
 * 扫码登录端点回归锁（探测日期 2026-12-06，匿名实测）：
 *
 * QQ（ssl.ptlogin2.qq.com）：
 *   `/ssl/ptqrshow`  -> 302 https://www.qq.com（空 body、无 qrsig）
 *   `/ptqrshow`      -> 200 image/png + Set-Cookie: qrsig=...
 *   `/ssl/ptqrlogin` -> 302 https://www.qq.com
 *   `/ptqrlogin`     -> 200 ptuiCB('66','0','','0','二维码未失效。', '')
 *
 * 波点：
 *   `h5app.kuwo.cn/m/bodian-qr/index.html` -> 404（COS NoSuchKey）
 *   `bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=...` -> 200 text/html
 *
 * 结论：QQ 必须用不带 /ssl 的路径；波点扫码载荷必须是 bodian-oia.kuwo.cn。
 * 本文件为离线回归测试，防止端点被改回已失效的写法。
 */
class QrEndpointTest {
    @Test
    fun qqShowUrlUsesRootPtqrshow() {
        val url = QqMusicApiClient.ptqrShowUrl(0.5)
        assertTrue(url.startsWith("https://ssl.ptlogin2.qq.com/ptqrshow?"))
        assertFalse(url.contains("/ssl/ptqrshow"))
        assertTrue(url.contains("appid=716027609"))
        assertTrue(url.contains("pt_3rd_aid=100497308"))
        assertTrue(url.contains("daid=383"))
        assertTrue(url.contains("u1=https%3A%2F%2Fgraph.qq.com%2Foauth2.0%2Flogin_jump"))
    }

    @Test
    fun qqLoginUrlUsesRootPtqrloginWithToken() {
        val url = QqMusicApiClient.ptqrLoginUrl("abc")
        assertTrue(url.startsWith("https://ssl.ptlogin2.qq.com/ptqrlogin?"))
        assertFalse(url.contains("/ssl/ptqrlogin"))
        assertTrue(url.contains("from_ui=1"))
        assertTrue(url.contains("ptqrtoken="))
    }

    @Test
    fun qqLoginTokenMatchesHash33() {
        val url = QqMusicApiClient.ptqrLoginUrl("abc")
        assertEquals(QqMusicApiClient.hash33("abc", 0), url.substringAfter("ptqrtoken=").toInt())
    }

    @Test
    fun bodianScanUrlUsesOiaHost() {
        val url = BodianApiClient.qrScanUrl("36a392abb56c3d63")
        assertEquals(
            "https://bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=36a392abb56c3d63",
            url,
        )
        assertFalse(url.contains("h5app.kuwo.cn"))
    }
}
