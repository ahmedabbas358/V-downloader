package com.junkfood.seal.billing

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Pure Kotlin/JVM hybrid end-to-end transport encryption box (`VDLE1` / `VDLR1`)
 * matching `admin-panel/src/lib/transportCrypto.ts` bit-for-bit:
 *
 * - Ephemeral ECDH P-256 (`secp256r1`) key agreement per request (forward secrecy)
 * - RFC 5869 HKDF-SHA256 domain-separated request & response keys bound to `routePath` + `nonce`
 * - AES-256-GCM authenticated encryption (12-byte IV, 16-byte tag) with route-bound AAD
 * - Anti-replay timestamp + 16-byte random nonce inside the encrypted request body
 */
object TransportCryptoBox {
    const val HEADER_CLIENT_ID = "X-VDL-Client"
    const val CLIENT_HEADER_VALUE = "v3"
    const val HEADER_ENC_VERSION = "X-VDL-Enc"

    private const val REQ_PREFIX = "VDLE1"
    private const val RESP_PREFIX = "VDLR1"
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BYTES = 16
    private const val GCM_TAG_BITS = 128
    private const val NONCE_BYTES = 16
    private const val P256_SECRET_BYTES = 32

    private val secureRandom = SecureRandom()
    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class EncryptedRequestWrapper(val e: String)

    @Serializable
    private data class EncryptedResponseWrapper(val r: String = "")

    data class SealedRequest(
        val envelope: String,
        val bodyJson: String,
        val responseKey: ByteArray,
        val nonce: String,
    )

    /**
     * Pure RFC 5869 HKDF-SHA256 (matches Node.js `hkdfSha256` bit-for-bit).
     */
    fun hkdfSha256(
        ikm: ByteArray,
        salt: ByteArray,
        info: ByteArray,
        length: Int = 32,
    ): ByteArray {
        val effectiveSalt = if (salt.isNotEmpty()) salt else ByteArray(32)
        val extractMac = Mac.getInstance("HmacSHA256")
        extractMac.init(SecretKeySpec(effectiveSalt, "HmacSHA256"))
        val prk = extractMac.doFinal(ikm)

        val out = ByteArray(length)
        var outOffset = 0
        var prev = ByteArray(0)
        var counter = 1
        while (outOffset < length) {
            val expandMac = Mac.getInstance("HmacSHA256")
            expandMac.init(SecretKeySpec(prk, "HmacSHA256"))
            expandMac.update(prev)
            expandMac.update(info)
            expandMac.update(counter.toByte())
            prev = expandMac.doFinal()
            val copyLen = minOf(prev.size, length - outOffset)
            System.arraycopy(prev, 0, out, outOffset, copyLen)
            outOffset += copyLen
            counter++
        }
        return out
    }

