package rhine.music.database.kotlin.protocol

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.zip.GZIPOutputStream

/**
 * 网易云听歌明细日志（NCBL）加密与封装，1:1 对标上游 `util/ncbl.js`。
 *
 * 结构：70 字节定长头 + meta 块（ChaCha20 用 RSA 包过的 keyB 加密）+ 若干数据帧
 * （gzip 后按 32 KiB 切帧，ChaCha20 用原始 keyA 加密）。
 * 压缩用 gzip：上游优先 zstd，JVM 没有 zstd，走它明确支持的 gzip 回退。
 */
internal object NeteaseNcbl {
    private const val HEADER_FIXED_LEN = 70
    private const val NCBL_VERSION = 3
    private const val META_BLOCK_TYPE = 0x4343
    private const val MAX_FRAME = 0x8000
    private const val FIELD_SEP = "\u0001"

    private val SIGMA = intArrayOf(0x61707865, 0x3320646e, 0x79622d32, 0x6b206574)
    private val random = SecureRandom()

    // 256 位模数（上游注释：已被因式分解，故这里只做公钥幂运算）
    private val RSA_N = java.math.BigInteger("fd90bd466ff9bc8a3fec2fbcf263b90d5c564879fa5d7aab89b31c1d5cb4139d", 16)
    private val RSA_E = java.math.BigInteger.valueOf(65537L)

    private fun rotl(x: Int, n: Int): Int = (x shl n) or (x ushr (32 - n))

    private fun quarterRound(s: IntArray, a: Int, b: Int, c: Int, d: Int) {
        s[a] += s[b]; s[d] = rotl(s[d] xor s[a], 16)
        s[c] += s[d]; s[b] = rotl(s[b] xor s[c], 12)
        s[a] += s[b]; s[d] = rotl(s[d] xor s[a], 8)
        s[c] += s[d]; s[b] = rotl(s[b] xor s[c], 7)
    }

    private fun readUInt32LE(buf: ByteArray, off: Int): Int =
        (buf[off].toInt() and 0xFF) or
            ((buf[off + 1].toInt() and 0xFF) shl 8) or
            ((buf[off + 2].toInt() and 0xFF) shl 16) or
            ((buf[off + 3].toInt() and 0xFF) shl 24)

