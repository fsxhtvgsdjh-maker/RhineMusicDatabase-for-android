package rhine.music.database.kotlin

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rhine.music.database.kotlin.protocol.NeteaseNcbl
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * NCBL 加密层校验：ChaCha20 用 RFC 8439 §2.4.2 的标准向量，
 * 保证与上游 `util/ncbl.js` 的纯 JS 实现逐字节一致。
 */
class NeteaseNcblTest {

    private companion object {
        const val UPSTREAM_REFERENCE =
            "4e43424c030000005100101112131415161718191a1b1c1d1e1f6bbe1d33edab42781e9413abedb5d845a16ac5cbd798efc8f4bf5c57d8a1171934120000341200002d00000043430700f7834d58a5f4ae270034120000593002d97b3385d3108dc7f5730ff347ae57c5415c0035efb6360dd2f3c32366a1773e069cb276"
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun unhex(text: String): ByteArray {
        val clean = text.replace(Regex("\\s"), "")
        return ByteArray(clean.length / 2) { clean.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    @Test
    fun chacha20MatchesRfc8439Vector() {
        val key = unhex("000102030405060708090a0b0c0d0e0f101112131415161718191a1b1c1d1e1f")
        val nonce = unhex("000000000000004a00000000")
        val plain = ("Ladies and Gentlemen of the class of '99: If I could offer you only one tip " +
            "for the future, sunscreen would be it.").toByteArray(Charsets.US_ASCII)
        val expected = unhex(
            """
            6e2e359a2568f98041ba0728dd0d6981e97e7aec1d4360c20a27afccfd9fae0b
            f91b65c5524733ab8f593dabcd62b3571639d624e65152ab8f530c359f0861d8
            07ca0dbf500d6a6156a38e088a22b65e52bc514d16ccf806818ce91ab7793736
            5af90bbf74a35be6b40b8eedf2785e42874d
            """.trimIndent(),
        )
        assertArrayEquals(expected, NeteaseNcbl.chacha20(key, 1, nonce, plain))
    }

    @Test
    fun chacha20IsItsOwnInverse() {
        val key = ByteArray(32) { (it * 7).toByte() }
        val nonce = ByteArray(12) { (it * 3).toByte() }
        val data = ByteArray(5000) { (it % 251).toByte() }
        val cipher = NeteaseNcbl.chacha20(key, 9, nonce, data)
        assertArrayEquals(data, NeteaseNcbl.chacha20(key, 9, nonce, cipher))
    }

    @Test
    fun rsaWrapIs32BytesAndDeterministic() {
        val keyA = ByteArray(32) { (it + 1).toByte() }
        val a = NeteaseNcbl.rsaWrap(keyA)
        val b = NeteaseNcbl.rsaWrap(keyA)
        assertEquals(32, a.size)
        assertArrayEquals(a, b)
    }

    @Test
    fun ncblHeaderIsWellFormed() {
        val payload = NeteaseNcbl.encryptNcbl("{\"a\":1}", "123\u0001_plv\u0001{\"id\":\"1\"}")
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(4).also { buf.get(it) }
        assertEquals("NCBL", String(magic, Charsets.US_ASCII))
        assertEquals(3, buf.int)                       // version @4
        val headerLen = buf.short.toInt() and 0xFFFF   // @8
        buf.position(10 + 16 + 32)                     // uuid + keyB
        val baseSeq = buf.int                          // @58
        val lastSeq = buf.int                          // @62
        val trailingLen = buf.int                      // @66
        assertTrue("headerLen 应含 meta 块", headerLen > 70)
        assertEquals(payload.size, headerLen + trailingLen)
        assertTrue(lastSeq >= baseSeq)
        // meta 块类型固定 0x4343
        val metaType = ByteBuffer.wrap(payload, 70, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        assertEquals(0x4343, metaType)
    }

    @Test
    fun multipartFramingMatchesUpstream() {
        val part = NeteaseNcbl.buildMultipart(byteArrayOf(1, 2, 3))
        val text = String(part.body, Charsets.UTF_8)
        assertTrue(text.startsWith("--${part.boundary}\r\n"))
        assertTrue(text.contains("Content-Disposition: form-data; name=\"file\"; filename=\"${part.fileName}\""))
        assertTrue(text.endsWith("\r\n--${part.boundary}--\r\n"))
        assertEquals(32, part.boundary.length)
        assertTrue(part.fileName.startsWith("op_"))
    }

    @Test
    fun recordUsesUnitSeparator() {
        assertEquals("100\u0001_pld\u0001{}", NeteaseNcbl.buildRecord(100, "_pld", "{}"))
    }

    @Test
    fun emptyBodyStillProducesOneFrame() {
        val payload = NeteaseNcbl.encryptNcbl("{}", "")
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(58)
        val baseSeq = buf.int
        val lastSeq = buf.int
        assertEquals("空 body 也要有一帧", baseSeq, lastSeq)
    }

    @Test
    fun largeBodySplitsIntoMultipleFrames() {
        // 用不可压缩内容，确保 gzip 后仍超过 32 KiB 一帧
        val rnd = java.util.Random(42)
        val body = buildString { repeat(200_000) { append(('a' + rnd.nextInt(26))) } }
        val payload = NeteaseNcbl.encryptNcbl("{}", body)
        val buf = ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN)
        buf.position(58)
        val baseSeq = buf.int
        val lastSeq = buf.int
        assertTrue("gzip 后仍应超过一帧", lastSeq > baseSeq)
        assertTrue(hex(payload).startsWith("4e43424c"))
    }

    /**
     * 与上游 util/ncbl.js 在相同 keyA / uuid / baseSeq 下比对。
     * gzip 头第 10 字节是 OS 标记，随构建平台变化（Windows zlib 写 0x0a，我们写 3），
     * 无语义差异，比对前归一化；其余字节必须完全一致。
     */
    @Test
    fun ncblMatchesUpstreamJsByteForByte() {
        val keyA = ByteArray(32) { (it + 1).toByte() }
        val uuid = ByteArray(16) { (0x10 + it).toByte() }
        val out = NeteaseNcbl.encryptNcbl(
            meta = "{\"a\":1}",
            body = "100\u0001_plv\u0001{\"id\":\"1\"}",
            keyA = keyA,
            uuid = uuid,
            baseSeqValue = 0x1234,
        )
        val expected = unhex(UPSTREAM_REFERENCE)
        assertEquals(expected.size, out.size)
        val headerLen = ByteBuffer.wrap(out, 8, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
        assertArrayEquals(expected.copyOfRange(0, headerLen + 6), out.copyOfRange(0, headerLen + 6))
        val nonce = uuid.copyOfRange(0, 12)
        val counter = ByteBuffer.wrap(uuid, 12, 4).order(ByteOrder.LITTLE_ENDIAN).int ushr 2
        val mine = NeteaseNcbl.chacha20(keyA, counter, nonce, out.copyOfRange(headerLen + 6, out.size))
        val theirs = NeteaseNcbl.chacha20(keyA, counter, nonce, expected.copyOfRange(headerLen + 6, expected.size))
        mine[9] = 0
        theirs[9] = 0
        assertArrayEquals(theirs, mine)
    }
}