    /**
     * Encrypts a JSON object string into a `VDLE1` envelope bound to [routePath].
     */
    fun sealRequest(
        payloadJson: String,
        serverPublicKeySpkiBase64: String,
        routePath: String,
        tsMs: Long = System.currentTimeMillis(),
        nonceOverride: String? = null,
    ): SealedRequest {
        require(serverPublicKeySpkiBase64.isNotBlank()) { "Server public key is required" }

        val serverPub = OfflineLicenseVerifier.decodeSpkiPublicKey(serverPublicKeySpkiBase64)
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
        val ephKeyPair = kpg.generateKeyPair()

        val keyAgreement = KeyAgreement.getInstance("ECDH")
        keyAgreement.init(ephKeyPair.private)
        keyAgreement.doPhase(serverPub, true)
        val sharedSecret = normalizeSharedSecret(keyAgreement.generateSecret())

        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val nonce =
            nonceOverride?.takeIf { it.length >= 12 }
                ?: OfflineLicenseVerifier.encodeBase64Url(
                    ByteArray(NONCE_BYTES).also { secureRandom.nextBytes(it) }
                )

        val reqKey =
            hkdfSha256(
                ikm = sharedSecret,
                salt = iv,
                info = "$REQ_PREFIX-REQ|$routePath".toByteArray(Charsets.UTF_8),
                length = 32,
            )
        val responseKey =
            hkdfSha256(
                ikm = sharedSecret,
                salt = iv,
                info = "$RESP_PREFIX-RESP|$routePath|$nonce".toByteArray(Charsets.UTF_8),
                length = 32,
            )

        val innerPlaintext =
            """{"ts":$tsMs,"nonce":"$nonce","payload":$payloadJson}""".toByteArray(Charsets.UTF_8)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(reqKey, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        cipher.updateAAD("$REQ_PREFIX|$routePath".toByteArray(Charsets.UTF_8))
        val sealedBytes = cipher.doFinal(innerPlaintext)
        val ctLen = sealedBytes.size - GCM_TAG_BYTES
        val ciphertext = sealedBytes.copyOfRange(0, ctLen)
        val tag = sealedBytes.copyOfRange(ctLen, sealedBytes.size)

        // Ensure standard X.509 SPKI encoding for cross-platform Node/Conscrypt compatibility
        val ephPubSpki =
            KeyFactory.getInstance("EC")
                .generatePublic(X509EncodedKeySpec((ephKeyPair.public as ECPublicKey).encoded))
                .encoded

        val envelope =
            listOf(
                REQ_PREFIX,
                OfflineLicenseVerifier.encodeBase64Url(ephPubSpki),
                OfflineLicenseVerifier.encodeBase64Url(iv),
                OfflineLicenseVerifier.encodeBase64Url(tag),
                OfflineLicenseVerifier.encodeBase64Url(ciphertext),
            ).joinToString(".")

        val bodyJson = json.encodeToString(EncryptedRequestWrapper(e = envelope))
        return SealedRequest(
            envelope = envelope,
            bodyJson = bodyJson,
            responseKey = responseKey,
            nonce = nonce,
        )
    }

    /**
     * Decrypts a `VDLR1` response envelope (either raw or wrapped as `{"r":"VDLR1..."}`).
     * Throws on malformed envelope, wrong route AAD, or authentication tag mismatch.
     */
    fun openResponse(
        responseBodyRaw: String,
        responseKey: ByteArray,
        routePath: String,
    ): String {
        val trimmed = responseBodyRaw.trim()
        val envelope =
            if (trimmed.startsWith("$RESP_PREFIX.")) {
                trimmed
            } else {
                val parsed = json.decodeFromString<EncryptedResponseWrapper>(trimmed)
                parsed.r.trim()
            }
        val parts = envelope.split('.')
        require(parts.size == 4 && parts[0] == RESP_PREFIX) { "Malformed encrypted response" }

        val iv = OfflineLicenseVerifier.decodeBase64Url(parts[1])
        val tag = OfflineLicenseVerifier.decodeBase64Url(parts[2])
        val ct = OfflineLicenseVerifier.decodeBase64Url(parts[3])
        require(iv.size == GCM_IV_BYTES && tag.size == GCM_TAG_BYTES) {
            "Invalid encrypted response parameters"
        }

        val combined = ByteArray(ct.size + tag.size)
        System.arraycopy(ct, 0, combined, 0, ct.size)
        System.arraycopy(tag, 0, combined, ct.size, tag.size)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(responseKey, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, iv),
        )
        cipher.updateAAD("$RESP_PREFIX|$routePath".toByteArray(Charsets.UTF_8))
        return cipher.doFinal(combined).toString(Charsets.UTF_8)
    }

    /**
     * Decrypts when [responseKey] is non-null (refusing plaintext downgrade).
     * Returns raw text only when encryption was disabled (e.g., unit tests with blank key).
     */
    fun openResponseStrict(
        responseBodyRaw: String,
        responseKey: ByteArray?,
        routePath: String,
    ): String =
        if (responseKey != null) openResponse(responseBodyRaw, responseKey, routePath)
        else responseBodyRaw

    private fun normalizeSharedSecret(raw: ByteArray): ByteArray =
        when {
            raw.size == P256_SECRET_BYTES -> raw
            raw.size < P256_SECRET_BYTES -> ByteArray(P256_SECRET_BYTES - raw.size) + raw
            else -> raw.copyOfRange(raw.size - P256_SECRET_BYTES, raw.size)
        }
}