    private fun chachaBlock(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        val state = IntArray(16)
        for (i in 0 until 4) state[i] = SIGMA[i]
        for (i in 0 until 8) state[4 + i] = readUInt32LE(key, i * 4)
        state[12] = counter
        state[13] = readUInt32LE(nonce, 0)
        state[14] = readUInt32LE(nonce, 4)
        state[15] = readUInt32LE(nonce, 8)
        val work = state.copyOf()
        repeat(10) {
            quarterRound(work, 0, 4, 8, 12)
            quarterRound(work, 1, 5, 9, 13)
            quarterRound(work, 2, 6, 10, 14)
            quarterRound(work, 3, 7, 11, 15)
            quarterRound(work, 0, 5, 10, 15)
            quarterRound(work, 1, 6, 11, 12)
            quarterRound(work, 2, 7, 8, 13)
            quarterRound(work, 3, 4, 9, 14)
        }
        val out = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 16) out.putInt(work[i] + state[i])
        return out.array()
    }

    internal fun chacha20(key: ByteArray, counter: Int, nonce: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var off = 0
        while (off < data.size) {
            val ks = chachaBlock(key, counter + (off ushr 6), nonce)
            val end = minOf(off + 64, data.size)
            for (i in off until end) out[i] = (data[i].toInt() xor ks[i - off].toInt()).toByte()
            off += 64
        }
        return out
    }

    /** RSA-256 key wrap：把 32 字节大端整数做 e 次幂，输出 32 字节大端。 */
    internal fun rsaWrap(keyA: ByteArray): ByteArray {
        val n = java.math.BigInteger(1, keyA).modPow(RSA_E, RSA_N).toByteArray()
        val out = ByteArray(32)
        // BigInteger.toByteArray 可能带前导 0 或短于 32 字节，统一右对齐。
        val src = if (n.size > 32) n.copyOfRange(n.size - 32, n.size) else n
        System.arraycopy(src, 0, out, 32 - src.size, src.size)
        return out
    }

    private fun gzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(data) }
        val bytes = out.toByteArray()
        // Java 的 GZIPOutputStream 把 OS 位写 0，zlib 写 3（Unix）；对齐上游逐字节一致。
        if (bytes.size >= 10) bytes[9] = 3
        return bytes
    }

    private fun le(size: Int): ByteBuffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    /** 加密整包：meta 为 cookie 上下文 JSON，body 为日志记录串。 */
    fun encryptNcbl(meta: String, body: String): ByteArray {
        val keyA = ByteArray(32).also { random.nextBytes(it) }
        val uuid = ByteArray(16).also { random.nextBytes(it) }
        uuid[6] = ((uuid[6].toInt() and 0x0F) or 0x40).toByte()
        uuid[8] = ((uuid[8].toInt() and 0x3F) or 0x80).toByte()
        val seq = ByteArray(2).also { random.nextBytes(it) }
        val baseSeq = (seq[0].toInt() and 0xFF) or ((seq[1].toInt() and 0xFF) shl 8)
        return encryptNcbl(meta, body, keyA, uuid, baseSeq)
    }

    /** 固定随机源的版本：供单测与上游 JS 逐字节对齐。 */
    internal fun encryptNcbl(
        meta: String,
        body: String,
        keyA: ByteArray,
        uuid: ByteArray,
        baseSeqValue: Int,
    ): ByteArray {
        val metaBuf = meta.toByteArray(Charsets.UTF_8)
        val bodyBuf = body.toByteArray(Charsets.UTF_8)
        if ((keyA[0].toInt() and 0xFF) >= 0xA3) keyA[0] = 0xA2.toByte()
        val keyB = rsaWrap(keyA)
        val nonce = uuid.copyOfRange(0, 12)
        val counter = readUInt32LE(uuid, 12) ushr 2

        val metaCipher = chacha20(keyB, counter, nonce, metaBuf)
        val metaBlock = le(4 + metaCipher.size).apply {
            putShort(META_BLOCK_TYPE.toShort())
            putShort(metaCipher.size.toShort())
            put(metaCipher)
        }.array()
        val headerLen = HEADER_FIXED_LEN + metaBlock.size

        val compressed = gzip(bodyBuf)
        val trailing = ByteArrayOutputStream()
        var seq = baseSeqValue
        var off = 0
        while (true) {
            val slice = compressed.copyOfRange(off, minOf(off + MAX_FRAME, compressed.size))
            val cipher = chacha20(keyA, counter, nonce, slice)
            trailing.write(le(6).putShort(cipher.size.toShort()).putInt(seq).array())
            trailing.write(cipher)
            seq++
            off += MAX_FRAME
            if (compressed.isEmpty() || off >= compressed.size) break
        }
        val trailingBytes = trailing.toByteArray()
        val frameCount = seq - baseSeqValue

        val header = le(HEADER_FIXED_LEN).apply {
            put("NCBL".toByteArray(Charsets.US_ASCII))
            putInt(NCBL_VERSION)
            putShort(headerLen.toShort())
            put(uuid)
            put(keyB)
            putInt(baseSeqValue)
            putInt(baseSeqValue + frameCount - 1)
            putInt(trailingBytes.size)
        }.array()

        return header + metaBlock + trailingBytes
    }

    /** 单条日志：`time\x01action\x01json`。 */
    fun buildRecord(timeSec: Long, action: String, dataJson: String): String =
        "$timeSec$FIELD_SEP$action$FIELD_SEP$dataJson"

    data class Multipart(val boundary: String, val fileName: String, val body: ByteArray)

    fun buildMultipart(payload: ByteArray): Multipart {
        val boundary = ByteArray(16).also { random.nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val fileName = "op_${10000 + random.nextInt(90000)}_0_${1 + (random.nextLong() and 0xFFFFFFFFL)}"
        val head = "--$boundary\r\n" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n" +
            "Content-Type: multipart/form-data\r\n\r\n"
        val foot = "\r\n--$boundary--\r\n"
        val body = head.toByteArray(Charsets.UTF_8) + payload + foot.toByteArray(Charsets.UTF_8)
        return Multipart(boundary, fileName, body)
    }
}
