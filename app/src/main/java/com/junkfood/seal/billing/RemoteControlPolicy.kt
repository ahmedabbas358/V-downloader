package com.junkfood.seal.billing

import java.io.File
import java.security.Signature
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Remote control policy delivered by V-Downloader Admin Control Panel.
 *
 * SAFE DEFAULT-CLOSED DESIGN FOR GOOGLE PLAY PUBLISHING:
 * - `monetizationEnabled = false`
 * - `googlePlayBillingEnabled = false`
 * - `showProUpgradeUi = false`
 * - `directPaymentsEnabled = false`
 * - `globalFreeMode = true`
 *
 * Until the administrator explicitly opens these switches in the Admin Control Panel,
 * billing stays locked and all users experience the full app cleanly with zero payment prompts.
 */
@Serializable
data class RemoteControlPolicy(
    val policyVersion: Long = 1L,
    val updatedAtMs: Long = 0L,
    val monetizationEnabled: Boolean = false,
    val googlePlayBillingEnabled: Boolean = false,
    val showProUpgradeUi: Boolean = false,
    val directPaymentsEnabled: Boolean = false,
    val globalFreeMode: Boolean = true,
    val offlineGraceHours: Int = 72,
    val noticeMessageAr: String = "",
    val noticeMessageEn: String = "",
    val featureGates: Map<String, Boolean> = emptyMap(),
) {
    /**
     * Hard Google Play Payments Policy invariant:
     * `play` flavor builds ALWAYS force `directPaymentsEnabled = false` even if altered remotely.
     */
    fun sanitizeForChannel(channel: BillingChannel): RemoteControlPolicy =
        if (channel == BillingChannel.PLAY) copy(directPaymentsEnabled = false) else this

    val offlineGraceMs: Long
        get() = offlineGraceHours.coerceIn(1, 720).toLong() * 60L * 60L * 1000L

    companion object {
        val DEFAULT_CLOSED = RemoteControlPolicy()
    }
}

@Serializable
data class RemoteVipGrantPayload(
    val active: Boolean = false,
    val grantId: String = "",
    val isLifetime: Boolean = false,
    val expiresAtMs: Long? = null,
    val allowedFeatures: List<String> = emptyList(),
    val label: String = "",
)

@Serializable
data class RemoteRevocationPayload(
    val isRevoked: Boolean = false,
    val reason: String = "",
    val revokedAtMs: Long = 0L,
)

@Serializable
data class ClientSyncPayload(
    val policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    val serverTimeMs: Long = 0L,
    val vipGrant: RemoteVipGrantPayload? = null,
    val revoked: RemoteRevocationPayload? = null,
)

@Serializable
internal data class ClientSyncRequest(
    val installIdHash: String,
    val channel: String,
    val packageName: String,
    val signingCertSha256: String,
    val appVersionCode: Int,
)

@Serializable
internal data class ClientSyncWireResponse(
    val policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    val serverTimeMs: Long = 0L,
    val vipGrant: RemoteVipGrantPayload? = null,
    val revoked: RemoteRevocationPayload? = null,
    val signedEnvelope: String = "",
)

/**
 * Verifies cryptographically signed `VDLP1.<b64url(json)>.<b64url(derSig)>` envelopes
 * produced by the Admin Control Panel using `SHA256withECDSA` (P-256).
 */
object RemotePolicyEnvelopeVerifier {
    private const val PREFIX = "VDLP1"
    private const val SIGNATURE_ALGORITHM = "SHA256withECDSA"
    private val json = Json { ignoreUnknownKeys = true }

    fun verifyEnvelope(
        envelope: String,
        publicKeySpkiBase64: String,
    ): ClientSyncPayload? {
        if (publicKeySpkiBase64.isBlank()) return null
        val parts = envelope.trim().split('.')
        if (parts.size != 3 || parts[0] != PREFIX) return null

        val payloadBytes = runCatching { OfflineLicenseVerifier.decodeBase64Url(parts[1]) }.getOrNull()
            ?: return null
        val sigBytes = runCatching { OfflineLicenseVerifier.decodeBase64Url(parts[2]) }.getOrNull()
            ?: return null
        val pubKey = runCatching { OfflineLicenseVerifier.decodeSpkiPublicKey(publicKeySpkiBase64) }.getOrNull()
            ?: return null

        val valid =
            runCatching {
                val verifier = Signature.getInstance(SIGNATURE_ALGORITHM)
                verifier.initVerify(pubKey)
                verifier.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.UTF_8))
                verifier.verify(sigBytes)
            }.getOrDefault(false)
        if (!valid) return null

        return runCatching {
            json.decodeFromString<ClientSyncPayload>(payloadBytes.toString(Charsets.UTF_8))
        }.getOrNull()
    }

    /**
     * Formats the 64-char SHA-256 install hash into the copyable Support/Device ID
     * (`VDL-XXXX-XXXX-XXXX`) accepted by the Admin Panel for 1-click VIP free grants.
     */
    fun formatSupportDeviceId(installIdHash: String): String {
        val hex = installIdHash.filter { it.isLetterOrDigit() }.uppercase().take(12)
        if (hex.length < 12) return "VDL-UNSET"
        return "VDL-${hex.substring(0, 4)}-${hex.substring(4, 8)}-${hex.substring(8, 12)}"
    }
}

