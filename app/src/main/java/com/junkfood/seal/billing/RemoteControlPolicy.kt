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
 * Remote-tunable daily quotas and quality caps synchronized from the Admin Control Panel.
 * Defaults give Free users max 720p HD + strict daily limits, Plus users 1080p, and Pro 4K.
 */
@Serializable
data class RemoteTierLimitsConfig(
    val freeMaxVideoHeight: Int = 720,
    val freeDailyDownloads: Int = 4,
    val freeDailySubtitles: Int = 3,
    val freeDailyPlaylistItems: Int = 5,
    val freeDailyTrims: Int = 1,
    val freeMaxConcurrency: Int = 1,
    val plusMaxVideoHeight: Int = 1080,
    val plusDailyDownloads: Int = 25,
    val plusDailySubtitles: Int = 20,
    val plusDailyPlaylistItems: Int = 50,
    val plusDailyTrims: Int = 10,
    val plusMaxConcurrency: Int = 3,
    val proDailyDownloads: Int = 150,
    val proDailySubtitles: Int = 150,
    val proDailyPlaylistItems: Int = 500,
    val proDailyTrims: Int = 100,
    val proMaxConcurrency: Int = 8,
) {
    fun limitsForTier(tier: PlanTier): TierLimits =
        when (tier) {
            PlanTier.FREE ->
                TierLimits(
                    maxVideoHeight = freeMaxVideoHeight.coerceIn(360, 720),
                    dailyDownloadsLimit = freeDailyDownloads.coerceAtLeast(1),
                    dailySubtitlesLimit = freeDailySubtitles.coerceAtLeast(1),
                    dailyPlaylistItemsLimit = freeDailyPlaylistItems.coerceAtLeast(1),
                    dailyTrimsLimit = freeDailyTrims.coerceAtLeast(0),
                    maxConcurrentDownloads = freeMaxConcurrency.coerceIn(1, 2),
                )
            PlanTier.PLUS ->
                TierLimits(
                    maxVideoHeight = plusMaxVideoHeight.coerceIn(720, 1080),
                    dailyDownloadsLimit = plusDailyDownloads.coerceAtLeast(5),
                    dailySubtitlesLimit = plusDailySubtitles.coerceAtLeast(5),
                    dailyPlaylistItemsLimit = plusDailyPlaylistItems.coerceAtLeast(10),
                    dailyTrimsLimit = plusDailyTrims.coerceAtLeast(2),
                    maxConcurrentDownloads = plusMaxConcurrency.coerceIn(1, 5),
                )
            PlanTier.PRO ->
                TierLimits(
                    maxVideoHeight = 4320,
                    dailyDownloadsLimit = proDailyDownloads.coerceAtLeast(50),
                    dailySubtitlesLimit = proDailySubtitles.coerceAtLeast(50),
                    dailyPlaylistItemsLimit = proDailyPlaylistItems.coerceAtLeast(100),
                    dailyTrimsLimit = proDailyTrims.coerceAtLeast(20),
                    maxConcurrentDownloads = proMaxConcurrency.coerceIn(2, 10),
                )
        }
}

@Serializable
data class RemoteApiEndpointsConfig(
    val primaryUrl: String = "",
    val mirrorUrls: List<String> = emptyList(),
)

@Serializable
data class RemotePricingDisplay(
    val plusMonthlyUsd: String = "$1.49",
    val plusYearlyUsd: String = "$9.99",
    val proMonthlyUsd: String = "$2.99",
    val proYearlyUsd: String = "$19.99",
    val trialDays: Int = 7,
)

/**
 * Remote control policy delivered by V-Downloader Admin Control Panel.
 *
 * SAFE DEFAULT-CLOSED DESIGN FOR GOOGLE PLAY PUBLISHING:
 * - `monetizationEnabled = false`
 * - `googlePlayBillingEnabled = false`
 * - `showProUpgradeUi = false`
 * - `directPaymentsEnabled = false`
 * - `globalFreeMode = true`
 */
