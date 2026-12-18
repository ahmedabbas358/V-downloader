package com.junkfood.seal.billing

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

@Serializable
data class ReceiptVerificationRequest(
    val purchaseToken: String,
    val productId: String,
    val isSubscription: Boolean,
    val packageName: String,
    val signingCertSha256: String,
    val appVersionCode: Int,
    val installIdHash: String = "",
)

@Serializable
data class ReceiptVerificationResponse(
    val verified: Boolean = false,
    val productId: String = "",
    val isLifetime: Boolean = false,
    val expiresAtMs: Long? = null,
    val revokedReason: String? = null,
)

sealed interface ReceiptVerificationOutcome {
    data class VerifiedByServer(
        val productId: String,
        val isLifetime: Boolean,
        val expiresAtMs: Long?,
    ) : ReceiptVerificationOutcome

    data class RejectedByServer(val reason: String) : ReceiptVerificationOutcome

    data object EndpointNotConfigured : ReceiptVerificationOutcome

    data class NetworkUnavailable(val message: String) : ReceiptVerificationOutcome
}

/**
 * Pluggable HTTPS server-side receipt verification client with seamless mirror failover
 * and zero-leak error sanitization.
 */
class ReceiptVerificationClient(
    private val endpointUrl: String,
    private val httpClient: OkHttpClient = defaultHttpClient,
    private val endpointsProvider: () -> List<String> = { listOf(endpointUrl) },
    private val onHealthyBaseUrlSelected: (String) -> Unit = {},
    private val publicKeySpkiBase64: String = "",
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun verifyPurchase(payload: ReceiptVerificationRequest): ReceiptVerificationOutcome =
        withContext(Dispatchers.IO) {
            val candidates =
                endpointsProvider()
                    .map { EndpointFailoverResolver.toVerifyEndpoint(it) }
                    .filter { it.isNotBlank() }
                    .ifEmpty {
                        listOf(EndpointFailoverResolver.toVerifyEndpoint(endpointUrl)).filter {
                            it.isNotBlank()
                        }
                    }
            if (candidates.isEmpty()) {
                return@withContext ReceiptVerificationOutcome.EndpointNotConfigured
            }

            val encodedBody = json.encodeToString(payload)
            var lastNetworkError: ReceiptVerificationOutcome.NetworkUnavailable? = null

            for (targetUrl in candidates) {
                val outcome =
                    runCatching {
                        val sealed =
                            if (publicKeySpkiBase64.isNotBlank()) {
                                runCatching {
                                    TransportCryptoBox.sealRequest(
                                        payloadJson = encodedBody,
                                        serverPublicKeySpkiBase64 = publicKeySpkiBase64,
                                        routePath = VERIFY_ROUTE_PATH,
                                    )
                                }.getOrNull()
                            } else {
                                null
                            }
                        if (publicKeySpkiBase64.isNotBlank() && sealed == null) {
                            return@runCatching ReceiptVerificationOutcome.NetworkUnavailable(
                                "Unable to secure verification request"
                            )
                        }

                        val body =
                            (sealed?.bodyJson ?: encodedBody).toRequestBody(
                                "application/json; charset=utf-8".toMediaType()
                            )
                        val request =
                            Request.Builder()
                                .url(targetUrl)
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
                            val raw = response.body?.string().orEmpty()
                            if (!response.isSuccessful) {
                                if (response.code in listOf(401, 403, 410)) {
                                    return@use ReceiptVerificationOutcome.RejectedByServer(
                                        "Purchase could not be confirmed"
                                    )
                                }
                                return@use ReceiptVerificationOutcome.NetworkUnavailable(
                                    "Verification service is temporarily unavailable"
                                )
                            }
                            val decodedJson =
                                TransportCryptoBox.openResponseStrict(
                                    responseBodyRaw = raw,
                                    responseKey = sealed?.responseKey,
                                    routePath = VERIFY_ROUTE_PATH,
                                )
                            val parsed =
                                json.decodeFromString<ReceiptVerificationResponse>(decodedJson)
                            val healthyBase = EndpointFailoverResolver.toBaseOrigin(targetUrl)
                            if (healthyBase.isNotBlank()) onHealthyBaseUrlSelected(healthyBase)
                            if (parsed.verified) {
                                ReceiptVerificationOutcome.VerifiedByServer(
                                    productId = parsed.productId.ifBlank { payload.productId },
                                    isLifetime = parsed.isLifetime,
                                    expiresAtMs = parsed.expiresAtMs,
                                )
                            } else {
                                ReceiptVerificationOutcome.RejectedByServer(
                                    BillingErrorSanitizer.sanitizeRevokedReason(parsed.revokedReason)
                                )
                            }
                        }
                    }.getOrElse {
                        ReceiptVerificationOutcome.NetworkUnavailable(
                            "Unable to reach verification service right now"
                        )
                    }

                when (outcome) {
                    is ReceiptVerificationOutcome.VerifiedByServer,
                    is ReceiptVerificationOutcome.RejectedByServer -> return@withContext outcome
                    is ReceiptVerificationOutcome.NetworkUnavailable -> lastNetworkError = outcome
                    ReceiptVerificationOutcome.EndpointNotConfigured -> Unit
                }
            }
            lastNetworkError
                ?: ReceiptVerificationOutcome.NetworkUnavailable(
                    "Unable to reach verification service right now"
                )
        }

    companion object {
        private const val VERIFY_ROUTE_PATH = "/api/v1/client/verify"

        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