/**
 * Hardware-encrypted cache for [RemoteControlPolicy] using AES-256-GCM + AAD.
 */
class EncryptedPolicyVault(
    private val policyFile: File,
    private val cipher: VaultCipher,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    fun write(policy: RemoteControlPolicy, aad: ByteArray): Result<Unit> = runCatching {
        policyFile.parentFile?.mkdirs()
        val plaintext = json.encodeToString(policy).toByteArray(Charsets.UTF_8)
        val sealed = cipher.encrypt(plaintext, aad)
        val tmpFile = File(policyFile.parentFile, "${policyFile.name}.tmp")
        tmpFile.writeBytes(sealed)
        if (policyFile.exists()) policyFile.delete()
        if (!tmpFile.renameTo(policyFile)) {
            tmpFile.copyTo(policyFile, overwrite = true)
            tmpFile.delete()
        }
    }

    @Synchronized
    fun read(aad: ByteArray): RemoteControlPolicy? {
        if (!policyFile.exists() || !policyFile.isFile) return null
        return runCatching {
            val plaintext = cipher.decrypt(policyFile.readBytes(), aad)
            json.decodeFromString<RemoteControlPolicy>(plaintext.toString(Charsets.UTF_8))
        }.getOrElse {
            runCatching { policyFile.delete() }
            null
        }
    }
}

/**
 * HTTPS client synchronizing signed Remote Control Policy, VIP Free Grants, and Revocations
 * from the V-Downloader Admin Control Panel.
 */
class RemoteControlClient(
    verifyEndpointUrl: String,
    private val publicKeySpkiBase64: String,
    private val httpClient: OkHttpClient = defaultHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val syncUrl: String = deriveSyncEndpoint(verifyEndpointUrl)

    suspend fun sync(
        installIdHash: String,
        channel: BillingChannel,
        binding: IntegrityBinding,
        appVersionCode: Int,
    ): ClientSyncPayload? = withContext(Dispatchers.IO) {
        if (syncUrl.isBlank()) return@withContext null
        runCatching {
            val reqPayload =
                ClientSyncRequest(
                    installIdHash = installIdHash,
                    channel = channel.name,
                    packageName = binding.packageName,
                    signingCertSha256 = binding.signingCertSha256,
                    appVersionCode = appVersionCode,
                )
            val body =
                json.encodeToString(reqPayload)
                    .toRequestBody("application/json; charset=utf-8".toMediaType())
            val request =
                Request.Builder()
                    .url(syncUrl)
                    .post(body)
                    .header("Accept", "application/json")
                    .build()

            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val raw = response.body?.string().orEmpty()
                if (raw.isBlank()) return@withContext null
                val wire = json.decodeFromString<ClientSyncWireResponse>(raw)

                // Cryptographic ECDSA P-256 verification mandatory whenever public key is pinned
                if (publicKeySpkiBase64.isNotBlank()) {
                    val verified =
                        RemotePolicyEnvelopeVerifier.verifyEnvelope(
                            envelope = wire.signedEnvelope,
                            publicKeySpkiBase64 = publicKeySpkiBase64,
                        ) ?: return@withContext null
                    verified.copy(policy = verified.policy.sanitizeForChannel(channel))
                } else {
                    ClientSyncPayload(
                        policy = wire.policy.sanitizeForChannel(channel),
                        serverTimeMs = wire.serverTimeMs,
                        vipGrant = wire.vipGrant,
                        revoked = wire.revoked,
                    )
                }
            }
        }.getOrNull()
    }

    companion object {
        internal fun deriveSyncEndpoint(verifyEndpointUrl: String): String {
            val clean = verifyEndpointUrl.trim().trimEnd('/')
            if (clean.isBlank() || !clean.startsWith("https://", ignoreCase = true)) return ""
            return when {
                clean.endsWith("/api/v1/client/verify") ->
                    clean.removeSuffix("/verify") + "/sync"
                clean.endsWith("/api/v1/client/sync") -> clean
                else -> "$clean/api/v1/client/sync"
            }
        }

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
        }
    }
}
