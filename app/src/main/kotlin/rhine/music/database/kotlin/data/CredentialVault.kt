package rhine.music.database.kotlin.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 平台凭据加密存储：Android Keystore AES-256-GCM。
 *
 * - 密文格式为 "v1:" + Base64(IV ‖ ciphertext)，IV 固定 12 字节。
 * - 读取到不带 "v1:" 前缀的旧明文时原样返回，保证升级后老配置仍可用。
 * - Keystore 不可用时写入降级为明文、读取返回空串，绝不抛出。
 */
class CredentialVault(context: Context) {
    private val appContext = context.applicationContext

    sealed interface DecryptOutcome {
        data class Success(val value: String) : DecryptOutcome
        data object Failed : DecryptOutcome
    }

    fun encrypt(plain: String): String {
        if (plain.isBlank()) return ""
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = cipher.iv
            val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val packed = ByteArray(iv.size + cipherText.size)
            System.arraycopy(iv, 0, packed, 0, iv.size)
            System.arraycopy(cipherText, 0, packed, iv.size, cipherText.size)
            PREFIX + Base64.encodeToString(packed, Base64.NO_WRAP)
        }.getOrDefault(plain)
    }

    fun decryptWithStatus(stored: String): DecryptOutcome {
        if (stored.isBlank()) return DecryptOutcome.Success("")
        if (!stored.startsWith(PREFIX)) return DecryptOutcome.Success(stored)
        return runCatching {
            val packed = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            if (packed.size <= IV_SIZE) return@runCatching DecryptOutcome.Failed
            val iv = packed.copyOfRange(0, IV_SIZE)
            val cipherText = packed.copyOfRange(IV_SIZE, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            DecryptOutcome.Success(String(cipher.doFinal(cipherText), Charsets.UTF_8))
        }.getOrDefault(DecryptOutcome.Failed)
    }

    fun decrypt(stored: String): String =
        (decryptWithStatus(stored) as? DecryptOutcome.Success)?.value.orEmpty()

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val generator = KeyGenerator.getInstance(KEY_ALGORITHM, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALGORITHM = "AES"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val ALIAS = "rhine_credential_vault_aes"
        const val PREFIX = "v1:"
        const val IV_SIZE = 12
        const val TAG_BITS = 128
    }
}