@Serializable
data class RemoteControlPolicy(
    val policyVersion: Long = 1L,
    val updatedAtMs: Long = 0L,
    val monetizationEnabled: Boolean = false,
    val googlePlayBillingEnabled: Boolean = false,
    val showProUpgradeUi: Boolean = false,
    val directPaymentsEnabled: Boolean = false,
    val paymentPhase: String = "DIRECT_LOCAL_ONLY",
    val requireEncryptedTransport: Boolean = false,
    val globalFreeMode: Boolean = true,
    val offlineGraceHours: Int = 72,
    val maintenanceMode: Boolean = false,
    val maintenanceMessageAr: String = "",
    val maintenanceMessageEn: String = "",
    val minRequiredVersionCode: Int = 0,
    val noticeMessageAr: String = "",
    val noticeMessageEn: String = "",
    val featureGates: Map<String, Boolean> = emptyMap(),
    val tierLimits: RemoteTierLimitsConfig = RemoteTierLimitsConfig(),
    val pricingDisplay: RemotePricingDisplay = RemotePricingDisplay(),
    val apiEndpoints: RemoteApiEndpointsConfig = RemoteApiEndpointsConfig(),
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
    val tier: String = "PRO",
)

@Serializable
data class RemoteRevocationPayload(
    val isRevoked: Boolean = false,
    val reason: String = "",
    val revokedAtMs: Long = 0L,
)

@Serializable
data class RemoteSubscriptionGrantPayload(
    val subscriptionId: String = "",
    val productId: String = "",
    val provider: String = "",
    val status: String = "",
    val expiresAtMs: Long? = null,
    val signedLicenseKey: String = "",
    val updatedAtMs: Long = 0L,
)

