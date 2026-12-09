package com.junkfood.seal.billing

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Abstraction for authenticated encryption (AES-256-GCM) so entitlement vault logic
 * is both hardware-backed on Android and 100% unit-testable on the JVM.
 */
interface VaultCipher {
    fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray

    fun decrypt(ciphertextWithIv: ByteArray, aad: ByteArray): ByteArray
}

/**
 * Hardware-backed AndroidKeyStore AES-256-GCM cipher.
 * Keys generated inside TEE/StrongBox never leave secure hardware.
 */
class AndroidKeyStoreVaultCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : VaultCipher {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec.Builder(
                keyAlias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(4 + iv.size + encrypted.size)
            .putInt(iv.size)
            .put(iv)
            .put(encrypted)
            .array()
    }

    override fun decrypt(ciphertextWithIv: ByteArray, aad: ByteArray): ByteArray {
        require(ciphertextWithIv.size > 16) { "Corrupt vault payload" }
        val buffer = ByteBuffer.wrap(ciphertextWithIv)
        val ivLength = buffer.int
        require(ivLength in 12..16 && ivLength < ciphertextWithIv.size - 16) { "Invalid IV length" }
        val iv = ByteArray(ivLength)
        buffer.get(iv)
        val encrypted = ByteArray(buffer.remaining())
        buffer.get(encrypted)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        return cipher.doFinal(encrypted)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "vdownloader_entitlement_vault_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

/**
 * Pure-JVM AES-256-GCM implementation for unit testing tamper & AAD verification.
 */
internal class JvmAesGcmVaultCipher(
    private val secretKey: SecretKey,
    private val random: SecureRandom = SecureRandom(),
) : VaultCipher {
    override fun encrypt(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        val encrypted = cipher.doFinal(plaintext)
        return ByteBuffer.allocate(4 + iv.size + encrypted.size)
            .putInt(iv.size)
            .put(iv)
            .put(encrypted)
            .array()
    }

    override fun decrypt(ciphertextWithIv: ByteArray, aad: ByteArray): ByteArray {
        require(ciphertextWithIv.size > 16) { "Corrupt vault payload" }
        val buffer = ByteBuffer.wrap(ciphertextWithIv)
        val ivLength = buffer.int
        require(ivLength in 12..16 && ivLength < ciphertextWithIv.size - 16) { "Invalid IV length" }
        val iv = ByteArray(ivLength)
        buffer.get(iv)
        val encrypted = ByteArray(buffer.remaining())
        buffer.get(encrypted)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        if (aad.isNotEmpty()) cipher.updateAAD(aad)
        return cipher.doFinal(encrypted)
    }
}

/**
 * Tamper-evident encrypted storage for [EntitlementRecord].
 * Any modification to ciphertext, IV, tag, or AAD binding fails AEAD authentication and clears the vault.
 */
class EncryptedEntitlementVault(
    private val vaultFile: File,
    private val cipher: VaultCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun write(record: EntitlementRecord, aad: ByteArray): Result<Unit> = runCatching {
        vaultFile.parentFile?.mkdirs()
        val plaintext = json.encodeToString(record).toByteArray(Charsets.UTF_8)
        val sealed = cipher.encrypt(plaintext, aad)
        val tmpFile = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
        tmpFile.writeBytes(sealed)
        if (vaultFile.exists()) vaultFile.delete()
        if (!tmpFile.renameTo(vaultFile)) {
            tmpFile.copyTo(vaultFile, overwrite = true)
            tmpFile.delete()
        }
    }

    @Synchronized
    fun read(aad: ByteArray): EntitlementRecord? {
        if (!vaultFile.exists() || !vaultFile.isFile) return null
        return runCatching {
            val sealed = vaultFile.readBytes()
            val plaintext = cipher.decrypt(sealed, aad)
            json.decodeFromString<EntitlementRecord>(plaintext.toString(Charsets.UTF_8))
        }.getOrElse {
            // AEAD authentication failed or file was tampered with — purge immediately.
            clear()
            null
        }
    }

    @Synchronized
    fun clear() {
        runCatching {
            if (vaultFile.exists()) vaultFile.delete()
        }
    }
}
