package com.junkfood.seal.billing

import java.security.KeyFactory
import java.security.PublicKey
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class SignedLicensePayload(
    val licenseId: String,
    val productId: String,
    val packageName: String,
    val issuedAtMs: Long,
    val expiresAtMs: Long? = null,
    val isLifetime: Boolean = false,
)

sealed interface LicenseVerificationResult {
    data class Valid(val payload: SignedLicensePayload) : LicenseVerificationResult

    data class Invalid(val reason: String) : LicenseVerificationResult
}

/**
 * Cryptographic asymmetric license verifier (`SHA256withECDSA` over P-256)
 * for direct (non-Play) distribution channels.
 *
 * Token format: `VDL1.<base64url(payloadJson)>.<base64url(derSignature)>`
 */
object OfflineLicenseVerifier {

    private const val PREFIX = "VDL1"
    private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"

    private val json = Json { ignoreUnknownKeys = true }

    fun verify(
        licenseToken: String,
        publicKeySpkiBase64: String,
        expectedPackageName: String,
        nowWallMs: Long,
    ): LicenseVerificationResult {
        if (publicKeySpkiBase64.isBlank()) {
            return LicenseVerificationResult.Invalid("License public key is not configured")
        }
        val clean = licenseToken.trim()
        val parts = clean.split('.')
        if (parts.size != 3 || parts[0] != PREFIX) {
            return LicenseVerificationResult.Invalid("Malformed license key format")
        }

        val payloadBytes =
            runCatching { decodeBase64Url(parts[1]) }.getOrNull()
                ?: return LicenseVerificationResult.Invalid("Invalid license payload encoding")
        val signatureBytes =
            runCatching { decodeBase64Url(parts[2]) }.getOrNull()
                ?: return LicenseVerificationResult.Invalid("Invalid license signature encoding")

        val publicKey =
            runCatching { decodeSpkiPublicKey(publicKeySpkiBase64) }.getOrNull()
                ?: return LicenseVerificationResult.Invalid("Invalid verifier public key")

        val signatureOk =
            runCatching {
                val verifier = Signature.getInstance(SIGNATURE_ALGORITHM)
                verifier.initVerify(publicKey)
                verifier.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.UTF_8))
                verifier.verify(signatureBytes)
            }.getOrDefault(false)

        if (!signatureOk) {
            return LicenseVerificationResult.Invalid("Cryptographic signature verification failed")
        }

        val payload =
            runCatching {
                json.decodeFromString<SignedLicensePayload>(payloadBytes.toString(Charsets.UTF_8))
            }.getOrNull() ?: return LicenseVerificationResult.Invalid("Unreadable license payload")

        if (payload.packageName != expectedPackageName) {
            return LicenseVerificationResult.Invalid("License is bound to a different application")
        }
        if (payload.productId !in ProProductId.ALL_IDS) {
            return LicenseVerificationResult.Invalid("Unsupported license tier")
        }
        if (!payload.isLifetime) {
            val expiry = payload.expiresAtMs
            if (expiry == null || nowWallMs > expiry) {
                return LicenseVerificationResult.Invalid("License has expired")
            }
        }
        return LicenseVerificationResult.Valid(payload)
    }

    internal fun decodeSpkiPublicKey(spkiBase64: String): PublicKey {
        val cleaned =
            spkiBase64
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replace("\\s+".toRegex(), "")
        val decoded = decodeBase64Flexible(cleaned)
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(decoded))
    }

    internal fun decodeBase64Url(input: String): ByteArray = decodeBase64Flexible(input)

    internal fun encodeBase64Url(bytes: ByteArray): String {
        val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        val out = StringBuilder(((bytes.size + 2) / 3) * 4)
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i].toInt() and 0xFF
            val hasB1 = i + 1 < bytes.size
            val hasB2 = i + 2 < bytes.size
            val b1 = if (hasB1) bytes[i + 1].toInt() and 0xFF else 0
            val b2 = if (hasB2) bytes[i + 2].toInt() and 0xFF else 0
            out.append(alphabet[b0 ushr 2])
            out.append(alphabet[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) out.append(alphabet[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            if (hasB2) out.append(alphabet[b2 and 0x3F])
            i += 3
        }
        return out.toString()
    }

    /**
     * Pure-Kotlin RFC-4648 Base64 & Base64Url decoder compatible with Android API 24+ and JVM tests.
     */
    internal fun decodeBase64Flexible(input: String): ByteArray {
        val clean = input.trim().trimEnd('=')
        if (clean.isEmpty()) return ByteArray(0)
        require(clean.length % 4 != 1) { "Invalid Base64 length" }
        val out = ByteArray((clean.length * 3) / 4)
        var outIndex = 0
        var bitBuf = 0
        var bitCount = 0
        for (ch in clean) {
            val v =
                when (ch) {
                    in 'A'..'Z' -> ch - 'A'
                    in 'a'..'z' -> ch - 'a' + 26
                    in '0'..'9' -> ch - '0' + 52
                    '+', '-' -> 62
                    '/', '_' -> 63
                    else -> throw IllegalArgumentException("Invalid Base64 character: $ch")
                }
            bitBuf = (bitBuf shl 6) or v
            bitCount += 6
            if (bitCount >= 8) {
                bitCount -= 8
                out[outIndex++] = ((bitBuf ushr bitCount) and 0xFF).toByte()
            }
        }
        return if (outIndex == out.size) out else out.copyOf(outIndex)
    }
}
