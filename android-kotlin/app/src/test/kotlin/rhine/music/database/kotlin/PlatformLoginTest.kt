package rhine.music.database.kotlin

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.neteaseLoginErrorMessage
import rhine.music.database.kotlin.protocol.neteaseServerMessage
import rhine.music.database.kotlin.protocol.neteaseSmsSendErrorMessage
import rhine.music.database.kotlin.protocol.neteaseSmsSendPayload
import rhine.music.database.kotlin.protocol.normalizePhone

/** 登录改版涉及的纯函数：酷狗参数加密 / 脱敏 / 签名，以及两家的失败文案映射。 */
class PlatformLoginTest {
    @Test
    fun aesRoundTrip() {
        val key = KugouApiClient.randomLoginKey()
        val plain = """{"mobile":"13800000000","code":"123456"}"""
        val hex = KugouApiClient.aesEncryptHex(plain, key)
        assertEquals(plain, KugouApiClient.aesDecryptHex(hex, key))
    }

    @Test
    fun aesKeyIsSixteenLowercaseChars() {
        val key = KugouApiClient.randomLoginKey()
        assertEquals(16, key.length)
        assertTrue(key.all { it.isDigit() || it in 'a'..'z' })
    }

    @Test
    fun rsaRawEncryptIsFixedLengthAndDeterministic() {
        val plain = """{"clienttime_ms":1700000000000,"key":"abcdefghijklmnop"}"""
        val hex = KugouApiClient.rsaRawEncryptHex(plain)
        assertEquals(256, hex.length)
        assertTrue(hex.all { it.isDigit() || it in 'A'..'F' })
        assertEquals(hex, KugouApiClient.rsaRawEncryptHex(plain))
    }

    @Test
    fun maskMobileKeepsFirstTwoAndLastDigit() {
        assertEquals("13*****0", KugouApiClient.maskLoginMobile("13800000000"))
        assertEquals("123", KugouApiClient.maskLoginMobile("123"))
    }

    @Test
    fun signParamsKeyIsStableMd5() {
        val first = KugouApiClient.signParamsKey(1700000000000L, 1005, 20489)
        assertEquals(32, first.length)
        assertEquals(first, KugouApiClient.signParamsKey(1700000000000L, 1005, 20489))
        assertTrue(first != KugouApiClient.signParamsKey(1700000000001L, 1005, 20489))
    }

    @Test
    fun neteaseLoginErrorMessages() {
        assertEquals("密码错误", neteaseLoginErrorMessage(502, ""))
        assertEquals("验证码错误", neteaseLoginErrorMessage(502, "", sms = true))
        assertEquals("验证码错误或已过期，请重新获取", neteaseLoginErrorMessage(503, "", sms = true))
        assertEquals("账号不存在", neteaseLoginErrorMessage(501, ""))
        assertTrue(neteaseLoginErrorMessage(400, "").contains("手机号"))
        assertEquals("服务端文案", neteaseLoginErrorMessage(999, "服务端文案"))
    }

    /** 发码接口只认 `cellphone`；传 `phone` 会被服务端一律判成 400 参数错误。 */
    @Test
    fun neteaseSmsSendPayloadUsesCellphone() {
        val payload = neteaseSmsSendPayload("13800138000")
        assertEquals("13800138000", payload.optString("cellphone"))
        assertEquals("86", payload.optString("ctcode"))
        assertTrue(payload.isNull("phone"))
    }

    @Test
    fun neteaseServerMessageFallsBackToMsg() {
        assertEquals("手机号码不符合规范", neteaseServerMessage(JSONObject().put("message", "手机号码不符合规范")))
        assertEquals("参数错误", neteaseServerMessage(JSONObject().put("msg", "参数错误")))
        assertEquals("", neteaseServerMessage(JSONObject()))
    }

    @Test
    fun neteaseSmsErrorMessages() {
        assertEquals("验证码发送失败：手机号码不符合规范（code=400）", neteaseSmsSendErrorMessage(400, "手机号码不符合规范"))
        assertEquals("验证码发送失败：参数被拒绝（code=400），请确认手机号无误", neteaseSmsSendErrorMessage(400, ""))
        assertEquals("验证码发送过于频繁，请稍后再试", neteaseSmsSendErrorMessage(505, ""))
        assertEquals("验证码发送失败（code=999）", neteaseSmsSendErrorMessage(999, ""))
    }

    @Test
    fun normalizePhoneAcceptsCommonForms() {
        assertEquals("13800138000", normalizePhone("13800138000"))
        assertEquals("13800138000", normalizePhone(" 138 0013 8000 "))
        assertEquals("13800138000", normalizePhone("+86 138-0013-8000"))
        assertEquals("13800138000", normalizePhone("8613800138000"))
        assertNull(normalizePhone("12345"))
        assertNull(normalizePhone("23800138000"))
        assertNull(normalizePhone("1380013800a"))
    }

    @Test
    fun kugouLoginErrorMessages() {
        assertEquals("密码错误", KugouApiClient.kugouLoginErrorMessage(0, 0, "密码错误"))
        assertEquals("参数错误，请检查账号或密码", KugouApiClient.kugouLoginErrorMessage(0, 20010, ""))
        assertEquals("登录失败（status=0，error_code=12345），请检查账号或密码", KugouApiClient.kugouLoginErrorMessage(0, 12345, ""))
    }

    @Test
    fun kugouSmsSendErrorMessages() {
        assertEquals("验证码发送失败：请求参数被拒绝（错误码 20010）", KugouApiClient.kugouSmsSendErrorMessage(0, 20010, ""))
        assertEquals("验证码发送失败（status=0，error_code=999），请检查手机号", KugouApiClient.kugouSmsSendErrorMessage(0, 999, ""))
    }
}