@Serializable
data class ClientSyncPayload(
    val policy: RemoteControlPolicy = RemoteControlPolicy.DEFAULT_CLOSED,
    val serverTimeMs: Long = 0L,
    val vipGrant: RemoteVipGrantPayload? = null,
    val subscriptionGrant: RemoteSubscriptionGrantPayload? = null,
    val revoked: RemoteRevocationPayload? = null,
    val apiEndpoints: RemoteApiEndpointsConfig? = null,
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
    val subscriptionGrant: RemoteSubscriptionGrantPayload? = null,
    val revoked: RemoteRevocationPayload? = null,
    val apiEndpoints: RemoteApiEndpointsConfig? = null,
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
 * Resolves ordered HTTPS failover endpoints across live signed policy mirrors, sticky healthy nodes,
 * and build-time primary/backup defaults so host migrations are invisible to end users.
 */
object EndpointFailoverResolver {
    fun toBaseOrigin(endpointOrUrl: String): String {
        val clean = endpointOrUrl.trim().trimEnd('/')
        if (!clean.startsWith("https://", ignoreCase = true)) return ""
        return when {
            clean.endsWith("/api/v1/client/verify") -> clean.removeSuffix("/api/v1/client/verify")
            clean.endsWith("/api/v1/client/sync") -> clean.removeSuffix("/api/v1/client/sync")
            clean.endsWith("/api/v1/client/checkout") -> clean.removeSuffix("/api/v1/client/checkout")
            else -> clean
        }
    }

    fun toVerifyEndpoint(endpointOrOrigin: String): String {
        val origin = toBaseOrigin(endpointOrOrigin)
        return if (origin.isBlank()) "" else "$origin/api/v1/client/verify"
    }

    fun toSyncEndpoint(endpointOrOrigin: String): String {
        val origin = toBaseOrigin(endpointOrOrigin)
        return if (origin.isBlank()) "" else "$origin/api/v1/client/sync"
    }

    fun toCheckoutEndpoint(endpointOrOrigin: String): String {
        val origin = toBaseOrigin(endpointOrOrigin)
        return if (origin.isBlank()) "" else "$origin/api/v1/client/checkout"
    }

    fun resolveOrderedVerifyEndpoints(
        primaryVerifyEndpoint: String,
        backupEndpointsCsv: String = "",
        remoteApiEndpoints: RemoteApiEndpointsConfig? = null,
        stickyHealthyBaseUrl: String? = null,
    ): List<String> {
        val ordered = LinkedHashSet<String>()
        stickyHealthyBaseUrl?.let { toVerifyEndpoint(it) }?.takeIf { it.isNotBlank() }?.let(ordered::add)
        remoteApiEndpoints?.primaryUrl?.let { toVerifyEndpoint(it) }?.takeIf { it.isNotBlank() }?.let(ordered::add)
        remoteApiEndpoints?.mirrorUrls?.forEach { url ->
            toVerifyEndpoint(url).takeIf { it.isNotBlank() }?.let(ordered::add)
        }
        toVerifyEndpoint(primaryVerifyEndpoint).takeIf { it.isNotBlank() }?.let(ordered::add)
        backupEndpointsCsv
            .split(',', ';', '\n')
            .map { toVerifyEndpoint(it) }
            .filter { it.isNotBlank() }
            .forEach(ordered::add)
        return ordered.toList()
    }
}

/**
 * HTTPS client synchronizing signed Remote Control Policy, VIP/Paid Grants, and Revocations
 * with automatic silent failover across configured host mirrors.
 */
class RemoteControlClient(
    private val verifyEndpointUrl: String,
    private val publicKeySpkiBase64: String,
    private val httpClient: OkHttpClient = defaultHttpClient,
    private val endpointsProvider: () -> List<String> = { listOf(verifyEndpointUrl) },
    private val onHealthyBaseUrlSelected: (String) -> Unit = {},
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun sync(
        installIdHash: String,
        channel: BillingChannel,
        binding: IntegrityBinding,
        appVersionCode: Int,
    ): ClientSyncPayload? = withContext(Dispatchers.IO) {
        val candidateVerifyUrls = endpointsProvider().ifEmpty { listOf(verifyEndpointUrl) }
        val reqPayload =
            ClientSyncRequest(
                installIdHash = installIdHash,
                channel = channel.name,
                packageName = binding.packageName,
                signingCertSha256 = binding.signingCertSha256,
                appVersionCode = appVersionCode,
            )
        val encodedBody = json.encodeToString(reqPayload)

        for (candidate in candidateVerifyUrls) {
            val syncUrl = deriveSyncEndpoint(candidate)
            if (syncUrl.isBlank()) continue
            val result =
                runCatching {
                    val sealed =
                        if (publicKeySpkiBase64.isNotBlank()) {
                            runCatching {
                                TransportCryptoBox.sealRequest(
                                    payloadJson = encodedBody,
                                    serverPublicKeySpkiBase64 = publicKeySpkiBase64,
                                    routePath = SYNC_ROUTE_PATH,
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                    if (publicKeySpkiBase64.isNotBlank() && sealed == null) {
                        return@runCatching null
                    }

                    val body =
                        (sealed?.bodyJson ?: encodedBody).toRequestBody(
                            "application/json; charset=utf-8".toMediaType()
                        )
                    val request =
                        Request.Builder()
                            .url(syncUrl)
                            .post(body)
                            .header("Accept", "application/json")
                            .header(
                                TransportCryptoBox.HEADER_CLIENT_ID,
                                TransportCryptoBox.CLIENT_HEADER_VALUE,
                            )
                            .apply {
                                if (sealed != null) {
                                    header(TransportCryptoBox.HEADER_ENC_VERSION, "VDLE1")
                                }
                            }
                            .build()

                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@use null
                        val raw = response.body?.string().orEmpty()
                        if (raw.isBlank()) return@use null
                        val decodedJson =
                            TransportCryptoBox.openResponseStrict(
                                responseBodyRaw = raw,
                                responseKey = sealed?.responseKey,
                                routePath = SYNC_ROUTE_PATH,
                            )
                        val wire = json.decodeFromString<ClientSyncWireResponse>(decodedJson)

                        if (publicKeySpkiBase64.isNotBlank()) {
                            val verified =
                                RemotePolicyEnvelopeVerifier.verifyEnvelope(
                                    envelope = wire.signedEnvelope,
                                    publicKeySpkiBase64 = publicKeySpkiBase64,
                                ) ?: return@use null
                            if (verified.serverTimeMs <= 0L) return@use null
                            verified.copy(policy = verified.policy.sanitizeForChannel(channel))
                        } else {
                            ClientSyncPayload(
                                policy = wire.policy.sanitizeForChannel(channel),
                                serverTimeMs = wire.serverTimeMs,
                                vipGrant = wire.vipGrant,
                                subscriptionGrant = wire.subscriptionGrant,
                                revoked = wire.revoked,
                                apiEndpoints = wire.apiEndpoints,
                            )
                        }
                    }
                }.getOrNull()

            if (result != null) {
                val healthyBase = EndpointFailoverResolver.toBaseOrigin(syncUrl)
                if (healthyBase.isNotBlank()) onHealthyBaseUrlSelected(healthyBase)
                return@withContext result
            }
        }
        null
    }

    companion object {
        internal const val SYNC_ROUTE_PATH = "/api/v1/client/sync"

        internal fun deriveSyncEndpoint(verifyEndpointUrl: String): String =
            EndpointFailoverResolver.toSyncEndpoint(verifyEndpointUrl)

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(6, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .writeTimeout(8, TimeUnit.SECONDS)
                .build()
        }
    }
}
