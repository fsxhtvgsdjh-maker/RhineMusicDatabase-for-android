package rhine.music.database.kotlin.protocol

import java.math.BigInteger
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 纯 Kotlin 实现的网易云音乐协议加解密内核（取代原 libnode.so + CryptoJS / node-forge）。
 * 与 MusicBridge/local-plugins/netease/plugin.cjs 逐字节等价：
 *   - WEAPI：双层 AES-128-CBC + RSA-1024 无填充模幂
 *   - EAPI：MD5("nobody<url>use<json>md5forencrypt") 拼装 + AES-128-ECB 大写十六进制 + 响应解密
 *   - LinuxAPI：AES-128-ECB 大写十六进制
 */
object NeteaseCrypto {
    private const val IV = "0102030405060708"
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val LINUXAPI_KEY = "rFgB&h#%2?^eDg:Q"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val RSA_SPKI_BASE64 =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ3" +
            "7BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvakl" +
            "V8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44o" +
            "ncaTWz7OBGLbCiK45wIDAQAB"

    private val rsaPublicKey: RSAPublicKey by lazy {
        val decoded = Base64.getDecoder().decode(RSA_SPKI_BASE64)
        KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(decoded)) as RSAPublicKey
    }

    private val random = SecureRandom()

    data class WeapiPayload(val params: String, val encSecKey: String)

    fun weapi(jsonText: String, fixedSecretKey: String? = null): WeapiPayload {
        val secretKey = fixedSecretKey ?: buildString(16) {
            repeat(16) { append(BASE62[random.nextInt(BASE62.length)]) }
        }
        require(secretKey.length == 16) { "WEAPI secret key must be 16 chars" }
        val first = aesCbcBase64(jsonText.toByteArray(StandardCharsets.UTF_8), PRESET_KEY)
        val params = aesCbcBase64(first.toByteArray(StandardCharsets.UTF_8), secretKey)
        val encSecKey = rsaNoPaddingHex(secretKey.reversed().toByteArray(StandardCharsets.UTF_8))
        return WeapiPayload(params = params, encSecKey = encSecKey)
    }

    fun linuxapi(jsonText: String): String {
        return aesEcbEncryptHex(jsonText.toByteArray(StandardCharsets.UTF_8), LINUXAPI_KEY)
    }

    fun eapi(url: String, jsonText: String): String {
        val signSource = "nobody${url}use${jsonText}md5forencrypt"
        val digest = md5Hex(signSource.toByteArray(StandardCharsets.UTF_8))
        val payload = "$url-36cd479b6b5-$jsonText-36cd479b6b5-$digest"
        return aesEcbEncryptHex(payload.toByteArray(StandardCharsets.UTF_8), EAPI_KEY)
    }

    fun eapiDecrypt(cipherBytes: ByteArray): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(EAPI_KEY.toByteArray(StandardCharsets.UTF_8), "AES"))
        return String(cipher.doFinal(cipherBytes), StandardCharsets.UTF_8)
    }

    fun eapiDecryptHex(hexCipher: String): String {
        return eapiDecrypt(hexToBytes(hexCipher))
    }

    private fun aesCbcBase64(plain: ByteArray, key: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"),
            IvParameterSpec(IV.toByteArray(StandardCharsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain))
    }

    private fun aesEcbEncryptHex(plain: ByteArray, key: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key.toByteArray(StandardCharsets.UTF_8), "AES"))
        return bytesToHexUpper(cipher.doFinal(plain))
    }

    /** RSA/NONE (左补零至模长 128 字节后 modPow，输出小写十六进制，对齐 node-forge) */
    private fun rsaNoPaddingHex(input: ByteArray): String {
        val modulusBytes = (rsaPublicKey.modulus.bitLength() + 7) / 8
        val padded = ByteArray(modulusBytes)
        val offset = modulusBytes - input.size
        require(offset >= 0) { "RSA input exceeds modulus size" }
        System.arraycopy(input, 0, padded, offset, input.size)
        val m = BigInteger(1, padded)
        val c = m.modPow(rsaPublicKey.publicExponent, rsaPublicKey.modulus)
        val raw = c.toByteArray()
        val out = ByteArray(modulusBytes)
        if (raw.size <= modulusBytes) {
            System.arraycopy(raw, 0, out, modulusBytes - raw.size, raw.size)
        } else {
            // 去除 BigInteger 符号前导 0 字节
            System.arraycopy(raw, raw.size - modulusBytes, out, 0, modulusBytes)
        }
        return bytesToHexLower(out)
    }

    private fun md5Hex(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("MD5")
        return bytesToHexLower(md.digest(bytes))
    }

    private fun bytesToHexLower(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hex = "0123456789abcdef"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    private fun bytesToHexUpper(bytes: ByteArray): String {
        val chars = CharArray(bytes.size * 2)
        val hex = "0123456789ABCDEF"
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            chars[i * 2] = hex[v ushr 4]
            chars[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(chars)
    }

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        require(clean.length % 2 == 0) { "Odd hex length" }
        val out = ByteArray(clean.length / 2)
        for (i in out.indices) {
            out[i] = ((clean[i * 2].digitToInt(16) shl 4) or clean[i * 2 + 1].digitToInt(16)).toByte()
        }
        return out
    }
}
