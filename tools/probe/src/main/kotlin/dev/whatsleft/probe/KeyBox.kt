package dev.whatsleft.probe

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the API key encrypted in [file]. What decrypts it is made inside Android's own key store and never leaves it,
 * so the file is of no use anywhere else.
 */
class KeyBox(private val file: File) {
    /** Null when there is none, or when this phone can no longer decrypt it. */
    fun read(): String? {
        if (!file.exists()) return null
        return try {
            val saved = file.readBytes()
            val cipher = Cipher.getInstance(CIPHER)
            cipher.init(Cipher.DECRYPT_MODE, lock(), GCMParameterSpec(TAG_BITS, saved, 0, NONCE_BYTES))
            String(cipher.doFinal(saved, NONCE_BYTES, saved.size - NONCE_BYTES))
        } catch (_: GeneralSecurityException) {
            null
        } catch (_: ProviderException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }

    fun write(key: String) {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, lock())
        check(cipher.iv.size == NONCE_BYTES)
        file.writeBytes(cipher.iv + cipher.doFinal(key.toByteArray()))
    }

    fun forget() {
        file.delete()
    }

    private fun lock(): SecretKey {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        (store.getKey(NAME, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE)
        generator.init(
            KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val STORE = "AndroidKeyStore"
        const val NAME = "anthropic-key"
        const val CIPHER = "AES/GCM/NoPadding"
        const val NONCE_BYTES = 12
        const val TAG_BITS = 128
    }
}
