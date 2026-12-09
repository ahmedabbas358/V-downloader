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
 * Pluggable HTTPS server-side receipt verification client.
 * Connects to a serverless verifier (Cloudflare Worker / Vercel / Cloud Run)
 * backed by Google Play Developer API (`subscriptionsv2.get` / `products.get`) & RTDN.
 */
class ReceiptVerificationClient(
    private val endpointUrl: String,
    private val httpClient: OkHttpClient = defaultHttpClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun verifyPurchase(payload: ReceiptVerificationRequest): ReceiptVerificationOutcome =
        withContext(Dispatchers.IO) {
            if (endpointUrl.isBlank() || !endpointUrl.startsWith("https://", ignoreCase = true)) {
                return@withContext ReceiptVerificationOutcome.EndpointNotConfigured
            }
            runCatching {
                val body =
                    json.encodeToString(payload)
                        .toRequestBody("application/json; charset=utf-8".toMediaType())
                val request =
                    Request.Builder()
                        .url(endpointUrl)
                        .post(body)
                        .header("Accept", "application/json")
                        .build()

                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        if (response.code in listOf(401, 403, 410)) {
                            return@withContext ReceiptVerificationOutcome.RejectedByServer(
                                "Server rejected purchase (HTTP ${response.code})"
                            )
                        }
                        return@withContext ReceiptVerificationOutcome.NetworkUnavailable(
                            "Verification server HTTP ${response.code}"
                        )
                    }
                    val parsed = json.decodeFromString<ReceiptVerificationResponse>(raw)
                    if (parsed.verified) {
                        ReceiptVerificationOutcome.VerifiedByServer(
                            productId = parsed.productId.ifBlank { payload.productId },
                            isLifetime = parsed.isLifetime,
                            expiresAtMs = parsed.expiresAtMs,
                        )
                    } else {
                        ReceiptVerificationOutcome.RejectedByServer(
                            parsed.revokedReason ?: "Purchase not valid on server"
                        )
                    }
                }
            }.getOrElse { err ->
                ReceiptVerificationOutcome.NetworkUnavailable(err.message ?: "Network error")
            }
        }

    companion object {
        private val defaultHttpClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
